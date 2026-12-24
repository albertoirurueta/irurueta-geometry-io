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

/**
 * Base class of the readers of point cloud formats (XYZ, PCD, E57 and LAS).
 * <p>
 * Point clouds often hold {@code double} coordinates with large values (e.g. UTM coordinates of
 * 4 500 000 m), while {@link DataChunk} holds {@code float} coordinates, which only resolve about 0.5 m there.
 * To keep the precision, readers subtract a {@code double} origin before converting coordinates to {@code float}
 * and make it available through {@link #getOrigin()}.
 * <p>
 * By default the origin is automatic: for each axis it is 0 when the magnitude of the coordinate of the first
 * point is below {@link #ORIGIN_THRESHOLD}, otherwise that coordinate rounded down to a whole number. The origin
 * can be fixed with {@link #setOrigin(double, double, double)} or disabled with {@link #setOriginSubtracted(boolean)}.
 * The same file and settings always give the same origin.
 * <p>
 * This class is kept separate from {@link GeometryReader} because the origin only makes sense for point clouds.
 */
public abstract class PointCloudReader extends GeometryReader {

    /**
     * Default value of whether an origin is subtracted from the coordinates.
     */
    public static final boolean DEFAULT_ORIGIN_SUBTRACTED = true;

    /**
     * Magnitude of a coordinate of the first point below which the automatic origin of its axis is 0.
     * A {@code float} still resolves about 1 mm below this value.
     */
    public static final double ORIGIN_THRESHOLD = 10000.0;

    /**
     * Name of the attribute that holds the intensity of the points.
     */
    public static final String ATTRIBUTE_INTENSITY = "intensity";

    /**
     * Indicates whether an origin is subtracted from the coordinates.
     */
    private boolean originSubtracted = DEFAULT_ORIGIN_SUBTRACTED;

    /**
     * Indicates whether the origin has been fixed by the user.
     */
    private boolean originFixed;

    /**
     * X coordinate of the fixed origin.
     */
    private double fixedOriginX;

    /**
     * Y coordinate of the fixed origin.
     */
    private double fixedOriginY;

    /**
     * Z coordinate of the fixed origin.
     */
    private double fixedOriginZ;

    /**
     * X coordinate of the origin resolved for the last reading.
     */
    private double originX;

    /**
     * Y coordinate of the origin resolved for the last reading.
     */
    private double originY;

    /**
     * Z coordinate of the origin resolved for the last reading.
     */
    private double originZ;

    /**
     * Default constructor.
     */
    protected PointCloudReader() {
        super();
    }

    /**
     * Constructor.
     *
     * @param f file to be read.
     * @throws IOException raised if provided file does not exist or an I/O exception occurs.
     */
    protected PointCloudReader(final File f) throws IOException {
        super(f);
    }

    /**
     * Constructor.
     *
     * @param listener listener to notify start, end and progress events.
     */
    protected PointCloudReader(final GeometryReaderListener listener) {
        super(listener);
    }

    /**
     * Constructor.
     *
     * @param f        file to be read.
     * @param listener listener to notify start, end and progress events.
     * @throws IOException raised if provided file does not exist or an I/O exception occurs.
     */
    protected PointCloudReader(final File f, final GeometryReaderListener listener) throws IOException {
        super(f, listener);
    }

    /**
     * Indicates whether an origin is subtracted from the coordinates.
     *
     * @return true if an origin is subtracted (default), false if coordinates are kept as in the file.
     */
    public boolean isOriginSubtracted() {
        return originSubtracted;
    }

    /**
     * Sets whether an origin is subtracted from the coordinates.
     *
     * @param originSubtracted true to subtract an origin, false to keep the coordinates as in the file.
     * @throws LockedException raised if this instance is already locked.
     */
    public void setOriginSubtracted(final boolean originSubtracted) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        this.originSubtracted = originSubtracted;
    }

    /**
     * Fixes the origin to be subtracted from the coordinates, instead of computing it from the first point.
     *
     * @param x X coordinate of the origin.
     * @param y Y coordinate of the origin.
     * @param z Z coordinate of the origin.
     * @throws LockedException          raised if this instance is already locked.
     * @throws IllegalArgumentException if any value is not finite.
     */
    public void setOrigin(final double x, final double y, final double z) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) {
            throw new IllegalArgumentException("origin must be finite");
        }
        fixedOriginX = x;
        fixedOriginY = y;
        fixedOriginZ = z;
        originFixed = true;
    }

    /**
     * Clears the fixed origin, so that it is computed from the first point again.
     *
     * @throws LockedException raised if this instance is already locked.
     */
    public void clearOrigin() throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        fixedOriginX = 0.0;
        fixedOriginY = 0.0;
        fixedOriginZ = 0.0;
        originFixed = false;
    }

    /**
     * Indicates whether the origin has been fixed with {@link #setOrigin(double, double, double)}.
     *
     * @return true if the origin is fixed, false if it is automatic.
     */
    public boolean isOriginFixed() {
        return originFixed;
    }

    /**
     * Gets the origin subtracted from the coordinates of the last reading. Its value is zeros until the first chunk
     * is returned and when no origin is subtracted.
     *
     * @return a copy of the origin as an array with X, Y and Z.
     */
    public double[] getOrigin() {
        return new double[]{originX, originY, originZ};
    }

    /**
     * Resolves the origin of the reading from the coordinates of the first point: zeros when no origin is
     * subtracted, the fixed origin if set, otherwise for each axis 0 when the magnitude of the coordinate is
     * below {@link #ORIGIN_THRESHOLD} or the coordinate rounded down to a whole number.
     *
     * @param firstX X coordinate of the first point.
     * @param firstY Y coordinate of the first point.
     * @param firstZ Z coordinate of the first point.
     */
    protected final void resolveOrigin(final double firstX, final double firstY, final double firstZ) {
        if (!originSubtracted) {
            originX = 0.0;
            originY = 0.0;
            originZ = 0.0;
        } else if (originFixed) {
            originX = fixedOriginX;
            originY = fixedOriginY;
            originZ = fixedOriginZ;
        } else {
            originX = automaticOrigin(firstX);
            originY = automaticOrigin(firstY);
            originZ = automaticOrigin(firstZ);
        }
    }

    /**
     * Gets the X coordinate of the resolved origin.
     *
     * @return X coordinate of the origin.
     */
    protected final double originX() {
        return originX;
    }

    /**
     * Gets the Y coordinate of the resolved origin.
     *
     * @return Y coordinate of the origin.
     */
    protected final double originY() {
        return originY;
    }

    /**
     * Gets the Z coordinate of the resolved origin.
     *
     * @return Z coordinate of the origin.
     */
    protected final double originZ() {
        return originZ;
    }

    /**
     * Computes the automatic origin of one axis.
     *
     * @param coordinate coordinate of the first point on the axis.
     * @return 0 if the magnitude is below the threshold, otherwise the coordinate rounded down.
     */
    private static double automaticOrigin(final double coordinate) {
        return Math.abs(coordinate) < ORIGIN_THRESHOLD ? 0.0 : Math.floor(coordinate);
    }
}
