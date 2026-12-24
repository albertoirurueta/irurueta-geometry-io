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
import com.irurueta.geometry.io.internal.e57.E57Document;
import com.irurueta.geometry.io.internal.e57.E57Field;
import com.irurueta.geometry.io.internal.e57.E57Format;
import com.irurueta.geometry.io.internal.e57.E57Image;
import com.irurueta.geometry.io.internal.e57.E57PagedReader;
import com.irurueta.geometry.io.internal.e57.E57Scan;
import com.irurueta.geometry.io.internal.e57.E57VectorDecoder;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Set;

/**
 * Loads point clouds from E57 files (ASTM E2807).
 * <p>
 * The header and the XML section are read with {@link E57PagedReader} and {@link E57Document}, and the CRC of every
 * page that is read is verified. Each scan ({@code data3D} element) with points and coordinates gives its own chunks,
 * named after the scan, in the order of the file. A scan without points, or without Cartesian or spherical
 * coordinates, is skipped. Every chunk has {@link PrimitiveType#POINTS}, no indices and at most
 * {@link #getEffectiveMaxVerticesInChunk()} points.
 * <p>
 * Mapping of the fields of the points of a scan:
 * <ul>
 *     <li>{@code cartesianX/Y/Z}, or {@code sphericalRange/Azimuth/Elevation} when there are no Cartesian
 *     coordinates, are converted to Cartesian coordinates as {@code x = r cos(el) cos(az)},
 *     {@code y = r cos(el) sin(az)} and {@code z = r sin(el)}.</li>
 *     <li>Points whose invalid state ({@code cartesianInvalidState} or {@code sphericalInvalidState}) is not 0, or
 *     whose coordinates are not finite, are skipped.</li>
 *     <li>The pose of the scan (rotation and translation) is applied to coordinates and the rotation to normals when
 *     {@link #isPoseApplied()} is true, so chunks have no transform.</li>
 *     <li>{@code nor:normalX/Y/Z} give the normals.</li>
 *     <li>{@code colorRed/Green/Blue} give the colours, scaled from the {@code colorLimits} of the scan to 0-255.
 *     Without limits the range of an integer field is used, and 0 to 1 for a floating point field.</li>
 *     <li>{@code intensity} (raw) and any other numeric field, with the name of the file, are vertex attributes
 *     when {@link #isExtraAttributesEnabled()} is true.</li>
 * </ul>
 * <p>
 * Coordinates are computed in {@code double}, then the origin of {@link PointCloudReader} is subtracted before
 * converting them to {@code float}. The origin is resolved from the first valid point of the first scan with points
 * and is shared by all the scans, so that they stay registered.
 * <p>
 * The rotation of the pose is built once per scan from a {@link Quaternion} of {@code irurueta-geometry} and applied
 * to each point with primitive arithmetic, because creating {@code Point3D} objects for every point would be too
 * slow and memory hungry in a hot path that handles millions of points.
 * <p>
 * Memory does not depend on the number of points: records are decoded in batches. The iterator looks one chunk
 * ahead, so that {@link DataChunkIterator#hasNext()} is exact even if the last records of a scan are invalid,
 * which means that an error in the file can be reported by the call that returns the previous chunk.
 * <p>
 * This loader is also an {@link SfMReader}: the images of the {@code images2D} element give the cameras
 * ({@link #getCameras()}) and the images ({@link #images()}), numbered from 0 in the order of the file (the
 * identifier of an image is also the identifier of its camera). Image blobs (JPEG or PNG) are not decoded, and the
 * size of an image is the {@code imageWidth} and {@code imageHeight} of its representation. There are no tracks
 * and no observations.
 * <ul>
 *     <li>Pinhole representation: intrinsics {@code fx = focalLength / pixelWidth},
 *     {@code fy = focalLength / pixelHeight} and the principal point, without distortion. The raw parameters are
 *     {@code focalLength, pixelWidth, pixelHeight, principalPointX, principalPointY}. When a pixel size is not
 *     positive the camera has no intrinsics.</li>
 *     <li>Spherical and cylindrical representations have no pinhole equivalent, so the camera has no intrinsics and
 *     {@link SfMCamera#isRepresentable()} is false. The raw parameters are {@code pixelWidth, pixelHeight} for the
 *     spherical one and {@code pixelWidth, pixelHeight, principalPointY, radius} for the cylindrical one.</li>
 *     <li>An image without a known representation gives a camera named {@code UNKNOWN} without parameters.</li>
 * </ul>
 * The pose of an image in the file is camera to world. As the E57 camera looks along -z, with x to the right and y
 * up (assumed, as the OpenGL camera; it is not checked against a sample), it is converted to the convention of
 * {@link SfMImage} (world to camera, looking along +z, y down) with the rotation {@code diag(1, -1, -1) R^T}, which
 * is the quaternion {@code (x, w, z, -y)} of the file quaternion {@code (w, x, y, z)}. The center is the
 * translation. An image without pose has the identity pose.
 */
public class E57Reader extends SfMReader {

    /**
     * Default value of whether the fields that are not coordinates, normals or colours are returned as attributes.
     */
    public static final boolean DEFAULT_EXTRA_ATTRIBUTES_ENABLED = true;

    /**
     * Default value of whether the pose of each scan is applied.
     */
    public static final boolean DEFAULT_POSE_APPLIED = true;

    /**
     * Fraction of the points that has to be read to notify a progress change.
     */
    public static final float PROGRESS_DELTA = 0.01f;

    /**
     * Number of coordinates and colour components of a point.
     */
    private static final int AXES = 3;

    /**
     * Number of records decoded at once.
     */
    private static final int BATCH_RECORDS = 8192;

    /**
     * Largest value of a colour component.
     */
    private static final double MAX_COLOR = 255.0;

    /**
     * Number of elements of a quaternion.
     */
    private static final int QUATERNION_LENGTH = 4;

    /**
     * Name of the camera model of the pinhole representation.
     */
    private static final String MODEL_PINHOLE = "PINHOLE";

    /**
     * Name of the camera model of the spherical representation.
     */
    private static final String MODEL_SPHERICAL = "SPHERICAL";

    /**
     * Name of the camera model of the cylindrical representation.
     */
    private static final String MODEL_CYLINDRICAL = "CYLINDRICAL";

    /**
     * Name of the camera model of an image without a known representation.
     */
    private static final String MODEL_UNKNOWN = "UNKNOWN";

    /**
     * Name of the radius of the cylindrical representation.
     */
    private static final String RADIUS = "radius";

    /**
     * Prefix of the name of an image that has none.
     */
    private static final String DEFAULT_IMAGE_NAME = "image_";

    /**
     * Prefix of the names of the normal fields.
     */
    private static final String NORMAL_PREFIX = E57Format.NORMALS_PREFIX + ":";

    /**
     * Names of the fields that are not extra attributes.
     */
    private static final Set<String> RESERVED = Set.of(E57Format.CARTESIAN_X, E57Format.CARTESIAN_Y,
            E57Format.CARTESIAN_Z, E57Format.SPHERICAL_RANGE, E57Format.SPHERICAL_AZIMUTH,
            E57Format.SPHERICAL_ELEVATION, E57Format.CARTESIAN_INVALID_STATE, E57Format.SPHERICAL_INVALID_STATE,
            E57Format.INTENSITY_INVALID_STATE, E57Format.COLOR_INVALID_STATE, E57Format.COLOR_RED,
            E57Format.COLOR_GREEN, E57Format.COLOR_BLUE, E57Format.INTENSITY,
            NORMAL_PREFIX + E57Format.NORMAL_X, NORMAL_PREFIX + E57Format.NORMAL_Y,
            NORMAL_PREFIX + E57Format.NORMAL_Z);

    /**
     * Indicates whether extra attributes are returned.
     */
    private boolean extraAttributesEnabled = DEFAULT_EXTRA_ATTRIBUTES_ENABLED;

    /**
     * Indicates whether the pose of each scan is applied.
     */
    private boolean poseApplied = DEFAULT_POSE_APPLIED;

    /**
     * Constructor.
     */
    public E57Reader() {
        super();
    }

    /**
     * Constructor.
     *
     * @param maxVerticesInChunk maximum number of vertices allowed in a chunk.
     * @throws IllegalArgumentException if provided value is lower than {@link #MIN_MAX_VERTICES_IN_CHUNK}.
     */
    public E57Reader(final int maxVerticesInChunk) {
        super();
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
    }

    /**
     * Constructor.
     *
     * @param f file to be loaded.
     * @throws IOException if the file cannot be opened.
     */
    public E57Reader(final File f) throws IOException {
        super(f);
    }

    /**
     * Constructor.
     *
     * @param f                  file to be loaded.
     * @param maxVerticesInChunk maximum number of vertices allowed in a chunk.
     * @throws IOException              if the file cannot be opened.
     * @throws IllegalArgumentException if provided value is lower than {@link #MIN_MAX_VERTICES_IN_CHUNK}.
     */
    public E57Reader(final File f, final int maxVerticesInChunk) throws IOException {
        super(f);
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
    }

    /**
     * Constructor.
     *
     * @param listener listener to be notified of loading events.
     */
    public E57Reader(final GeometryReaderListener listener) {
        super(listener);
    }

    /**
     * Constructor.
     *
     * @param listener           listener to be notified of loading events.
     * @param maxVerticesInChunk maximum number of vertices allowed in a chunk.
     * @throws IllegalArgumentException if provided value is lower than {@link #MIN_MAX_VERTICES_IN_CHUNK}.
     */
    public E57Reader(final GeometryReaderListener listener, final int maxVerticesInChunk) {
        super(listener);
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
    }

    /**
     * Constructor.
     *
     * @param f        file to be loaded.
     * @param listener listener to be notified of loading events.
     * @throws IOException if the file cannot be opened.
     */
    public E57Reader(final File f, final GeometryReaderListener listener) throws IOException {
        super(f, listener);
    }

    /**
     * Constructor.
     *
     * @param f                  file to be loaded.
     * @param listener           listener to be notified of loading events.
     * @param maxVerticesInChunk maximum number of vertices allowed in a chunk.
     * @throws IOException              if the file cannot be opened.
     * @throws IllegalArgumentException if provided value is lower than {@link #MIN_MAX_VERTICES_IN_CHUNK}.
     */
    public E57Reader(final File f, final GeometryReaderListener listener, final int maxVerticesInChunk)
            throws IOException {
        super(f, listener);
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
    }

    /**
     * Indicates whether the fields that are not coordinates, normals or colours (such as {@code intensity}) are
     * returned as vertex attributes.
     *
     * @return true if attributes are returned (default), false otherwise.
     */
    public boolean isExtraAttributesEnabled() {
        return extraAttributesEnabled;
    }

    /**
     * Sets whether the fields that are not coordinates, normals or colours (such as {@code intensity}) are
     * returned as vertex attributes.
     *
     * @param extraAttributesEnabled true to return attributes, false to ignore them.
     * @throws LockedException raised if this instance is already locked.
     */
    public void setExtraAttributesEnabled(final boolean extraAttributesEnabled) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        this.extraAttributesEnabled = extraAttributesEnabled;
    }

    /**
     * Indicates whether the pose of each scan is applied to its coordinates and normals.
     *
     * @return true if poses are applied (default), false if coordinates are kept in the frame of each scan.
     */
    public boolean isPoseApplied() {
        return poseApplied;
    }

    /**
     * Sets whether the pose of each scan is applied to its coordinates and normals.
     *
     * @param poseApplied true to apply poses, false to keep the coordinates in the frame of each scan.
     * @throws LockedException raised if this instance is already locked.
     */
    public void setPoseApplied(final boolean poseApplied) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        this.poseApplied = poseApplied;
    }

    /**
     * Indicates whether this loader is ready to load a file.
     *
     * @return true if a file has been set.
     */
    @Override
    public boolean isReady() {
        return hasFile();
    }

    /**
     * Gets the format handled by this loader.
     *
     * @return {@link GeometryFormat#E57}.
     */
    @Override
    public GeometryFormat getGeometryFormat() {
        return GeometryFormat.E57;
    }

    /**
     * Indicates whether the header and the XML section of the file are readable.
     *
     * @return true if the file can be loaded by this loader.
     * @throws LockedException if this loader is locked.
     * @throws IOException     if no file has been set or an I/O error occurs.
     */
    @Override
    public boolean isValidFile() throws LockedException, IOException {
        checkCanValidateFile();
        try {
            readDocument(new E57PagedReader(fileAccess));
            return true;
        } catch (final GeometryDataException e) {
            return false;
        } finally {
            fileAccess.seek(0);
        }
    }

    /**
     * Starts loading the file.
     *
     * @return iterator that returns the chunks of the file.
     * @throws LockedException       if this loader is locked.
     * @throws NotReadyException     if no file has been set.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is not a valid E57 file or a page does not match its CRC.
     */
    @Override
    public DataChunkIterator read() throws LockedException, NotReadyException, IOException, GeometryDataException {
        prepareReading();

        final var iterator = readReleasingLockOnFailure(() -> new E57ReaderIterator(this));
        iterator.setListener(createRestartingIteratorListener());
        if (!iterator.hasNext()) {
            // a file without points never calls next
            createRestartingIteratorListener().onIteratorFinished(iterator);
        }
        return iterator;
    }

    /**
     * Gets the number of images of the file ({@code images2D}).
     *
     * @return number of images.
     * @throws LockedException       raised if this instance is locked.
     * @throws NotReadyException     raised if no file has been set.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is not a valid E57 file or a page does not match its CRC.
     */
    @Override
    public long getImageCount()
            throws LockedException, NotReadyException, IOException, GeometryDataException {
        return readDocumentLocked().getImages().size();
    }

    /**
     * Gets the number of records of the scans that give points, which is the number of points that {@link #read()}
     * returns plus the ones that it skips because their invalid state is not 0 or their coordinates are not finite.
     *
     * @return number of records.
     * @throws LockedException       raised if this instance is locked.
     * @throws NotReadyException     raised if no file has been set.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is not a valid E57 file or a page does not match its CRC.
     */
    @Override
    public long getPointCount()
            throws LockedException, NotReadyException, IOException, GeometryDataException {
        var total = 0L;
        for (final var scan : readDocumentLocked().getScans()) {
            if (scan.recordCount() > 0 && !scan.fields().isEmpty()
                    && E57ScanLayout.of(scan, extraAttributesEnabled) != null) {
                total += scan.recordCount();
            }
        }
        return total;
    }

    /**
     * Indicates whether the images have observations.
     *
     * @return false, E57 images have no observations.
     */
    @Override
    public boolean hasImageObservations() {
        return false;
    }

    /**
     * Indicates whether the file has tracks.
     *
     * @return false, E57 files have no tracks.
     */
    @Override
    public boolean hasTracks() {
        return false;
    }

    /**
     * Reads the cameras from the images of the file, one per image.
     *
     * @return cameras of the file.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is not a valid E57 file or a page does not match its CRC.
     */
    @Override
    protected List<SfMCamera> readCameras() throws IOException, GeometryDataException {
        final var images = readCurrentDocument().getImages();
        final var result = new ArrayList<SfMCamera>(images.size());
        for (var i = 0; i < images.size(); i++) {
            result.add(toCamera(i, images.get(i)));
        }
        return result;
    }

    /**
     * Opens an iterator over the images of the file. The XML section is small and read at once.
     *
     * @return iterator over the images.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is not a valid E57 file or a page does not match its CRC.
     */
    @Override
    protected SfMImageIterator openImages() throws IOException, GeometryDataException {
        return new E57ImageIterator(readCurrentDocument().getImages());
    }

    /**
     * Opens an iterator over the tracks, which is always empty.
     *
     * @return empty iterator.
     */
    @Override
    protected SfMTrackIterator openTracks() {
        return new SfMTrackIterator() {
            /**
             * {@inheritDoc}
             */
            @Override
            public boolean hasNext() {
                return false;
            }

            /**
             * {@inheritDoc}
             */
            @Override
            public SfMTrack next() {
                throw new NoSuchElementException();
            }

            /**
             * {@inheritDoc}
             */
            @Override
            public void close() {
                // nothing to release
            }
        };
    }

    /**
     * Reads the XML section of the file while this loader is not locked, and locks it meanwhile.
     *
     * @return document with the scans and the images.
     * @throws LockedException       if this loader is locked.
     * @throws NotReadyException     if no file has been set.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the XML cannot be read or a page does not match its CRC.
     */
    private E57Document readDocumentLocked()
            throws LockedException, NotReadyException, IOException, GeometryDataException {
        if (isLocked()) {
            throw new LockedException();
        }
        if (!isReady()) {
            throw new NotReadyException();
        }
        setLocked(true);
        try {
            return readCurrentDocument();
        } finally {
            setLocked(false);
        }
    }

    /**
     * Reads the XML section of the file and leaves the file access at the start. This loader must be locked.
     *
     * @return document with the scans and the images.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the XML cannot be read or a page does not match its CRC.
     */
    private E57Document readCurrentDocument() throws IOException, GeometryDataException {
        try {
            return readDocument(new E57PagedReader(fileAccess));
        } finally {
            fileAccess.seek(0);
        }
    }

    /**
     * Creates the camera of an image.
     *
     * @param index index of the image, which is the identifier of the camera.
     * @param image image of the file.
     * @return camera.
     */
    private static SfMCamera toCamera(final int index, final E57Image image) {
        final var width = Math.max(0, image.width());
        final var height = Math.max(0, image.height());
        if (image.kind() == null) {
            return new SfMCamera(index, MODEL_UNKNOWN, width, height, null, null, new double[0]);
        }
        return switch (image.kind()) {
            case PINHOLE -> {
                final PinholeCameraIntrinsicParameters intrinsics;
                if (image.pixelWidth() > 0.0 && image.pixelHeight() > 0.0 && image.focalLength() > 0.0) {
                    intrinsics = new PinholeCameraIntrinsicParameters(image.focalLength() / image.pixelWidth(),
                            image.focalLength() / image.pixelHeight(), image.principalPointX(),
                            image.principalPointY(), 0.0);
                } else {
                    intrinsics = null;
                }
                yield new SfMCamera(index, MODEL_PINHOLE, width, height, intrinsics, null,
                        new double[]{image.focalLength(), image.pixelWidth(), image.pixelHeight(),
                                image.principalPointX(), image.principalPointY()});
            }
            case SPHERICAL -> new SfMCamera(index, MODEL_SPHERICAL, width, height, null, null,
                    new double[]{image.pixelWidth(), image.pixelHeight()});
            case CYLINDRICAL -> new SfMCamera(index, MODEL_CYLINDRICAL, width, height, null, null,
                    new double[]{image.pixelWidth(), image.pixelHeight(), image.principalPointY(),
                            image.rawValues().getOrDefault(RADIUS, 0.0)});
        };
    }

    /**
     * Creates the image of the file, converting its pose to the convention of {@link SfMImage}.
     *
     * @param index index of the image, which is also the identifier of its camera.
     * @param image image of the file.
     * @return image without observations.
     */
    private static SfMImage toImage(final int index, final E57Image image) {
        var w = 1.0;
        var x = 0.0;
        var y = 0.0;
        var z = 0.0;
        final var q = image.rotation();
        if (q != null && q.length >= QUATERNION_LENGTH) {
            var sum = 0.0;
            for (var i = 0; i < QUATERNION_LENGTH; i++) {
                sum += q[i] * q[i];
            }
            final var norm = Math.sqrt(sum);
            if (norm > 0.0 && Double.isFinite(norm)) {
                w = q[0] / norm;
                x = q[1] / norm;
                y = q[2] / norm;
                z = q[QUATERNION_LENGTH - 1] / norm;
            }
        }
        final var t = image.translation();
        final var center = t != null && t.length >= AXES ? new InhomogeneousPoint3D(t[0], t[1], t[2])
                : new InhomogeneousPoint3D();
        final var name = image.name() != null ? image.name() : DEFAULT_IMAGE_NAME + index;
        return new SfMImage.Builder().id(index).name(name).cameraId(index)
                .pose(new Quaternion(x, w, z, -y), center)
                .observations(new double[0], new double[0], new long[0]).build();
    }

    /**
     * Reads the XML section of the file.
     *
     * @param paged reader of the pages of the file.
     * @return document with the scans.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the XML cannot be read or a page does not match its CRC.
     */
    private static E57Document readDocument(final E57PagedReader paged) throws IOException, GeometryDataException {
        try (var xml = paged.newInputStream(paged.toLogical(paged.getXmlOffset()), paged.getXmlLength())) {
            return E57Document.read(xml);
        } catch (final IOException e) {
            if (e.getCause() instanceof GeometryDataException geometryDataException) {
                throw geometryDataException;
            }
            throw e;
        }
    }

    /**
     * Iterator over the images of the file, already read.
     */
    private static final class E57ImageIterator implements SfMImageIterator {

        /**
         * Images of the file.
         */
        private final List<E57Image> images;

        /**
         * Index of the next image.
         */
        private int next;

        /**
         * Constructor.
         *
         * @param images images of the file.
         */
        private E57ImageIterator(final List<E57Image> images) {
            this.images = images;
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public boolean hasNext() {
            return next < images.size();
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public SfMImage next() {
            if (!hasNext()) {
                throw new NoSuchElementException();
            }
            final var index = next++;
            return toImage(index, images.get(index));
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public void close() {
            // nothing to release
        }
    }

    /**
     * Layout of the fields of the points of a scan: index of each used field, or -1 when it is missing.
     */
    private static final class E57ScanLayout {

        /**
         * Index of the X, Y and Z fields, or of the range, azimuth and elevation fields.
         */
        private final int[] position = {-1, -1, -1};

        /**
         * Index of the normal fields.
         */
        private final int[] normal = {-1, -1, -1};

        /**
         * Index of the colour fields.
         */
        private final int[] color = {-1, -1, -1};

        /**
         * Minimum of each colour channel.
         */
        private final double[] colorMin = new double[AXES];

        /**
         * Factor that scales each colour channel to 0-255.
         */
        private final double[] colorFactor = new double[AXES];

        /**
         * True while the range of float colours without limits has not been decided from the data.
         */
        private boolean colorRangeUndecided;

        /**
         * Indicates whether the coordinates are spherical.
         */
        private boolean spherical;

        /**
         * Index of the invalid state field, or -1.
         */
        private int invalid = -1;

        /**
         * Index of the intensity field, or -1.
         */
        private int intensity = -1;

        /**
         * Indices of the fields returned as attributes, intensity first.
         */
        private int[] attributes = new int[0];

        /**
         * Names of the attributes.
         */
        private String[] attributeNames = new String[0];

        /**
         * Analyses the fields of a scan.
         *
         * @param scan       scan.
         * @param attributes true to return attributes.
         * @return layout, or null if the scan has no coordinates.
         */
        static E57ScanLayout of(final E57Scan scan, final boolean attributes) {
            final var layout = new E57ScanLayout();
            final var fields = scan.fields();
            final var index = new HashMap<String, Integer>();
            for (var i = 0; i < fields.size(); i++) {
                index.putIfAbsent(fields.get(i).name(), i);
            }
            if (!layout.findAll(index, layout.position, E57Format.CARTESIAN_X, E57Format.CARTESIAN_Y,
                    E57Format.CARTESIAN_Z)) {
                if (!layout.findAll(index, layout.position, E57Format.SPHERICAL_RANGE, E57Format.SPHERICAL_AZIMUTH,
                        E57Format.SPHERICAL_ELEVATION)) {
                    return null;
                }
                layout.spherical = true;
            }
            layout.invalid = index.getOrDefault(layout.spherical ? E57Format.SPHERICAL_INVALID_STATE
                    : E57Format.CARTESIAN_INVALID_STATE, -1);
            layout.findAll(index, layout.normal, NORMAL_PREFIX + E57Format.NORMAL_X,
                    NORMAL_PREFIX + E57Format.NORMAL_Y, NORMAL_PREFIX + E57Format.NORMAL_Z);
            if (layout.findAll(index, layout.color, E57Format.COLOR_RED, E57Format.COLOR_GREEN,
                    E57Format.COLOR_BLUE)) {
                layout.setColorScale(scan);
            }
            layout.intensity = index.getOrDefault(E57Format.INTENSITY, -1);
            if (attributes) {
                layout.selectAttributes(fields);
            }
            return layout;
        }

        /**
         * Finds three fields.
         *
         * @param index  index of the fields by name.
         * @param target array where the indices are stored. It is left untouched when a field is missing.
         * @param names  names of the fields.
         * @return true if the three fields exist.
         */
        private boolean findAll(final Map<String, Integer> index, final int[] target,
                                final String... names) {
            for (final var name : names) {
                if (!index.containsKey(name)) {
                    return false;
                }
            }
            for (var i = 0; i < AXES; i++) {
                target[i] = index.get(names[i]);
            }
            return true;
        }

        /**
         * Computes the scale of each colour channel from the limits of the scan or the range of the fields.
         *
         * @param scan scan.
         */
        private void setColorScale(final E57Scan scan) {
            final var limits = scan.colorLimits();
            for (var c = 0; c < AXES; c++) {
                double min;
                double max;
                if (limits != null && limits.length >= 2 * AXES) {
                    min = limits[2 * c];
                    max = limits[2 * c + 1];
                } else {
                    final var field = scan.fields().get(color[c]);
                    switch (field.kind()) {
                        case INTEGER -> {
                            min = field.minimum();
                            max = field.maximum();
                        }
                        case SCALED_INTEGER -> {
                            min = field.minimum() * field.scale() + field.offset();
                            max = field.maximum() * field.scale() + field.offset();
                        }
                        default -> {
                            // a float field without limits: 0 to 1 until the data shows larger values
                            min = 0.0;
                            max = 1.0;
                            colorRangeUndecided = true;
                        }
                    }
                }
                colorMin[c] = min;
                colorFactor[c] = max > min ? MAX_COLOR / (max - min) : 0.0;
            }
        }

        /**
         * Selects the intensity and the fields that are not mapped as attributes.
         *
         * @param fields fields of the scan.
         */
        private void selectAttributes(final List<E57Field> fields) {
            final var indices = new ArrayList<Integer>();
            final var names = new ArrayList<String>();
            if (intensity >= 0) {
                indices.add(intensity);
                names.add(ATTRIBUTE_INTENSITY);
            }
            for (var i = 0; i < fields.size(); i++) {
                final var name = fields.get(i).name();
                if (!RESERVED.contains(name) && !names.contains(name)) {
                    indices.add(i);
                    names.add(name);
                }
            }
            attributes = indices.stream().mapToInt(Integer::intValue).toArray();
            attributeNames = names.toArray(new String[0]);
        }
    }

    /**
     * Scan to be read with its layout.
     *
     * @param scan   scan.
     * @param layout layout of its fields.
     */
    private record ScanEntry(E57Scan scan, E57ScanLayout layout) {
    }

    /**
     * Iterator that reads the points of the scans of an E57 file in chunks.
     */
    private final class E57ReaderIterator implements DataChunkIterator {

        /**
         * Reader of the pages.
         */
        private final E57PagedReader paged;

        /**
         * Scans that have points and coordinates.
         */
        private final List<ScanEntry> entries = new ArrayList<>();

        /**
         * Total number of records of the scans to be read.
         */
        private final long totalRecords;

        /**
         * Origin subtracted from the coordinates.
         */
        private final double[] origin = new double[AXES];

        /**
         * Rotation of the pose of the current scan, row by row.
         */
        private final double[][] rotation = new double[AXES][AXES];

        /**
         * Translation of the pose of the current scan.
         */
        private final double[] translation = new double[AXES];

        /**
         * Minimum of each axis of the chunk being built.
         */
        private final float[] min = new float[AXES];

        /**
         * Maximum of each axis of the chunk being built.
         */
        private final float[] max = new float[AXES];

        /**
         * Index of the next scan to be opened.
         */
        private int nextScan;

        /**
         * Scan being read, or null.
         */
        private ScanEntry current;

        /**
         * Decoder of the scan being read, or null.
         */
        private E57VectorDecoder decoder;

        /**
         * Decoded values of a batch, one array per field.
         */
        private double[][] batch;

        /**
         * Number of records of the current scan not read yet.
         */
        private long scanRemaining;

        /**
         * Number of records read in all the scans.
         */
        private long recordsDone;

        /**
         * Fraction at which the progress was last notified.
         */
        private float previousProgress;

        /**
         * Indicates whether the origin has been resolved.
         */
        private boolean originResolved;

        /**
         * Chunk that will be returned by the next call, or null when there are no more.
         */
        private DataChunk pending;

        /**
         * Listener notified when this iterator finishes.
         */
        private DataChunkIteratorListener listener;

        /**
         * Coordinates of the chunk being built.
         */
        private float[] coords;

        /**
         * Colours of the chunk being built, or null.
         */
        private short[] colors;

        /**
         * Normals of the chunk being built, or null.
         */
        private float[] normals;

        /**
         * Attribute values of the chunk being built.
         */
        private float[][] values;

        /**
         * Number of points of the chunk being built.
         */
        private int count;

        /**
         * Constructor. Reads the header and the XML, and prepares the first chunk.
         *
         * @param reader loader that creates this iterator.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the file is not valid or a page does not match its CRC.
         */
        E57ReaderIterator(final E57Reader reader) throws IOException, GeometryDataException {
            paged = new E57PagedReader(fileAccess);
            var total = 0L;
            for (final var scan : readDocument(paged).getScans()) {
                if (scan.recordCount() > 0 && !scan.fields().isEmpty()) {
                    final var layout = E57ScanLayout.of(scan, reader.extraAttributesEnabled);
                    if (layout != null) {
                        entries.add(new ScanEntry(scan, layout));
                        total += scan.recordCount();
                    }
                }
            }
            totalRecords = total;
            resolveOrigin(0.0, 0.0, 0.0);
            pending = fetch();
        }

        /**
         * Indicates whether more chunks can be read.
         *
         * @return true if a chunk is available.
         */
        @Override
        public boolean hasNext() {
            return pending != null;
        }

        /**
         * Reads the next chunk.
         *
         * @return chunk of points.
         * @throws NotAvailableException if no more chunks are available.
         * @throws GeometryDataException if the file is corrupted.
         * @throws IOException           if an I/O error occurs.
         */
        @Override
        public DataChunk next() throws NotAvailableException, GeometryDataException, IOException {
            if (fileAccess == null) {
                throw new IOException();
            }
            if (!hasNext()) {
                throw new NotAvailableException();
            }
            return readChunkReleasingLockOnFailure(() -> {
                final var chunk = pending;
                pending = fetch();
                if (pending == null && listener != null) {
                    listener.onIteratorFinished(this);
                }
                return chunk;
            });
        }

        /**
         * Sets the listener notified when this iterator finishes.
         *
         * @param listener listener to be set.
         */
        void setListener(final DataChunkIteratorListener listener) {
            this.listener = listener;
        }

        /**
         * Reads the next chunk with points, moving to the following scans when needed.
         *
         * @return chunk, or null when there are no more.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the file is corrupted.
         */
        private DataChunk fetch() throws IOException, GeometryDataException {
            while (decoder != null || openNextScan()) {
                final var chunk = readChunk();
                if (chunk != null) {
                    return chunk;
                }
            }
            return null;
        }

        /**
         * Opens the next scan, if any.
         *
         * @return true if a scan has been opened.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the binary section is not valid.
         */
        private boolean openNextScan() throws IOException, GeometryDataException {
            if (nextScan >= entries.size()) {
                return false;
            }
            current = entries.get(nextScan++);
            final var scan = current.scan();
            decoder = new E57VectorDecoder(paged, scan);
            scanRemaining = scan.recordCount();
            final var size = (int) Math.min(BATCH_RECORDS, scanRemaining);
            batch = new double[scan.fields().size()][size];
            buildPose(scan);
            return true;
        }

        /**
         * Builds the rotation matrix of the pose of a scan, once, from its quaternion.
         *
         * @param scan scan.
         */
        private void buildPose(final E57Scan scan) {
            Arrays.fill(translation, 0.0);
            for (var r = 0; r < AXES; r++) {
                Arrays.fill(rotation[r], 0.0);
                rotation[r][r] = 1.0;
            }
            if (!poseApplied) {
                return;
            }
            final var q = scan.rotation();
            if (q != null && q.length >= QUATERNION_LENGTH) {
                var sum = 0.0;
                for (var i = 0; i < QUATERNION_LENGTH; i++) {
                    sum += q[i] * q[i];
                }
                final var norm = Math.sqrt(sum);
                if (norm > 0.0 && Double.isFinite(norm)) {
                    final var quaternion = new Quaternion(q[0] / norm, q[1] / norm, q[2] / norm,
                            q[QUATERNION_LENGTH - 1] / norm);
                    final var matrix = quaternion.toMatrixRotation().getInternalMatrix();
                    for (var r = 0; r < AXES; r++) {
                        for (var c = 0; c < AXES; c++) {
                            rotation[r][c] = matrix.getElementAt(r, c);
                        }
                    }
                }
            }
            final var t = scan.translation();
            if (t != null && t.length >= AXES) {
                System.arraycopy(t, 0, translation, 0, AXES);
            }
        }

        /**
         * Reads the points of the current scan into a chunk, until the chunk is full or the scan ends.
         *
         * @return chunk, or null if the rest of the scan has no valid points.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the file is corrupted.
         */
        private DataChunk readChunk() throws IOException, GeometryDataException {
            final var layout = current.layout();
            final var capacity = (int) Math.min(getEffectiveMaxVerticesInChunk(), scanRemaining);
            coords = new float[AXES * capacity];
            colors = layout.color[0] >= 0 ? new short[AXES * capacity] : null;
            normals = layout.normal[0] >= 0 ? new float[AXES * capacity] : null;
            values = new float[layout.attributes.length][capacity];
            count = 0;
            Arrays.fill(min, Float.MAX_VALUE);
            Arrays.fill(max, -Float.MAX_VALUE);

            while (count < capacity && scanRemaining > 0) {
                final var wanted = (int) Math.min(Math.min(capacity - count, batch[0].length), scanRemaining);
                final var read = decoder.read(batch, wanted);
                if (read == 0) {
                    scanRemaining = 0;
                    break;
                }
                scanRemaining -= read;
                recordsDone += read;
                appendPoints(layout, read);
                notifyProgress();
            }
            if (scanRemaining == 0) {
                decoder = null;
            }
            return count == 0 ? null : buildChunk(layout);
        }

        /**
         * Decides the range of float colours that have no limits from the records of the batch: 0 to 255 when
         * a value is above 1, and 0 to 1 otherwise. A batch with no colour above 0 decides nothing.
         *
         * @param layout layout of the fields.
         * @param read   number of records of the batch.
         */
        private void decideColorRange(final E57ScanLayout layout, final int read) {
            var largest = 0.0;
            for (var c = 0; c < AXES; c++) {
                final var channel = batch[layout.color[c]];
                for (var r = 0; r < read; r++) {
                    largest = Math.max(largest, channel[r]);
                }
            }
            if (largest > 0.0) {
                layout.colorRangeUndecided = false;
                if (largest > 1.0) {
                    Arrays.fill(layout.colorFactor, 1.0);
                }
            }
        }

        /**
         * Converts the decoded records of the batch and appends the valid ones to the chunk being built.
         *
         * @param layout layout of the fields.
         * @param read   number of records of the batch.
         */
        private void appendPoints(final E57ScanLayout layout, final int read) {
            if (layout.colorRangeUndecided) {
                decideColorRange(layout, read);
            }
            final var p = layout.position;
            for (var r = 0; r < read; r++) {
                if (layout.invalid >= 0 && batch[layout.invalid][r] != 0.0) {
                    continue;
                }
                var x = batch[p[0]][r];
                var y = batch[p[1]][r];
                var z = batch[p[2]][r];
                if (layout.spherical) {
                    final var cosEl = Math.cos(z);
                    final var range = x;
                    x = range * cosEl * Math.cos(y);
                    y = range * cosEl * Math.sin(y);
                    z = range * Math.sin(z);
                }
                if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) {
                    continue;
                }
                final var wx = rotation[0][0] * x + rotation[0][1] * y + rotation[0][2] * z + translation[0];
                final var wy = rotation[1][0] * x + rotation[1][1] * y + rotation[1][2] * z + translation[1];
                final var wz = rotation[2][0] * x + rotation[2][1] * y + rotation[2][2] * z + translation[2];
                if (!originResolved) {
                    resolveOrigin(wx, wy, wz);
                    origin[0] = originX();
                    origin[1] = originY();
                    origin[2] = originZ();
                    originResolved = true;
                }
                store(count * AXES, (float) (wx - origin[0]), (float) (wy - origin[1]), (float) (wz - origin[2]));
                storeOthers(layout, r);
                count++;
            }
        }

        /**
         * Stores the coordinates of a point and updates the bounds.
         *
         * @param at the index in the coordinates array.
         * @param x  X coordinate.
         * @param y  Y coordinate.
         * @param z  Z coordinate.
         */
        private void store(final int at, final float x, final float y, final float z) {
            coords[at] = x;
            coords[at + 1] = y;
            coords[at + 2] = z;
            min[0] = Math.min(min[0], x);
            min[1] = Math.min(min[1], y);
            min[2] = Math.min(min[2], z);
            max[0] = Math.max(max[0], x);
            max[1] = Math.max(max[1], y);
            max[2] = Math.max(max[2], z);
        }

        /**
         * Stores the colour, normal and attributes of a point of the batch.
         *
         * @param layout layout of the fields.
         * @param r      index of the record in the batch.
         */
        private void storeOthers(final E57ScanLayout layout, final int r) {
            final var at = count * AXES;
            if (colors != null) {
                for (var c = 0; c < AXES; c++) {
                    final var scaled = (batch[layout.color[c]][r] - layout.colorMin[c]) * layout.colorFactor[c];
                    colors[at + c] = (short) Math.max(0, Math.min((int) MAX_COLOR, Math.round(scaled)));
                }
            }
            if (normals != null) {
                final var nx = batch[layout.normal[0]][r];
                final var ny = batch[layout.normal[1]][r];
                final var nz = batch[layout.normal[2]][r];
                normals[at] = (float) (rotation[0][0] * nx + rotation[0][1] * ny + rotation[0][2] * nz);
                normals[at + 1] = (float) (rotation[1][0] * nx + rotation[1][1] * ny + rotation[1][2] * nz);
                normals[at + 2] = (float) (rotation[2][0] * nx + rotation[2][1] * ny + rotation[2][2] * nz);
            }
            for (var a = 0; a < values.length; a++) {
                values[a][count] = (float) batch[layout.attributes[a]][r];
            }
        }

        /**
         * Builds the chunk with the points read.
         *
         * @param layout layout of the fields.
         * @return chunk.
         */
        private DataChunk buildChunk(final E57ScanLayout layout) {
            final var chunk = new DataChunk();
            chunk.setPrimitiveType(PrimitiveType.POINTS);
            final var name = current.scan().name();
            if (name != null) {
                chunk.setName(name);
            }
            chunk.setVerticesCoordinatesData(Arrays.copyOf(coords, AXES * count));
            chunk.setMinX(min[0]);
            chunk.setMinY(min[1]);
            chunk.setMinZ(min[2]);
            chunk.setMaxX(max[0]);
            chunk.setMaxY(max[1]);
            chunk.setMaxZ(max[2]);
            if (colors != null) {
                chunk.setColorData(Arrays.copyOf(colors, AXES * count));
                chunk.setColorComponents(AXES);
            }
            if (normals != null) {
                chunk.setNormalsData(Arrays.copyOf(normals, AXES * count));
            }
            for (var a = 0; a < values.length; a++) {
                chunk.addVertexAttribute(new VertexAttribute(layout.attributeNames[a], 1,
                        Arrays.copyOf(values[a], count)));
            }
            return chunk;
        }

        /**
         * Notifies the progress, as the fraction of the points read, when it changed enough.
         */
        private void notifyProgress() {
            if (E57Reader.this.listener == null || totalRecords == 0) {
                return;
            }
            final var progress = (float) recordsDone / totalRecords;
            if (progress - previousProgress >= PROGRESS_DELTA) {
                previousProgress = progress;
                E57Reader.this.listener.onReadProgressChange(E57Reader.this, progress);
            }
        }
    }
}
