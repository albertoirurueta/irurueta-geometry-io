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

import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Base class of the loaders of structure-from-motion (SfM) reconstructions: COLMAP, NVM, Bundler, Meshroom and the
 * images of E57 files.
 * <p>
 * A reconstruction holds cameras, images with their poses and 2D observations, and a sparse cloud of 3D points
 * with the tracks that link each point to its observations. The sparse points are returned through the usual
 * {@link #read()} as points chunks with colour and, when the format has them, the extra attributes
 * {@link #ERROR_ATTRIBUTE} and {@link #TRACK_LENGTH_ATTRIBUTE}.
 * <p>
 * Memory rule: the cameras are a short list that is read once and kept in memory ({@link #getCameras()}), while
 * images and tracks can hold millions of observations and are therefore streamed, one at a time, through
 * {@link #images()} and {@link #tracks()}. Each iterator opens its own file access over the file, so it can be used
 * while {@link #read()} is not running. This loader is locked while an iterator is open, and closing the iterator
 * releases it.
 * <p>
 * This class is needed because {@code irurueta-geometry} has no reader of SfM reconstructions: it only provides
 * the types used by the API (cameras, quaternions, points and lens distortion).
 */
public abstract class SfMReader extends PointCloudReader {

    /**
     * Name of the points attribute that holds the reprojection error of each point.
     */
    public static final String ERROR_ATTRIBUTE = "error";

    /**
     * Name of the points attribute that holds the number of observations of each point.
     */
    public static final String TRACK_LENGTH_ATTRIBUTE = "track_length";

    /**
     * Cameras read from the file, null until read.
     */
    private List<SfMCamera> cameras;

    /**
     * Cameras by identifier, null until the cameras are read.
     */
    private Map<Long, SfMCamera> camerasById;

    /**
     * Default constructor.
     */
    protected SfMReader() {
        super();
    }

    /**
     * Constructor.
     *
     * @param f file to be read.
     * @throws IOException raised if provided file does not exist or an I/O exception occurs.
     */
    protected SfMReader(final File f) throws IOException {
        super(f);
    }

    /**
     * Constructor.
     *
     * @param listener listener to notify start, end and progress events.
     */
    protected SfMReader(final GeometryReaderListener listener) {
        super(listener);
    }

    /**
     * Constructor.
     *
     * @param f        file to be read.
     * @param listener listener to notify start, end and progress events.
     * @throws IOException raised if provided file does not exist or an I/O exception occurs.
     */
    protected SfMReader(final File f, final GeometryReaderListener listener) throws IOException {
        super(f, listener);
    }

    /**
     * Sets the file to be read and discards the cameras read from the previous one.
     *
     * @param f file to be read.
     * @throws LockedException raised if this instance is locked.
     * @throws IOException     raised if the file does not exist or an I/O exception occurs.
     */
    @Override
    public synchronized void setFile(final File f) throws LockedException, IOException {
        super.setFile(f);
        cameras = null;
        camerasById = null;
    }

    /**
     * Gets the cameras of the reconstruction. They are read once and kept in memory.
     *
     * @return unmodifiable list of cameras.
     * @throws LockedException       raised if this instance is locked and the cameras were not read yet.
     * @throws NotReadyException     raised if no file has been set.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is malformed.
     */
    public synchronized List<SfMCamera> getCameras()
            throws LockedException, NotReadyException, IOException, GeometryDataException {
        if (cameras != null) {
            return cameras;
        }
        acquire();
        try {
            final var read = List.copyOf(readCameras());
            final var index = HashMap.<Long, SfMCamera>newHashMap(read.size());
            for (final var camera : read) {
                // the first camera wins when an identifier is repeated
                index.putIfAbsent(camera.getId(), camera);
            }
            camerasById = index;
            cameras = read;
        } finally {
            setLocked(false);
        }
        return cameras;
    }

    /**
     * Gets a camera by its identifier. The cameras are indexed by identifier when they are read, so that looking up
     * the camera of every image takes linear time in models with one camera per image.
     *
     * @param id identifier of the camera.
     * @return the camera, or null if there is none with that identifier.
     * @throws LockedException       raised if this instance is locked and the cameras were not read yet.
     * @throws NotReadyException     raised if no file has been set.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is malformed.
     */
    public synchronized SfMCamera getCamera(final long id)
            throws LockedException, NotReadyException, IOException, GeometryDataException {
        getCameras();
        return camerasById.get(id);
    }

    /**
     * Gets the number of images of the reconstruction.
     *
     * @return number of images.
     * @throws LockedException       raised if this instance is locked.
     * @throws NotReadyException     raised if no file has been set.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is malformed.
     */
    public abstract long getImageCount() throws LockedException, NotReadyException, IOException, GeometryDataException;

    /**
     * Gets the number of sparse 3D points of the reconstruction.
     *
     * @return number of points.
     * @throws LockedException       raised if this instance is locked.
     * @throws NotReadyException     raised if no file has been set.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is malformed.
     */
    public abstract long getPointCount() throws LockedException, NotReadyException, IOException, GeometryDataException;

    /**
     * Opens an iterator over the images. This loader remains locked until the iterator is closed.
     *
     * @return iterator over the images, which must be closed.
     * @throws LockedException       raised if this instance is locked.
     * @throws NotReadyException     raised if no file has been set.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is malformed.
     */
    public SfMImageIterator images() throws LockedException, NotReadyException, IOException, GeometryDataException {
        acquire();
        final SfMImageIterator iterator;
        try {
            iterator = openImages();
        } catch (final IOException | GeometryDataException | RuntimeException e) {
            setLocked(false);
            throw e;
        }
        return new LockedImageIterator(iterator);
    }

    /**
     * Opens an iterator over the tracks of the sparse points. This loader remains locked until the iterator is
     * closed.
     *
     * @return iterator over the tracks, which must be closed.
     * @throws LockedException       raised if this instance is locked.
     * @throws NotReadyException     raised if no file has been set.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is malformed.
     */
    public SfMTrackIterator tracks() throws LockedException, NotReadyException, IOException, GeometryDataException {
        acquire();
        final SfMTrackIterator iterator;
        try {
            iterator = openTracks();
        } catch (final IOException | GeometryDataException | RuntimeException e) {
            setLocked(false);
            throw e;
        }
        return new LockedTrackIterator(iterator);
    }

    /**
     * Indicates whether the file stores the observations of each image, so that {@link #images()} returns them.
     * COLMAP does; NVM, Bundler and Meshroom store observations per point, and images then have none.
     *
     * @return true if images have observations.
     */
    public abstract boolean hasImageObservations();

    /**
     * Indicates whether the file has tracks, that is, the observations of each sparse point.
     *
     * @return true if {@link #tracks()} returns tracks.
     */
    public abstract boolean hasTracks();

    /**
     * Reads the cameras from the file. It is called once, while this loader is locked.
     *
     * @return cameras of the file.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is malformed.
     */
    protected abstract List<SfMCamera> readCameras() throws IOException, GeometryDataException;

    /**
     * Opens an iterator over the images, using its own file access over the file. It is called while this loader is
     * locked, which is released by closing the iterator returned by {@link #images()}.
     *
     * @return iterator over the images.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is malformed.
     */
    protected abstract SfMImageIterator openImages() throws IOException, GeometryDataException;

    /**
     * Opens an iterator over the tracks, using its own file access over the file. It is called while this loader is
     * locked, which is released by closing the iterator returned by {@link #tracks()}.
     *
     * @return iterator over the tracks.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is malformed.
     */
    protected abstract SfMTrackIterator openTracks() throws IOException, GeometryDataException;

    /**
     * Builds a chunk of points with colours and the attribute {@link #TRACK_LENGTH_ATTRIBUTE}.
     *
     * @param coordinates  coordinates of the points, relative to the origin.
     * @param colors       colour components, three per point.
     * @param trackLengths number of observations of each point.
     * @return chunk, with its bounds.
     */
    static DataChunk toPointsChunk(final float[] coordinates, final short[] colors, final float[] trackLengths) {
        final var axes = 3;
        final var min = new float[axes];
        final var max = new float[axes];
        Arrays.fill(min, Float.MAX_VALUE);
        Arrays.fill(max, -Float.MAX_VALUE);
        for (var i = 0; i < coordinates.length; i++) {
            final var axis = i % axes;
            min[axis] = Math.min(min[axis], coordinates[i]);
            max[axis] = Math.max(max[axis], coordinates[i]);
        }
        final var chunk = new DataChunk();
        chunk.setPrimitiveType(PrimitiveType.POINTS);
        chunk.setVerticesCoordinatesData(coordinates);
        chunk.setMinX(min[0]);
        chunk.setMinY(min[1]);
        chunk.setMinZ(min[2]);
        chunk.setMaxX(max[0]);
        chunk.setMaxY(max[1]);
        chunk.setMaxZ(max[2]);
        chunk.setColorData(colors);
        chunk.setColorComponents(axes);
        chunk.addVertexAttribute(new VertexAttribute(TRACK_LENGTH_ATTRIBUTE, 1, trackLengths));
        return chunk;
    }

    /**
     * Checks that this loader is ready and not locked, and locks it.
     *
     * @throws LockedException   if this instance is locked.
     * @throws NotReadyException if no file has been set.
     */
    private synchronized void acquire() throws LockedException, NotReadyException {
        if (isLocked()) {
            throw new LockedException();
        }
        if (!isReady()) {
            throw new NotReadyException();
        }
        setLocked(true);
    }

    // CPD-OFF: the two iterator wrappers differ only in their element type.

    /**
     * Image iterator that unlocks this loader when closed.
     */
    private final class LockedImageIterator implements SfMImageIterator {

        /**
         * Wrapped iterator.
         */
        private final SfMImageIterator iterator;

        /**
         * Constructor.
         *
         * @param iterator wrapped iterator.
         */
        private LockedImageIterator(final SfMImageIterator iterator) {
            this.iterator = iterator;
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public boolean hasNext() {
            return iterator.hasNext();
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public SfMImage next() throws GeometryDataException, IOException {
            return iterator.next();
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public void close() throws IOException {
            try {
                iterator.close();
            } finally {
                setLocked(false);
            }
        }
    }

    /**
     * Track iterator that unlocks this loader when closed.
     */
    private final class LockedTrackIterator implements SfMTrackIterator {

        /**
         * Wrapped iterator.
         */
        private final SfMTrackIterator iterator;

        /**
         * Constructor.
         *
         * @param iterator wrapped iterator.
         */
        private LockedTrackIterator(final SfMTrackIterator iterator) {
            this.iterator = iterator;
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public boolean hasNext() {
            return iterator.hasNext();
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public SfMTrack next() throws GeometryDataException, IOException {
            return iterator.next();
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public void close() throws IOException {
            try {
                iterator.close();
            } finally {
                setLocked(false);
            }
        }
    }

    // CPD-ON
}
