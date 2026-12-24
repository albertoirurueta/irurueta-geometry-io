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

import com.irurueta.algebra.Matrix;
import com.irurueta.algebra.WrongSizeException;
import com.irurueta.geometry.InhomogeneousPoint3D;
import com.irurueta.geometry.InvalidRotationMatrixException;
import com.irurueta.geometry.MatrixRotation3D;
import com.irurueta.geometry.PinholeCameraIntrinsicParameters;
import com.irurueta.geometry.Quaternion;
import com.irurueta.geometry.distortion.RadialDistortion;
import com.irurueta.geometry.io.internal.core.ImageSize;
import com.irurueta.geometry.io.internal.core.TextLines;
import com.irurueta.geometry.io.internal.sfm.SfMFormat;
import java.io.Closeable;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/**
 * Reads the {@code bundle.out} files of Bundler (version {@code v0.3}, text), together with the {@code list.txt}
 * that names the images.
 * <p>
 * Layout of the file: the line {@code # Bundle file v0.3}; a line with the number of cameras and the number of
 * points; five lines per camera ({@code f k1 k2}, the three rows of the rotation {@code R} and the translation
 * {@code t}); and three lines per point (the position, the colour and {@code n} followed by {@code n} views
 * {@code camera key x y}). A camera with {@code f = 0} was not registered.
 * <p>
 * Bundler cameras look along -z with y up, and {@code x_camera = R X + t}. The API uses the camera looking along
 * +z with y down, so the reader multiplies the rotation and the translation by {@code diag(1, -1, -1)}; the camera
 * center {@code -R^T t} does not change. The camera is the {@code irurueta-geometry} pinhole with focal length
 * {@code f}, the principal point at the center of the image and, when {@code k1} or {@code k2} are not 0, a
 * {@link RadialDistortion} with {@code (k1, k2)}: Bundler distorts the normalised coordinates with
 * {@code 1 + k1 r^2 + k2 r^4}. A negative {@code f}, which real Bundler files contain, mirrors the image through
 * the principal point: it is read as {@code |f|} with the camera turned 180 degrees around its optical axis.
 * <p>
 * Registered cameras are the cameras and the images of the API, with the index of the camera in the file as
 * identifier of both; cameras that were not registered are left out, so identifiers can have gaps. Points are
 * numbered from 0 in file order. The images are named by {@code list.txt}, which is looked for in the directory of
 * the {@code bundle.out} file, or by the file set with {@link #setImageListFile(File)}: the name of an image is the
 * first word of the line of its camera (the other fields of the line are ignored, so names cannot hold spaces).
 * Without a list, or when it has fewer lines than cameras, the image is named {@code image_<index>}.
 * <p>
 * Views are relative to the center of the image, with y pointing up. When the file of the image is found next to
 * the model (the name as stored, or its last segment) and {@link #isImageSizeRead()} is true, the size is read from
 * the header of the image with {@code javax.imageio}: cameras get that size and a principal point at the center of
 * the image, and the observations of the tracks are converted to pixels with the origin at the top-left corner and y
 * down. When the size is not known the width and height of the camera are 0, the principal point is (0, 0) and
 * the observations are centred, with y down.
 * <p>
 * {@link #read()} returns the sparse points as points chunks with colours and the attribute
 * {@link #TRACK_LENGTH_ATTRIBUTE} (Bundler has no reprojection error, so {@link #ERROR_ATTRIBUTE} is not set). The
 * views of the points are parsed by {@link #tracks()}, which returns tracks with coordinates, in file order.
 * Bundler stores observations per point only, so {@link #images()} returns images with a pose and without
 * observations ({@link #hasImageObservations()} is false). Like for other point clouds, a far origin is subtracted
 * from the coordinates of {@link #read()}.
 * <p>
 * This class is needed because neither {@code irurueta-geometry} nor the JDK read Bundler files. Memory does not
 * depend on the number of points or views, only on the number of cameras, which are kept in a list.
 */
public class BundlerReader extends SfMReader {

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
    public static final String MODEL_NAME = "Bundler";

    /**
     * Name of the file that lists the images, looked for next to the model.
     */
    public static final String IMAGE_LIST_NAME = "list.txt";

    /**
     * Number of coordinates and colour components of a point, and of values of a row.
     */
    private static final int AXES = 3;

    /**
     * Number of words of a view.
     */
    private static final int VIEW_WORDS = 4;

    /**
     * Number of lines of a camera.
     */
    private static final int CAMERA_LINES = 5;

    /**
     * Minimum number of bytes of the lines of a camera.
     */
    private static final long CAMERA_MIN_BYTES = 30L;

    /**
     * Minimum number of bytes of the lines of a point.
     */
    private static final long POINT_MIN_BYTES = 14L;

    /**
     * Maximum value of a colour component.
     */
    private static final int MAX_COLOR = 255;

    /**
     * Largest error of the rows of a rotation matrix that is accepted.
     */
    private static final double ROTATION_THRESHOLD = 1e-3;

    /**
     * Number of points read between two checks of the progress.
     */
    private static final int PROGRESS_CHECK_POINTS = 8192;

    /**
     * Start of the message of a word that is not a number.
     */
    private static final String INVALID_NUMBER = "Invalid number in Bundler file: ";

    /**
     * Offset of the key of the feature in the words of a view.
     */
    private static final int VIEW_KEY = 1;

    /**
     * Offset of the horizontal coordinate in the words of a view.
     */
    private static final int VIEW_X = 2;

    /**
     * Offset of the vertical coordinate in the words of a view.
     */
    private static final int VIEW_Y = 3;

    /**
     * Prefix of the name of an image that the list does not name.
     */
    private static final String DEFAULT_NAME_PREFIX = "image_";

    /**
     * Indicates whether the size of the images is read.
     */
    private boolean imageSizeRead = DEFAULT_IMAGE_SIZE_READ;

    /**
     * File that lists the images, null to look for {@link #IMAGE_LIST_NAME} next to the model.
     */
    private File imageListFile;

    /**
     * Number of cameras of the file, negative until read.
     */
    private long cameraTotal = -1;

    /**
     * Number of points of the file, negative until read.
     */
    private long pointTotal = -1;

    /**
     * Registered cameras, null until read.
     */
    private List<SfMCamera> registeredCameras;

    /**
     * Names of the images listed in the list, null until read.
     */
    private List<String> listedNames;

    /**
     * Default constructor.
     */
    public BundlerReader() {
        super();
    }

    /**
     * Constructor.
     *
     * @param maxVerticesInChunk maximum number of points in each chunk.
     * @throws IllegalArgumentException if the value is less than {@link #MIN_MAX_VERTICES_IN_CHUNK}.
     */
    public BundlerReader(final int maxVerticesInChunk) {
        super();
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
    }

    /**
     * Constructor.
     *
     * @param f file to be read.
     * @throws IOException raised if the file does not exist or an I/O exception occurs.
     */
    public BundlerReader(final File f) throws IOException {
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
    public BundlerReader(final File f, final int maxVerticesInChunk) throws IOException {
        super(f);
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
    }

    /**
     * Constructor.
     *
     * @param listener listener to notify start, end and progress events.
     */
    public BundlerReader(final GeometryReaderListener listener) {
        super(listener);
    }

    /**
     * Constructor.
     *
     * @param listener           listener to notify start, end and progress events.
     * @param maxVerticesInChunk maximum number of points in each chunk.
     * @throws IllegalArgumentException if the value is less than {@link #MIN_MAX_VERTICES_IN_CHUNK}.
     */
    public BundlerReader(final GeometryReaderListener listener, final int maxVerticesInChunk) {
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
    public BundlerReader(final File f, final GeometryReaderListener listener) throws IOException {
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
    public BundlerReader(final File f, final GeometryReaderListener listener, final int maxVerticesInChunk)
            throws IOException {
        super(f, listener);
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
    }

    /**
     * Sets the file to be read and discards what was read from the previous one. The image list file is kept.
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
     * Gets the file that lists the images, as set by {@link #setImageListFile(File)}.
     *
     * @return the file, or null when {@link #IMAGE_LIST_NAME} is looked for next to the model.
     */
    public synchronized File getImageListFile() {
        return imageListFile;
    }

    /**
     * Sets the file that lists the images, which overrides the {@link #IMAGE_LIST_NAME} found next to the model.
     *
     * @param f file with one image name per line, or null to look for {@link #IMAGE_LIST_NAME} next to the model.
     * @throws LockedException       raised if this instance is locked.
     * @throws FileNotFoundException raised if the file is not null and does not exist.
     * @throws IOException           if an I/O error occurs.
     */
    public synchronized void setImageListFile(final File f) throws LockedException, IOException {
        if (isLocked()) {
            throw new LockedException();
        }
        if (f != null && !f.isFile()) {
            throw new FileNotFoundException("Image list not found: " + f);
        }
        imageListFile = f;
        discardCameras();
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
     * @return {@link GeometryFormat#BUNDLER}.
     */
    @Override
    public GeometryFormat getGeometryFormat() {
        return GeometryFormat.BUNDLER;
    }

    /**
     * Checks that the file starts with {@code # Bundle file v0.3} and a line with the number of cameras and points
     * that the file can hold.
     *
     * @return true if the file is valid.
     * @throws LockedException raised if this instance is locked.
     * @throws IOException     raised if no file has been set or an I/O error occurs.
     */
    @Override
    public boolean isValidFile() throws LockedException, IOException {
        checkCanValidateFile();
        try (var lines = openBundle()) {
            return lines.cameras >= 0;
        } catch (final IOException | GeometryDataException e) {
            return false;
        }
    }

    /**
     * Gets the number of images, which is the number of registered cameras.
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
        return cameras().size();
    }

    /**
     * Gets the number of sparse points.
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
        readHeader();
        return pointTotal;
    }

    /**
     * Indicates that images have no observations, because Bundler stores them per point.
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
     * Starts reading the sparse points.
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

        final var iterator = readReleasingLockOnFailure(BundlerReaderIterator::new);
        final var restarting = createRestartingIteratorListener();
        iterator.setListener(restarting);
        if (!iterator.hasNext()) {
            // a file without points never calls next
            iterator.release();
            restarting.onIteratorFinished(iterator);
        }
        return iterator;
    }

    /**
     * Reads the registered cameras.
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
     * Opens an iterator over the images.
     *
     * @return iterator.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is malformed.
     */
    @Override
    protected SfMImageIterator openImages() throws IOException, GeometryDataException {
        final var count = cameras().size();
        final var names = names();
        final var lines = openBundle();
        return new ImageIterator(lines, count, names);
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
        final var slots = new SfMCamera[(int) Math.min(readCameraTotal(), Integer.MAX_VALUE)];
        for (final var camera : cameras()) {
            slots[(int) camera.getId()] = camera;
        }
        final var lines = openBundle();
        try {
            lines.skip(lines.cameras * CAMERA_LINES);
            return new TrackIterator(lines, slots);
        } catch (final IOException | GeometryDataException | RuntimeException e) {
            lines.close();
            throw e;
        }
    }

    /**
     * Indicates whether a file is the list of images read by this reader besides the model, which a writer must
     * not write over.
     *
     * @param output file to be checked, which exists.
     * @return true if the reader reads the file.
     * @throws IOException if files cannot be compared.
     */
    @Override
    synchronized boolean readsFile(final File output) throws IOException {
        if (!hasFile()) {
            return false;
        }
        final var list = imageListFile != null ? imageListFile
                : new File(file.getAbsoluteFile().getParentFile(), IMAGE_LIST_NAME);
        return list.exists() && Files.isSameFile(list.toPath(), output.toPath());
    }

    /**
     * Discards what was read from the file, so that it is read again.
     */
    private void resetStructure() {
        cameraTotal = -1;
        pointTotal = -1;
        registeredCameras = null;
        listedNames = null;
    }

    /**
     * Discards the cameras, which includes those kept by {@link SfMReader}.
     *
     * @throws IOException if an I/O error occurs.
     */
    private void discardCameras() throws IOException {
        registeredCameras = null;
        listedNames = null;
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
     * Opens the file positioned at the first camera, after checking its header.
     *
     * @return lines of the file.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the header is malformed.
     */
    private BundleLines openBundle() throws IOException, GeometryDataException {
        final var lines = new BundleLines(createFileAccess(file), file.length());
        try {
            lines.readHeader();
            return lines;
        } catch (final IOException | GeometryDataException | RuntimeException e) {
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
    private synchronized void readHeader() throws IOException, GeometryDataException {
        if (cameraTotal >= 0) {
            return;
        }
        try (var lines = openBundle()) {
            cameraTotal = lines.cameras;
            pointTotal = lines.points;
        }
    }

    /**
     * Gets the number of cameras of the file, registered or not.
     *
     * @return number of cameras.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the header is malformed.
     */
    private synchronized long readCameraTotal() throws IOException, GeometryDataException {
        readHeader();
        return cameraTotal;
    }

    /**
     * Gets the registered cameras, reading them once. It does not lock this reader.
     *
     * @return cameras.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is malformed.
     */
    private synchronized List<SfMCamera> cameras() throws IOException, GeometryDataException {
        if (registeredCameras != null) {
            return registeredCameras;
        }
        final var names = names();
        final var result = new ArrayList<SfMCamera>();
        try (var lines = openBundle()) {
            for (var i = 0L; i < lines.cameras; i++) {
                final var pose = Pose.parse(lines);
                if (pose != null) {
                    final var size = imageSizeRead ? ImageSize.readNextTo(file, nameOf(names, i))
                            : new int[]{0, 0};
                    result.add(createCamera(i, pose, size[0], size[1]));
                }
            }
        }
        registeredCameras = List.copyOf(result);
        return registeredCameras;
    }

    /**
     * Gets the names of the images listed next to the model or in the image list file, reading them once.
     *
     * @return names, in camera order. It can have fewer names than cameras.
     * @throws IOException if an I/O error occurs.
     */
    private List<String> names() throws IOException {
        if (listedNames != null) {
            return listedNames;
        }
        final var list = imageListFile != null ? imageListFile
                : new File(file.getAbsoluteFile().getParentFile(), IMAGE_LIST_NAME);
        final var result = new ArrayList<String>();
        if (list.isFile()) {
            try (var fileAccess = createFileAccess(list)) {
                var line = fileAccess.readLine();
                while (line != null) {
                    final var words = TextLines.split(line);
                    if (words.length > 0) {
                        result.add(words[0]);
                    }
                    line = fileAccess.readLine();
                }
            }
        }
        listedNames = result;
        return listedNames;
    }

    /**
     * Gets the name of an image.
     *
     * @param names names listed for the images.
     * @param index index of the camera.
     * @return name listed for the camera, or {@code image_<index>} when the list has none.
     */
    private static String nameOf(final List<String> names, final long index) {
        return index < names.size() ? names.get((int) index) : DEFAULT_NAME_PREFIX + index;
    }

    /**
     * Creates the camera of an image.
     *
     * @param id     identifier of the camera.
     * @param pose   values of the camera.
     * @param width  width of the image, 0 when unknown.
     * @param height height of the image, 0 when unknown.
     * @return camera.
     */
    private static SfMCamera createCamera(final long id, final Pose pose, final int width, final int height) {
        final var intrinsics = new PinholeCameraIntrinsicParameters(pose.focal(), pose.focal(), width / 2.0,
                height / 2.0, 0.0);
        final var distortion = pose.k1() != 0.0 || pose.k2() != 0.0
                ? new RadialDistortion(pose.k1(), pose.k2()) : null;
        return new SfMCamera(id, MODEL_NAME, width, height, intrinsics, distortion,
                new double[]{pose.focal(), pose.k1(), pose.k2()});
    }

    /**
     * Parses a number.
     *
     * @param word word.
     * @return value.
     * @throws GeometryDataException if the word is not a finite number.
     */
    private static double parseDouble(final String word) throws GeometryDataException {
        try {
            final var value = Double.parseDouble(word);
            if (!Double.isFinite(value)) {
                throw new GeometryDataException(INVALID_NUMBER + word);
            }
            return value;
        } catch (final NumberFormatException e) {
            throw new GeometryDataException(INVALID_NUMBER + word, e);
        }
    }

    /**
     * Parses an integer.
     *
     * @param word word.
     * @return value.
     * @throws GeometryDataException if the word is not an integer.
     */
    private static long parseLong(final String word) throws GeometryDataException {
        try {
            return Long.parseLong(word);
        } catch (final NumberFormatException e) {
            throw new GeometryDataException("Invalid integer in Bundler file: " + word, e);
        }
    }

    /**
     * Parses a line of exactly three numbers.
     *
     * @param line line.
     * @return the three values.
     * @throws GeometryDataException if the line does not have three numbers.
     */
    private static double[] parseRow(final String line) throws GeometryDataException {
        final var words = TextLines.split(line);
        if (words.length != AXES) {
            throw new GeometryDataException("Malformed Bundler line: " + line);
        }
        final var values = new double[AXES];
        for (var i = 0; i < AXES; i++) {
            values[i] = parseDouble(words[i]);
        }
        return values;
    }

    /**
     * Values of the lines of a registered camera.
     *
     * @param focal  focal length in pixels.
     * @param k1     second order radial distortion.
     * @param k2     fourth order radial distortion.
     * @param q      world-to-camera rotation, looking along +z with y down.
     * @param center camera center.
     */
    private record Pose(double focal, double k1, double k2, Quaternion q, InhomogeneousPoint3D center) {

        /**
         * Reads the five lines of a camera.
         *
         * @param lines lines of the file, positioned at the camera.
         * @return values, or null when the camera was not registered ({@code f = 0}).
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the lines are malformed.
         */
        private static Pose parse(final BundleLines lines) throws IOException, GeometryDataException {
            final var head = parseRow(lines.requireLine());
            final var r0 = lines.requireLine();
            final var r1 = lines.requireLine();
            final var r2 = lines.requireLine();
            final var translation = lines.requireLine();
            if (head[0] == 0.0) {
                return null;
            }
            final var rows = new double[][]{parseRow(r0), parseRow(r1), parseRow(r2)};
            final var t = parseRow(translation);
            // diag(1, -1, -1) * R, to look along +z with y down
            // a negative focal length (real Bundler files have them) mirrors the image through the principal point,
            // which is the same as a camera turned 180 degrees around its optical axis: x and y are negated
            final var mirror = head[0] < 0.0 ? -1.0 : 1.0;
            final var flipped = new double[][]{
                    {mirror * rows[0][0], mirror * rows[0][1], mirror * rows[0][2]},
                    {-mirror * rows[1][0], -mirror * rows[1][1], -mirror * rows[1][2]},
                    {-rows[2][0], -rows[2][1], -rows[2][2]}};
            final Quaternion q;
            try {
                final var matrix = new Matrix(AXES, AXES);
                for (var i = 0; i < AXES; i++) {
                    for (var j = 0; j < AXES; j++) {
                        matrix.setElementAt(i, j, flipped[i][j]);
                    }
                }
                q = new Quaternion(new MatrixRotation3D(matrix, ROTATION_THRESHOLD));
            } catch (final InvalidRotationMatrixException | WrongSizeException e) {
                throw new GeometryDataException("Invalid rotation of a Bundler camera", e);
            }
            q.normalize();
            // center = -R^T t
            final var center = new double[AXES];
            for (var j = 0; j < AXES; j++) {
                for (var i = 0; i < AXES; i++) {
                    center[j] -= rows[i][j] * t[i];
                }
            }
            return new Pose(Math.abs(head[0]), head[1], head[2], q,
                    new InhomogeneousPoint3D(center[0], center[1], center[2]));
        }
    }

    /**
     * Non-blank lines of the file, read with its own file access.
     */
    private static final class BundleLines implements Closeable {

        /**
         * File access to the file.
         */
        private final AbstractFileAccess fileAccess;

        /**
         * Length of the file in bytes.
         */
        private final long length;

        /**
         * Number of cameras, negative until the header is read.
         */
        private long cameras = -1L;

        /**
         * Number of points, negative until the header is read.
         */
        private long points = -1L;

        /**
         * Constructor.
         *
         * @param fileAccess file access to the file.
         * @param length length of the file in bytes.
         */
        private BundleLines(final AbstractFileAccess fileAccess, final long length) {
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
         * Reads the next line that is not blank.
         *
         * @return line.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the file ends.
         */
        private String requireLine() throws IOException, GeometryDataException {
            var line = fileAccess.readLine();
            while (line != null && line.isBlank()) {
                line = fileAccess.readLine();
            }
            if (line == null) {
                throw new GeometryDataException("Truncated Bundler file");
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
         * Reads the two lines of the header and checks that the file can hold the cameras and points.
         *
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the header is malformed or the file is too short.
         */
        private void readHeader() throws IOException, GeometryDataException {
            if (!SfMFormat.BUNDLER_MAGIC.equals(requireLine().strip())) {
                throw new GeometryDataException("Not a Bundler v0.3 file");
            }
            final var words = TextLines.split(requireLine());
            if (words.length != 2) {
                throw new GeometryDataException("Malformed Bundler counts");
            }
            final var cameraCount = parseLong(words[0]);
            final var pointCount = parseLong(words[1]);
            final var available = length - fileAccess.getPosition();
            if (cameraCount < 0 || pointCount < 0 || cameraCount > available / CAMERA_MIN_BYTES
                    || pointCount > available / POINT_MIN_BYTES
                    || cameraCount * CAMERA_MIN_BYTES + pointCount * POINT_MIN_BYTES > available) {
                throw new GeometryDataException("Truncated Bundler file: it cannot hold " + cameraCount
                        + " cameras and "
                        + pointCount + " points");
            }
            cameras = cameraCount;
            points = pointCount;
        }
    }

    /**
     * Values of the three lines of a point.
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
         * Words of the line of the views.
         */
        private String[] views;

        /**
         * Number of views.
         */
        private int length;

        /**
         * Reads the three lines of a point.
         *
         * @param lines lines of the file, positioned at the point.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the lines are malformed.
         */
        private void parse(final BundleLines lines) throws IOException, GeometryDataException {
            final var position = parseRow(lines.requireLine());
            System.arraycopy(position, 0, xyz, 0, AXES);
            final var color = TextLines.split(lines.requireLine());
            if (color.length != AXES) {
                throw new GeometryDataException("Malformed Bundler colour");
            }
            for (var i = 0; i < AXES; i++) {
                final var component = parseLong(color[i]);
                if (component < 0 || component > MAX_COLOR) {
                    throw new GeometryDataException("Invalid Bundler colour: " + component);
                }
                rgb[i] = (int) component;
            }
            views = TextLines.split(lines.requireLine());
            final var count = views.length > 0 ? parseLong(views[0]) : -1L;
            if (count < 0 || count > Integer.MAX_VALUE || views.length != 1 + VIEW_WORDS * count) {
                throw new GeometryDataException("Malformed Bundler views");
            }
            length = (int) count;
        }
    }

    // CPD-OFF: iterates the chunks of points as NVMReaderIterator does; only their file layout differs.

    /**
     * Iterator over the chunks of points.
     */
    private final class BundlerReaderIterator implements DataChunkIterator {

        /**
         * Lines of the file, null once released.
         */
        private BundleLines lines;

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
        private BundlerReaderIterator() throws IOException, GeometryDataException {
            fileLength = file.length();
            lines = openBundle();
            try {
                lines.skip(lines.cameras * CAMERA_LINES);
                remaining = lines.points;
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
                    row.parse(lines);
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
                listener.onReadProgressChange(BundlerReader.this, progress);
            }
        }
    }

    // CPD-ON

    /**
     * Iterator over the images, which are the registered cameras.
     */
    private static final class ImageIterator implements SfMImageIterator {

        /**
         * Lines of the file, positioned at the first camera.
         */
        private final BundleLines lines;

        /**
         * Names listed for the images.
         */
        private final List<String> names;

        /**
         * Number of images not yet returned.
         */
        private long remaining;

        /**
         * Index in the file of the next camera.
         */
        private long index;

        /**
         * Constructor.
         *
         * @param lines     lines of the file.
         * @param remaining number of registered cameras.
         * @param names     names listed for the images.
         */
        private ImageIterator(final BundleLines lines, final long remaining, final List<String> names) {
            this.lines = lines;
            this.remaining = remaining;
            this.names = names;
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
            var pose = Pose.parse(lines);
            while (pose == null) {
                index++;
                if (index >= lines.cameras) {
                    throw new GeometryDataException("Truncated Bundler cameras");
                }
                pose = Pose.parse(lines);
            }
            remaining--;
            final var id = index++;
            return new SfMImage.Builder()
                    .id(id)
                    .name(nameOf(names, id))
                    .cameraId(id)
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
     * Iterator over the tracks.
     */
    private static final class TrackIterator implements SfMTrackIterator {

        /**
         * Lines of the file, positioned at the first point.
         */
        private final BundleLines lines;

        /**
         * Registered cameras by index in the file, null for the others.
         */
        private final SfMCamera[] cameras;

        /**
         * Values of the point being read.
         */
        private final Row row = new Row();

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
         * @param lines   lines of the file.
         * @param cameras registered cameras by index in the file.
         */
        private TrackIterator(final BundleLines lines, final SfMCamera[] cameras) {
            this.lines = lines;
            this.cameras = cameras;
            this.remaining = lines.points;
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
            row.parse(lines);
            final var count = row.length;
            final var imageIds = new long[count];
            final var features = new int[count];
            final var x = new double[count];
            final var y = new double[count];
            for (var i = 0; i < count; i++) {
                final var base = 1 + VIEW_WORDS * i;
                final var image = parseLong(row.views[base]);
                if (image < 0 || image >= cameras.length || cameras[(int) image] == null) {
                    throw new GeometryDataException("Invalid camera in Bundler point " + index);
                }
                final var feature = parseLong(row.views[base + VIEW_KEY]);
                if (feature < 0 || feature > Integer.MAX_VALUE) {
                    throw new GeometryDataException("Invalid feature index in Bundler point " + index);
                }
                final var camera = cameras[(int) image];
                imageIds[i] = image;
                features[i] = (int) feature;
                x[i] = parseDouble(row.views[base + VIEW_X]) + camera.getWidth() / 2.0;
                y[i] = camera.getHeight() / 2.0 - parseDouble(row.views[base + VIEW_Y]);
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
