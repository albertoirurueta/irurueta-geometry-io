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
package com.irurueta.geometry.io.internal.sfm;

import com.irurueta.geometry.InhomogeneousPoint2D;
import com.irurueta.geometry.PinholeCameraIntrinsicParameters;
import com.irurueta.geometry.Point2D;
import com.irurueta.geometry.distortion.BrownConradyDistortion;
import com.irurueta.geometry.distortion.Distortion;
import com.irurueta.geometry.distortion.FieldOfViewDistortion;
import com.irurueta.geometry.distortion.KannalaBrandtDistortion;
import com.irurueta.geometry.distortion.RadialDistortion;
import com.irurueta.geometry.distortion.RationalDistortion;
import com.irurueta.geometry.distortion.ThinPrismFisheyeDistortion;
import com.irurueta.geometry.distortion.estimators.LMSERadialDistortionEstimator;
import com.irurueta.geometry.io.SfMCamera;
import java.util.ArrayList;
import java.util.Arrays;

/**
 * Camera models of COLMAP ({@code sensor/models.h}), with the mapping of each one to the types of
 * {@code irurueta-geometry}: {@link PinholeCameraIntrinsicParameters} and the classes of the
 * {@code com.irurueta.geometry.distortion} package. Parameters of COLMAP are in pixels for the focal length and
 * the principal point, and the distortion is applied to normalised coordinates, as the {@link Distortion} classes
 * do.
 * <p>
 * Mapping: {@code SIMPLE_PINHOLE} and {@code PINHOLE} have no distortion; {@code SIMPLE_RADIAL} and {@code RADIAL}
 * use {@link RadialDistortion}; {@code OPENCV} uses {@link BrownConradyDistortion} with {@code k3 = 0};
 * {@code FULL_OPENCV} uses {@link RationalDistortion}; {@code OPENCV_FISHEYE}, {@code SIMPLE_RADIAL_FISHEYE} and
 * {@code RADIAL_FISHEYE} use {@link KannalaBrandtDistortion} (missing terms are 0); {@code FOV} uses
 * {@link FieldOfViewDistortion}; {@code THIN_PRISM_FISHEYE} uses {@link ThinPrismFisheyeDistortion}.
 * {@code RAD_TAN_THIN_PRISM_FISHEYE} and any unknown model have no equivalent in {@code irurueta-geometry}: their
 * parameters are kept raw and the camera is not representable.
 */
public enum COLMAPCameraModel {

    /**
     * Parameters: f, cx, cy.
     */
    SIMPLE_PINHOLE(0, 3),

    /**
     * Parameters: fx, fy, cx, cy.
     */
    PINHOLE(1, 4),

    /**
     * Parameters: f, cx, cy, k.
     */
    SIMPLE_RADIAL(2, 4),

    /**
     * Parameters: f, cx, cy, k1, k2.
     */
    RADIAL(3, 5),

    /**
     * Parameters: fx, fy, cx, cy, k1, k2, p1, p2.
     */
    OPENCV(4, 8),

    /**
     * Parameters: fx, fy, cx, cy, k1, k2, k3, k4.
     */
    OPENCV_FISHEYE(5, 8),

    /**
     * Parameters: fx, fy, cx, cy, k1, k2, p1, p2, k3, k4, k5, k6.
     */
    FULL_OPENCV(6, 12),

    /**
     * Parameters: fx, fy, cx, cy, omega.
     */
    FOV(7, 5),

    /**
     * Parameters: f, cx, cy, k.
     */
    SIMPLE_RADIAL_FISHEYE(8, 4),

    /**
     * Parameters: f, cx, cy, k1, k2.
     */
    RADIAL_FISHEYE(9, 5),

    /**
     * Parameters: fx, fy, cx, cy, k1, k2, p1, p2, k3, k4, sx1, sy1.
     */
    THIN_PRISM_FISHEYE(10, 12),

    /**
     * Parameters: fx, fy, cx, cy, k0..k5, p0, p1, s0..s3. Not representable in {@code irurueta-geometry}.
     */
    RAD_TAN_THIN_PRISM_FISHEYE(11, 16);

    /**
     * Prefix of the name of the model of a camera whose model id is not known.
     */
    public static final String UNKNOWN_PREFIX = "UNKNOWN_";

    /**
     * Number of points per side of the grid used to fit a radial distortion.
     */
    private static final int GRID_SIZE = 9;

    /**
     * Number of parameters of a Brown-Conrady distortion.
     */
    private static final int BROWN_CONRADY_PARAMETERS = 5;

    /**
     * Number of parameters of a Kannala-Brandt distortion.
     */
    private static final int KANNALA_BRANDT_PARAMETERS = 4;

    /**
     * Index of the principal point in the parameters of the models with a single focal length.
     */
    private static final int SINGLE_FOCAL_CX = 1;

    /**
     * Index of the principal point in the parameters of the models with two focal lengths.
     */
    private static final int TWO_FOCAL_CX = 2;

    /**
     * Number of parameters of the intrinsics of the models with two focal lengths.
     */
    private static final int TWO_FOCAL_INTRINSICS = 4;

    /**
     * Number of parameters of the intrinsics of the models with a single focal length.
     */
    private static final int SINGLE_FOCAL_INTRINSICS = 3;

    /**
     * Identifier of the model in COLMAP files.
     */
    private final int id;

    /**
     * Number of parameters.
     */
    private final int parameterCount;

    /**
     * Constructor.
     *
     * @param id             identifier of the model.
     * @param parameterCount number of parameters.
     */
    COLMAPCameraModel(final int id, final int parameterCount) {
        this.id = id;
        this.parameterCount = parameterCount;
    }

    /**
     * Gets the identifier of the model in COLMAP binary files.
     *
     * @return identifier.
     */
    public int getId() {
        return id;
    }

    /**
     * Gets the number of parameters.
     *
     * @return number of parameters.
     */
    public int getParameterCount() {
        return parameterCount;
    }

    /**
     * Finds a model by identifier.
     *
     * @param id identifier.
     * @return model, or null when unknown.
     */
    public static COLMAPCameraModel fromId(final int id) {
        for (final var model : values()) {
            if (model.id == id) {
                return model;
            }
        }
        return null;
    }

    /**
     * Finds a model by name.
     *
     * @param name name, such as {@code OPENCV}.
     * @return model, or null when unknown.
     */
    public static COLMAPCameraModel fromName(final String name) {
        for (final var model : values()) {
            if (model.name().equals(name)) {
                return model;
            }
        }
        return null;
    }

    /**
     * Creates a camera with the parameters of a model that is not known. Its parameters are kept raw.
     *
     * @param id      identifier of the camera.
     * @param modelId identifier of the unknown model.
     * @param width   width in pixels.
     * @param height  height in pixels.
     * @param params  parameters.
     * @return camera, not representable.
     */
    static SfMCamera unknownCamera(final long id, final int modelId, final int width, final int height,
                                   final double[] params) {
        return new SfMCamera(id, UNKNOWN_PREFIX + modelId, width, height, null, null, params);
    }

    /**
     * Creates a camera from the parameters of this model.
     *
     * @param cameraId identifier of the camera.
     * @param width  width in pixels.
     * @param height height in pixels.
     * @param params parameters, in the order of COLMAP. They are kept as raw parameters.
     * @return camera. It is not representable for {@link #RAD_TAN_THIN_PRISM_FISHEYE}.
     * @throws IllegalArgumentException if the number of parameters is not the one of the model.
     */
    SfMCamera toCamera(final long cameraId, final int width, final int height, final double[] params) {
        if (params.length != parameterCount) {
            throw new IllegalArgumentException("wrong number of parameters for " + name());
        }
        if (this == RAD_TAN_THIN_PRISM_FISHEYE) {
            return new SfMCamera(cameraId, name(), width, height, null, null, params);
        }
        final var single = hasSingleFocalLength();
        final var intrinsicCount = single ? SINGLE_FOCAL_INTRINSICS : TWO_FOCAL_INTRINSICS;
        final var intrinsics = single
                ? new PinholeCameraIntrinsicParameters(params[0], params[0], params[SINGLE_FOCAL_CX],
                params[SINGLE_FOCAL_CX + 1], 0.0)
                : new PinholeCameraIntrinsicParameters(params[0], params[1], params[TWO_FOCAL_CX],
                params[TWO_FOCAL_CX + 1], 0.0);
        final var d = Arrays.copyOfRange(params, intrinsicCount, params.length);
        final var distortion = switch (this) {
            case SIMPLE_PINHOLE, PINHOLE, RAD_TAN_THIN_PRISM_FISHEYE -> null;
            case SIMPLE_RADIAL, RADIAL -> new RadialDistortion(d);
            case OPENCV -> new BrownConradyDistortion(Arrays.copyOf(d, BROWN_CONRADY_PARAMETERS));
            case FULL_OPENCV -> new RationalDistortion(d);
            case OPENCV_FISHEYE, SIMPLE_RADIAL_FISHEYE, RADIAL_FISHEYE ->
                    new KannalaBrandtDistortion(Arrays.copyOf(d, KANNALA_BRANDT_PARAMETERS));
            case FOV -> new FieldOfViewDistortion(d);
            case THIN_PRISM_FISHEYE -> new ThinPrismFisheyeDistortion(d);
        };
        return new SfMCamera(cameraId, name(), width, height, intrinsics, distortion, params);
    }

    /**
     * Gets the model of COLMAP that is closest to a camera. The model of the camera is kept when it is a COLMAP
     * model that can hold it. Otherwise the model is chosen from its distortion: none gives {@link #PINHOLE}, a
     * Brown radial distortion gives {@link #SIMPLE_RADIAL} or {@link #RADIAL} (or {@link #OPENCV} when the focal
     * lengths differ), Brown-Conrady gives {@link #OPENCV} or {@link #FULL_OPENCV}, rational gives
     * {@link #FULL_OPENCV}, Kannala-Brandt gives {@link #OPENCV_FISHEYE}, field of view gives {@link #FOV}, thin
     * prism fisheye gives {@link #THIN_PRISM_FISHEYE}, and any other distortion (inverse, division) is
     * approximated by {@link #RADIAL} (or {@link #OPENCV} when the focal lengths differ).
     *
     * @param camera camera.
     * @return model of COLMAP.
     * @throws IllegalArgumentException if the camera is null, or it is not representable and its raw parameters
     *                                  are not those of a COLMAP model.
     */
    public static COLMAPCameraModel closestTo(final SfMCamera camera) {
        if (camera == null) {
            throw new IllegalArgumentException("camera must not be null");
        }
        final var named = fromName(camera.getModelName());
        if (!camera.isRepresentable()) {
            if (named != null && camera.getRawParameters().length == named.parameterCount) {
                return named;
            }
            throw new IllegalArgumentException("camera is not representable");
        }
        if (named != null && named != RAD_TAN_THIN_PRISM_FISHEYE && named.accepts(camera)) {
            return named;
        }
        final var intrinsics = camera.getIntrinsics();
        final var sameFocal = intrinsics.getHorizontalFocalLength() == intrinsics.getVerticalFocalLength();
        final var distortion = camera.getDistortion();
        if (distortion == null) {
            return PINHOLE;
        }
        if (distortion instanceof RadialDistortion radial) {
            if (!sameFocal) {
                return OPENCV;
            }
            return radial.getKParams().length <= 1 ? SIMPLE_RADIAL : RADIAL;
        }
        if (distortion instanceof BrownConradyDistortion brown) {
            return brown.getK3() == 0.0 ? OPENCV : FULL_OPENCV;
        }
        if (distortion instanceof RationalDistortion) {
            return FULL_OPENCV;
        }
        if (distortion instanceof KannalaBrandtDistortion) {
            return OPENCV_FISHEYE;
        }
        if (distortion instanceof FieldOfViewDistortion) {
            return FOV;
        }
        if (distortion instanceof ThinPrismFisheyeDistortion) {
            return THIN_PRISM_FISHEYE;
        }
        return sameFocal ? RADIAL : OPENCV;
    }

    /**
     * Indicates whether the distortion of a camera is not exactly the one of the model that is closest to it, so
     * that {@link #toParameters(SfMCamera)} has to approximate it. It happens with the inverse and division
     * distortions, which COLMAP cannot hold, and with a missing distortion of a camera that is not representable.
     *
     * @param camera camera.
     * @return true if the distortion is approximated.
     * @throws IllegalArgumentException if the camera cannot be converted (see {@link #closestTo(SfMCamera)}).
     */
    public static boolean isApproximated(final SfMCamera camera) {
        final var model = closestTo(camera);
        return camera.isRepresentable() && !model.accepts(camera);
    }

    /**
     * Gets the parameters of this model for a camera, in the order of COLMAP. A distortion that the model cannot
     * hold exactly (see {@link #isApproximated(SfMCamera)}) is fitted: the distortion is applied to a grid of
     * normalised points covering the image of the camera and a radial distortion is estimated with
     * {@link LMSERadialDistortionEstimator}. The camera must have a known size for that.
     *
     * @param camera camera. It must be convertible to this model, as {@link #closestTo(SfMCamera)} returns.
     * @return parameters.
     * @throws IllegalArgumentException if the camera is not representable and not of this model, the model is
     *                                  not the one for the camera, or a fit is needed and the size is unknown.
     */
    public double[] toParameters(final SfMCamera camera) {
        if (!camera.isRepresentable()) {
            if (closestTo(camera) != this) {
                throw new IllegalArgumentException("camera is not of model " + name());
            }
            return camera.getRawParameters().clone();
        }
        final var intrinsics = camera.getIntrinsics();
        final var fx = intrinsics.getHorizontalFocalLength();
        final var fy = intrinsics.getVerticalFocalLength();
        final var cx = intrinsics.getHorizontalPrincipalPoint();
        final var cy = intrinsics.getVerticalPrincipalPoint();
        final var head = hasSingleFocalLength() ? new double[]{fx, cx, cy} : new double[]{fx, fy, cx, cy};
        final var tail = parameterCount - head.length;
        final var distortion = camera.getDistortion();
        final double[] d;
        if (tail == 0) {
            d = new double[0];
        } else if (accepts(camera) && distortion != null) {
            d = exactParameters(distortion, tail);
        } else {
            d = fitRadial(camera, tail);
        }
        final var result = new double[parameterCount];
        System.arraycopy(head, 0, result, 0, head.length);
        System.arraycopy(d, 0, result, head.length, tail);
        return result;
    }

    /**
     * Indicates whether this model holds a camera exactly.
     *
     * @param camera representable camera.
     * @return true if it can.
     */
    private boolean accepts(final SfMCamera camera) {
        final var intrinsics = camera.getIntrinsics();
        if (intrinsics == null || intrinsics.getSkewness() != 0.0) {
            return false;
        }
        if (hasSingleFocalLength()
                && intrinsics.getHorizontalFocalLength() != intrinsics.getVerticalFocalLength()) {
            return false;
        }
        final var distortion = camera.getDistortion();
        return switch (this) {
            case SIMPLE_PINHOLE, PINHOLE -> distortion == null;
            case SIMPLE_RADIAL -> distortion instanceof RadialDistortion r && r.getKParams().length <= 1;
            case RADIAL -> distortion instanceof RadialDistortion r && r.getKParams().length <= 2;
            case OPENCV -> distortion instanceof BrownConradyDistortion b && b.getK3() == 0.0
                    || distortion instanceof RadialDistortion r && r.getKParams().length <= 2;
            case FULL_OPENCV ->
                    distortion instanceof RationalDistortion || distortion instanceof BrownConradyDistortion;
            case OPENCV_FISHEYE -> distortion instanceof KannalaBrandtDistortion;
            case SIMPLE_RADIAL_FISHEYE -> distortion instanceof KannalaBrandtDistortion k
                    && zeroFrom(k.getParameters(), 1);
            case RADIAL_FISHEYE -> distortion instanceof KannalaBrandtDistortion k
                    && zeroFrom(k.getParameters(), 2);
            case FOV -> distortion instanceof FieldOfViewDistortion;
            case THIN_PRISM_FISHEYE -> distortion instanceof ThinPrismFisheyeDistortion;
            case RAD_TAN_THIN_PRISM_FISHEYE -> false;
        };
    }

    /**
     * Indicates whether all the values of an array from an index are zero.
     *
     * @param values values.
     * @param from   first index.
     * @return true if they are zero.
     */
    private static boolean zeroFrom(final double[] values, final int from) {
        for (var i = from; i < values.length; i++) {
            if (values[i] != 0.0) {
                return false;
            }
        }
        return true;
    }

    /**
     * Gets the distortion parameters of a distortion that this model holds.
     *
     * @param distortion distortion.
     * @param count      number of distortion parameters of this model.
     * @return parameters in the order of COLMAP.
     */
    private static double[] exactParameters(final Distortion distortion, final int count) {
        if (distortion instanceof RadialDistortion radial) {
            final var k = radial.getKParams();
            final var result = new double[count];
            // COLMAP's RADIAL has k1, k2 and OPENCV has k1, k2, p1, p2 after the intrinsics
            System.arraycopy(k, 0, result, 0, Math.min(k.length, Math.min(count, 2)));
            return result;
        }
        final var p = distortion.getParameters();
        return Arrays.copyOf(p, count);
    }

    /**
     * Fits a radial distortion to the distortion of a camera.
     *
     * @param camera camera, with a known size.
     * @param count  number of distortion parameters of this model: 1, 2 or 4 (OPENCV, with p1 = p2 = 0).
     * @return parameters.
     */
    private static double[] fitRadial(final SfMCamera camera, final int count) {
        if (camera.getWidth() <= 0 || camera.getHeight() <= 0) {
            throw new IllegalArgumentException("the size of the camera is needed to fit its distortion");
        }
        final var intrinsics = camera.getIntrinsics();
        final var distortion = camera.getDistortion();
        final var undistorted = new ArrayList<Point2D>();
        final var distorted = new ArrayList<Point2D>();
        for (var i = 0; i < GRID_SIZE; i++) {
            for (var j = 0; j < GRID_SIZE; j++) {
                final var u = camera.getWidth() * (double) i / (GRID_SIZE - 1);
                final var v = camera.getHeight() * (double) j / (GRID_SIZE - 1);
                final var x = (u - intrinsics.getHorizontalPrincipalPoint()) / intrinsics.getHorizontalFocalLength();
                final var y = (v - intrinsics.getVerticalPrincipalPoint()) / intrinsics.getVerticalFocalLength();
                final var point = new InhomogeneousPoint2D(x, y);
                final var result = new InhomogeneousPoint2D();
                try {
                    distortion.distort(point, result);
                } catch (final Exception ignore) {
                    // points beyond the validity range of the distortion are left out
                    continue;
                }
                undistorted.add(point);
                distorted.add(result);
            }
        }
        try {
            final var estimator = new LMSERadialDistortionEstimator(distorted, undistorted);
            estimator.setLMSESolutionAllowed(true);
            estimator.setNumKParams(Math.min(count, 2));
            final var k = estimator.estimate().getKParams();
            final var result = new double[count];
            System.arraycopy(k, 0, result, 0, Math.min(k.length, count));
            return result;
        } catch (final Exception e) {
            throw new IllegalArgumentException("the distortion of the camera cannot be fitted", e);
        }
    }

    /**
     * Indicates whether the model has a single focal length.
     *
     * @return true for {@code SIMPLE_PINHOLE}, {@code SIMPLE_RADIAL}, {@code RADIAL},
     * {@code SIMPLE_RADIAL_FISHEYE} and {@code RADIAL_FISHEYE}.
     */
    private boolean hasSingleFocalLength() {
        return switch (this) {
            case SIMPLE_PINHOLE, SIMPLE_RADIAL, RADIAL, SIMPLE_RADIAL_FISHEYE, RADIAL_FISHEYE -> true;
            default -> false;
        };
    }
}
