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
import com.irurueta.geometry.PinholeCamera;
import com.irurueta.geometry.Point2D;
import com.irurueta.geometry.Quaternion;

/**
 * Image of a structure-from-motion reconstruction: its pose, the camera that took it and its 2D observations.
 * <p>
 * This class exists because {@code irurueta-geometry} has no record of an image that holds a name, the identifier of
 * its camera and a list of keypoints together with the pose.
 * <p>
 * Pose convention (the one of COLMAP, used by every reader): the rotation is the world-to-camera rotation, the
 * center is the position of the camera in world coordinates, and the camera looks along +z, with x pointing right
 * and y pointing down. A world point {@code X} is in camera coordinates {@code R (X - C)}. Readers of formats that
 * use another convention convert to this one.
 * <p>
 * Pixel convention: the origin is the top-left corner of the image and y points down. When the size of the image of
 * a format that stores centred observations is unknown, observations stay centred (with y down).
 * <p>
 * Observations are two parallel arrays, and {@link #getObservationPointIds()} holds the id of the 3D point of each
 * one, or -1 when there is none. Arrays are kept by reference.
 */
public final class SfMImage {

    /**
     * Identifier of the image, as found in the file.
     */
    private final long id;

    /**
     * Name of the image (usually its file name).
     */
    private final String name;

    /**
     * Identifier of the camera.
     */
    private final long cameraId;

    /**
     * World-to-camera rotation.
     */
    private final Quaternion rotation;

    /**
     * Camera center in world coordinates.
     */
    private final InhomogeneousPoint3D center;

    /**
     * Horizontal coordinates of the observations.
     */
    private final double[] observationX;

    /**
     * Vertical coordinates of the observations.
     */
    private final double[] observationY;

    /**
     * Identifiers of the 3D points of the observations, -1 when none.
     */
    private final long[] observationPointIds;

    /**
     * Constructor.
     *
     * @param builder builder with the values.
     */
    private SfMImage(final Builder builder) {
        this.id = builder.id;
        this.name = builder.name;
        this.cameraId = builder.cameraId;
        this.rotation = builder.rotation;
        this.center = builder.center;
        this.observationX = builder.observationX;
        this.observationY = builder.observationY;
        this.observationPointIds = builder.observationPointIds;
    }

    /**
     * Gets the identifier of the image.
     *
     * @return identifier.
     */
    public long getId() {
        return id;
    }

    /**
     * Gets the name of the image.
     *
     * @return name.
     */
    public String getName() {
        return name;
    }

    /**
     * Gets the identifier of the camera.
     *
     * @return camera identifier.
     */
    public long getCameraId() {
        return cameraId;
    }

    /**
     * Gets the world-to-camera rotation.
     *
     * @return rotation.
     */
    public Quaternion getRotation() {
        return rotation;
    }

    /**
     * Gets the camera center in world coordinates.
     *
     * @return center.
     */
    public InhomogeneousPoint3D getCenter() {
        return center;
    }

    /**
     * Gets the number of observations.
     *
     * @return number of observations.
     */
    public int getObservationCount() {
        return observationX.length;
    }

    /**
     * Gets the horizontal coordinates of the observations, in pixels.
     *
     * @return horizontal coordinates, kept by reference.
     */
    public double[] getObservationX() {
        return observationX;
    }

    /**
     * Gets the vertical coordinates of the observations, in pixels.
     *
     * @return vertical coordinates, kept by reference.
     */
    public double[] getObservationY() {
        return observationY;
    }

    /**
     * Gets the identifiers of the 3D points of the observations.
     *
     * @return identifiers, -1 where an observation has no 3D point. Kept by reference.
     */
    public long[] getObservationPointIds() {
        return observationPointIds;
    }

    /**
     * Gets an observation.
     *
     * @param index index of the observation.
     * @return new point with the pixel coordinates of the observation.
     * @throws IndexOutOfBoundsException if the index is out of range.
     */
    public Point2D getObservation(final int index) {
        return new InhomogeneousPoint2D(observationX[index], observationY[index]);
    }

    /**
     * Builds the pinhole camera of this image. Lens distortion is not applied by the returned camera: use
     * {@link SfMCamera#getDistortion()} on normalised coordinates when needed.
     *
     * @param camera camera of this image.
     * @return camera that projects world points to pixels.
     * @throws IllegalArgumentException if the camera is null or not representable.
     */
    public PinholeCamera toPinholeCamera(final SfMCamera camera) {
        if (camera == null || !camera.isRepresentable()) {
            throw new IllegalArgumentException("camera must be representable");
        }
        return new PinholeCamera(camera.getIntrinsics(), rotation, center);
    }

    /**
     * Builder of images.
     */
    public static final class Builder {

        /**
         * Identifier of the image.
         */
        private long id;

        /**
         * Name of the image.
         */
        private String name;

        /**
         * Identifier of the camera.
         */
        private long cameraId;

        /**
         * World-to-camera rotation.
         */
        private Quaternion rotation;

        /**
         * Camera center.
         */
        private InhomogeneousPoint3D center;

        /**
         * Horizontal coordinates of the observations.
         */
        private double[] observationX = new double[0];

        /**
         * Vertical coordinates of the observations.
         */
        private double[] observationY = new double[0];

        /**
         * Identifiers of the 3D points of the observations.
         */
        private long[] observationPointIds = new long[0];

        /**
         * Sets the identifier of the image.
         *
         * @param newId identifier.
         * @return this builder.
         */
        public Builder id(final long newId) {
            this.id = newId;
            return this;
        }

        /**
         * Sets the name of the image. It is required.
         *
         * @param newName name.
         * @return this builder.
         */
        public Builder name(final String newName) {
            this.name = newName;
            return this;
        }

        /**
         * Sets the identifier of the camera.
         *
         * @param newCameraId camera identifier.
         * @return this builder.
         */
        public Builder cameraId(final long newCameraId) {
            this.cameraId = newCameraId;
            return this;
        }

        /**
         * Sets the pose of the image. It is required.
         *
         * @param newRotation world-to-camera rotation.
         * @param newCenter   camera center in world coordinates.
         * @return this builder.
         */
        public Builder pose(final Quaternion newRotation, final InhomogeneousPoint3D newCenter) {
            this.rotation = newRotation;
            this.center = newCenter;
            return this;
        }

        /**
         * Sets the observations. Arrays are kept by reference. By default there are none.
         *
         * @param x        horizontal coordinates in pixels.
         * @param y        vertical coordinates in pixels.
         * @param pointIds identifiers of the 3D points, -1 when none.
         * @return this builder.
         */
        public Builder observations(final double[] x, final double[] y, final long[] pointIds) {
            this.observationX = x;
            this.observationY = y;
            this.observationPointIds = pointIds;
            return this;
        }

        /**
         * Builds the image.
         *
         * @return image.
         * @throws IllegalArgumentException if the name, the rotation, the center or an array is null, or the
         *                                  arrays of observations have different lengths.
         */
        public SfMImage build() {
            if (name == null || rotation == null || center == null || observationX == null
                    || observationY == null || observationPointIds == null) {
                throw new IllegalArgumentException("name, pose and observations must not be null");
            }
            if (observationX.length != observationY.length || observationX.length != observationPointIds.length) {
                throw new IllegalArgumentException("observation arrays must have the same length");
            }
            return new SfMImage(this);
        }
    }
}
