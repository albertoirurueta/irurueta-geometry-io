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

import java.util.Arrays;

/**
 * Track of a structure-from-motion reconstruction: a 3D point with its colour, its reprojection error and the
 * observations that triangulate it.
 * <p>
 * Observations are parallel arrays with one element per image: the id of the image, the index of the keypoint in
 * that image (-1 when the format has none) and the pixel coordinates of the observation (NaN when the format does
 * not store them). Pixel coordinates follow the convention of {@link SfMImage}. Arrays are kept by reference.
 * <p>
 * {@link #hasCoordinates()} is false when the reader that produced the track does not read the coordinates of the
 * point.
 */
public final class SfMTrack {

    /**
     * Identifier of the point.
     */
    private final long pointId;

    /**
     * Coordinates of the point.
     */
    private final double x;

    /**
     * Coordinates of the point.
     */
    private final double y;

    /**
     * Coordinates of the point.
     */
    private final double z;

    /**
     * Whether the coordinates are known.
     */
    private final boolean coordinates;

    /**
     * Red component, 0 to 255.
     */
    private final int red;

    /**
     * Green component, 0 to 255.
     */
    private final int green;

    /**
     * Blue component, 0 to 255.
     */
    private final int blue;

    /**
     * Reprojection error, NaN when unknown.
     */
    private final double error;

    /**
     * Identifiers of the images.
     */
    private final long[] imageIds;

    /**
     * Indices of the keypoints.
     */
    private final int[] point2DIndices;

    /**
     * Horizontal pixel coordinates.
     */
    private final double[] observationX;

    /**
     * Vertical pixel coordinates.
     */
    private final double[] observationY;

    /**
     * Constructor.
     *
     * @param builder builder with the values.
     */
    private SfMTrack(final Builder builder) {
        final var length = builder.imageIds.length;
        this.pointId = builder.pointId;
        this.coordinates = builder.coordinates;
        this.x = builder.x;
        this.y = builder.y;
        this.z = builder.z;
        this.red = builder.red;
        this.green = builder.green;
        this.blue = builder.blue;
        this.error = builder.error;
        this.imageIds = builder.imageIds;
        this.point2DIndices = builder.point2DIndices != null ? builder.point2DIndices : filled(length, -1);
        this.observationX = builder.observationX != null ? builder.observationX : filled(length, Double.NaN);
        this.observationY = builder.observationY != null ? builder.observationY : filled(length, Double.NaN);
    }

    /**
     * Gets the identifier of the point.
     *
     * @return identifier.
     */
    public long getPointId() {
        return pointId;
    }

    /**
     * Gets the X coordinate.
     *
     * @return X coordinate.
     */
    public double getX() {
        return x;
    }

    /**
     * Gets the Y coordinate.
     *
     * @return Y coordinate.
     */
    public double getY() {
        return y;
    }

    /**
     * Gets the Z coordinate.
     *
     * @return Z coordinate.
     */
    public double getZ() {
        return z;
    }

    /**
     * Indicates whether the coordinates are known.
     *
     * @return true if {@link #getX()}, {@link #getY()} and {@link #getZ()} are valid.
     */
    public boolean hasCoordinates() {
        return coordinates;
    }

    /**
     * Gets the red component.
     *
     * @return red, 0 to 255.
     */
    public int getRed() {
        return red;
    }

    /**
     * Gets the green component.
     *
     * @return green, 0 to 255.
     */
    public int getGreen() {
        return green;
    }

    /**
     * Gets the blue component.
     *
     * @return blue, 0 to 255.
     */
    public int getBlue() {
        return blue;
    }

    /**
     * Gets the reprojection error.
     *
     * @return error, NaN when unknown.
     */
    public double getError() {
        return error;
    }

    /**
     * Gets the number of observations.
     *
     * @return length of the track.
     */
    public int getLength() {
        return imageIds.length;
    }

    /**
     * Gets the identifiers of the images that observe the point.
     *
     * @return identifiers, kept by reference.
     */
    public long[] getImageIds() {
        return imageIds;
    }

    /**
     * Gets the indices of the keypoints of each observation.
     *
     * @return indices, -1 when the format has none. Kept by reference.
     */
    public int[] getPoint2DIndices() {
        return point2DIndices;
    }

    /**
     * Gets the horizontal pixel coordinates of each observation.
     *
     * @return coordinates, NaN when the format does not store them. Kept by reference.
     */
    public double[] getObservationX() {
        return observationX;
    }

    /**
     * Gets the vertical pixel coordinates of each observation.
     *
     * @return coordinates, NaN when the format does not store them. Kept by reference.
     */
    public double[] getObservationY() {
        return observationY;
    }

    /**
     * Creates an array of doubles with a value.
     *
     * @param length length.
     * @param value  value.
     * @return array.
     */
    private static double[] filled(final int length, final double value) {
        final var result = new double[length];
        Arrays.fill(result, value);
        return result;
    }

    /**
     * Creates an array of ints with a value.
     *
     * @param length length.
     * @param value  value.
     * @return array.
     */
    private static int[] filled(final int length, final int value) {
        final var result = new int[length];
        Arrays.fill(result, value);
        return result;
    }

    /**
     * Builder of tracks.
     */
    public static final class Builder {

        /**
         * Identifier of the point.
         */
        private long pointId;

        /**
         * Whether the coordinates are known.
         */
        private boolean coordinates;

        /**
         * X coordinate.
         */
        private double x;

        /**
         * Y coordinate.
         */
        private double y;

        /**
         * Z coordinate.
         */
        private double z;

        /**
         * Red component.
         */
        private int red;

        /**
         * Green component.
         */
        private int green;

        /**
         * Blue component.
         */
        private int blue;

        /**
         * Reprojection error.
         */
        private double error = Double.NaN;

        /**
         * Identifiers of the images.
         */
        private long[] imageIds = new long[0];

        /**
         * Indices of the keypoints.
         */
        private int[] point2DIndices;

        /**
         * Horizontal pixel coordinates.
         */
        private double[] observationX;

        /**
         * Vertical pixel coordinates.
         */
        private double[] observationY;

        /**
         * Sets the identifier of the point.
         *
         * @param newPointId identifier.
         * @return this builder.
         */
        public Builder pointId(final long newPointId) {
            this.pointId = newPointId;
            return this;
        }

        /**
         * Sets the coordinates of the point, which then are known.
         *
         * @param newX X coordinate.
         * @param newY Y coordinate.
         * @param newZ Z coordinate.
         * @return this builder.
         */
        public Builder coordinates(final double newX, final double newY, final double newZ) {
            this.coordinates = true;
            this.x = newX;
            this.y = newY;
            this.z = newZ;
            return this;
        }

        /**
         * Sets the colour of the point.
         *
         * @param newRed   red component, 0 to 255.
         * @param newGreen green component, 0 to 255.
         * @param newBlue  blue component, 0 to 255.
         * @return this builder.
         */
        public Builder color(final int newRed, final int newGreen, final int newBlue) {
            this.red = newRed;
            this.green = newGreen;
            this.blue = newBlue;
            return this;
        }

        /**
         * Sets the reprojection error. By default it is NaN (unknown).
         *
         * @param newError error.
         * @return this builder.
         */
        public Builder error(final double newError) {
            this.error = newError;
            return this;
        }

        /**
         * Sets the observations. Arrays are kept by reference.
         *
         * @param newImageIds       identifiers of the images that observe the point.
         * @param newPoint2DIndices indices of the keypoints in each image, or null when the format has none (-1 is
         *                       used).
         * @param newObservationX   horizontal pixel coordinates of each observation, or null when unknown (NaN is
         *                       used).
         * @param newObservationY   vertical pixel coordinates of each observation, or null when unknown (NaN is
         *                       used).
         * @return this builder.
         */
        public Builder observations(final long[] newImageIds, final int[] newPoint2DIndices,
                                    final double[] newObservationX, final double[] newObservationY) {
            this.imageIds = newImageIds;
            this.point2DIndices = newPoint2DIndices;
            this.observationX = newObservationX;
            this.observationY = newObservationY;
            return this;
        }

        /**
         * Builds the track.
         *
         * @return track.
         * @throws IllegalArgumentException if the image ids are null or an array has another length.
         */
        public SfMTrack build() {
            if (imageIds == null) {
                throw new IllegalArgumentException("imageIds must not be null");
            }
            final var length = imageIds.length;
            if (point2DIndices != null && point2DIndices.length != length
                    || observationX != null && observationX.length != length
                    || observationY != null && observationY.length != length) {
                throw new IllegalArgumentException("arrays must have the same length");
            }
            return new SfMTrack(this);
        }
    }
}
