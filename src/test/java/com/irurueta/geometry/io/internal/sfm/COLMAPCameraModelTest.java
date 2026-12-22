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
import com.irurueta.geometry.distortion.BrownConradyDistortion;
import com.irurueta.geometry.distortion.FieldOfViewDistortion;
import com.irurueta.geometry.distortion.InverseDistortion;
import com.irurueta.geometry.distortion.KannalaBrandtDistortion;
import com.irurueta.geometry.distortion.RadialDistortion;
import com.irurueta.geometry.distortion.RationalDistortion;
import com.irurueta.geometry.distortion.ThinPrismFisheyeDistortion;
import com.irurueta.geometry.io.SfMCamera;
import com.irurueta.statistics.UniformRandomizer;
import java.util.Random;
import org.junit.jupiter.api.Test;


import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link COLMAPCameraModel}.
 */
class COLMAPCameraModelTest {

    /**
     * Seed of the randomizers.
     */
    private static final long SEED = 2026L;

    /**
     * Number of random points per model.
     */
    private static final int POINTS = 50;

    /**
     * Maximum absolute normalised coordinate of the random points.
     */
    private static final double RANGE = 0.5;

    /**
     * Tolerance of the equations.
     */
    private static final double TOLERANCE = 1e-9;

    /**
     * Width of the test images.
     */
    private static final int WIDTH = 1000;

    /**
     * Height of the test images.
     */
    private static final int HEIGHT = 750;

    /**
     * Number of models of COLMAP.
     */
    private static final int MODEL_COUNT = 12;

    /**
     * Maximum error in pixels of a fitted distortion.
     */
    private static final double FIT_TOLERANCE_PIXELS = 0.1;

    /**
     * Parameters of each model, in the order of the enum.
     */
    private static final double[][] PARAMS = {
            {500.0, 320.0, 240.0},
            {500.0, 510.0, 320.0, 240.0},
            {500.0, 320.0, 240.0, -0.1},
            {500.0, 320.0, 240.0, -0.1, 0.02},
            {500.0, 510.0, 320.0, 240.0, -0.1, 0.02, 0.001, -0.002},
            {500.0, 510.0, 320.0, 240.0, 0.01, -0.002, 0.0005, -0.0001},
            {500.0, 510.0, 320.0, 240.0, -0.1, 0.02, 0.001, -0.002, 0.003, 0.05, -0.01, 0.002},
            {500.0, 510.0, 320.0, 240.0, 0.9},
            {500.0, 320.0, 240.0, 0.05},
            {500.0, 320.0, 240.0, 0.05, -0.01},
            {500.0, 510.0, 320.0, 240.0, 0.01, -0.002, 0.001, -0.002, 0.0005, -0.0001, 0.003, -0.004},
            {500.0, 510.0, 320.0, 240.0, 0.01, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0}
    };

    /**
     * Whether each model has a single focal length, in the order of the enum.
     */
    private static final boolean[] SINGLE_FOCAL = {true, false, true, true, false, false, false, false, true, true,
            false, false};

    /**
     * Identifier of the camera of an unknown model.
     */
    private static final long UNKNOWN_CAMERA_ID = 4L;

    /**
     * Identifier of an unknown model.
     */
    private static final int UNKNOWN_MODEL_ID = 99;

    /**
     * Verifies the number of models and their ids and parameter counts.
     */
    @Test
    void values_whenCalled_haveIdsAndParameterCounts() {
        assertEquals(MODEL_COUNT, COLMAPCameraModel.values().length);
        for (var i = 0; i < MODEL_COUNT; i++) {
            final var model = COLMAPCameraModel.values()[i];
            assertEquals(i, model.getId());
            assertEquals(PARAMS[i].length, model.getParameterCount());
        }
    }

    /**
     * Verifies the search by id and by name.
     */
    @Test
    void fromIdAndFromName_whenKnownOrUnknown_returnModelOrNull() {
        for (final var model : COLMAPCameraModel.values()) {
            assertSame(model, COLMAPCameraModel.fromId(model.getId()));
            assertSame(model, COLMAPCameraModel.fromName(model.name()));
        }
        assertNull(COLMAPCameraModel.fromId(MODEL_COUNT));
        assertNull(COLMAPCameraModel.fromId(-1));
        assertNull(COLMAPCameraModel.fromName("NOPE"));
        assertNull(COLMAPCameraModel.fromName(null));
    }

    /**
     * Verifies, for every model, that the mapped distortion distorts as the equations of COLMAP do.
     */
    @Test
    void toCamera_whenEveryModel_distortsAsColmap() throws Exception {
        final var randomizer = new UniformRandomizer(new Random(SEED));
        for (var i = 0; i < MODEL_COUNT - 1; i++) {
            final var model = COLMAPCameraModel.values()[i];
            final var params = PARAMS[i];
            final var camera = model.toCamera(i, WIDTH, HEIGHT, params);
            final var distortion = camera.getDistortion();
            for (var j = 0; j < POINTS; j++) {
                final var x = randomizer.nextDouble(-RANGE, RANGE);
                final var y = randomizer.nextDouble(-RANGE, RANGE);
                final var expected = colmap(model, params, x, y);

                if (distortion == null) {
                    assertArrayEquals(new double[]{x, y}, expected, TOLERANCE);
                } else {
                    final var result = new InhomogeneousPoint2D();
                    distortion.distort(new InhomogeneousPoint2D(x, y), result);
                    assertEquals(expected[0], result.getInhomX(), TOLERANCE, model.name());
                    assertEquals(expected[1], result.getInhomY(), TOLERANCE, model.name());
                }
            }
        }
    }

    /**
     * Verifies the intrinsics, size and raw parameters of the cameras.
     */
    @Test
    void toCamera_whenEveryModel_mapsIntrinsicsAndKeepsRawParameters() {
        for (var i = 0; i < MODEL_COUNT - 1; i++) {
            final var model = COLMAPCameraModel.values()[i];
            final var params = PARAMS[i];

            final var camera = model.toCamera(i, WIDTH, HEIGHT, params);

            assertEquals(i, camera.getId());
            assertEquals(model.name(), camera.getModelName());
            assertEquals(WIDTH, camera.getWidth());
            assertEquals(HEIGHT, camera.getHeight());
            assertTrue(camera.isRepresentable());
            assertSame(params, camera.getRawParameters());
            final var intrinsics = camera.getIntrinsics();
            final var single = SINGLE_FOCAL[i];
            assertEquals(params[0], intrinsics.getHorizontalFocalLength(), 0.0);
            assertEquals(single ? params[0] : params[1], intrinsics.getVerticalFocalLength(), 0.0);
            assertEquals(single ? params[1] : params[2], intrinsics.getHorizontalPrincipalPoint(), 0.0);
            assertEquals(single ? params[2] : params[3], intrinsics.getVerticalPrincipalPoint(), 0.0);
        }
    }

    /**
     * Verifies the classes of the distortions.
     */
    @Test
    void toCamera_whenEveryModel_usesExpectedDistortionClass() {
        final var expected = new Class<?>[]{null, null, RadialDistortion.class, RadialDistortion.class,
                BrownConradyDistortion.class, KannalaBrandtDistortion.class, RationalDistortion.class,
                FieldOfViewDistortion.class, KannalaBrandtDistortion.class, KannalaBrandtDistortion.class,
                ThinPrismFisheyeDistortion.class};
        for (var i = 0; i < expected.length; i++) {
            final var camera = COLMAPCameraModel.values()[i].toCamera(i, WIDTH, HEIGHT, PARAMS[i]);

            if (expected[i] == null) {
                assertNull(camera.getDistortion());
            } else {
                assertInstanceOf(expected[i], camera.getDistortion());
            }
        }
    }

    /**
     * Verifies that a model without equivalent keeps its raw parameters.
     */
    @Test
    void toCamera_whenRadTanThinPrismFisheye_keepsRawParametersNotRepresentable() {
        final var params = PARAMS[MODEL_COUNT - 1];

        final var camera = COLMAPCameraModel.RAD_TAN_THIN_PRISM_FISHEYE.toCamera(1L, WIDTH, HEIGHT, params);

        assertFalse(camera.isRepresentable());
        assertNull(camera.getIntrinsics());
        assertNull(camera.getDistortion());
        assertSame(params, camera.getRawParameters());
        assertEquals("RAD_TAN_THIN_PRISM_FISHEYE", camera.getModelName());
    }

    /**
     * Verifies that an unknown model keeps its raw parameters.
     */
    @Test
    void unknownCamera_whenCalled_keepsRawParameters() {
        final var params = new double[]{1.0, 2.0};

        final var camera = COLMAPCameraModel.unknownCamera(UNKNOWN_CAMERA_ID, UNKNOWN_MODEL_ID, WIDTH, HEIGHT, params);

        assertFalse(camera.isRepresentable());
        assertEquals("UNKNOWN_99", camera.getModelName());
        assertSame(params, camera.getRawParameters());
        assertEquals(UNKNOWN_CAMERA_ID, camera.getId());
    }

    /**
     * Verifies that a wrong number of parameters is rejected.
     */
    @Test
    void toCamera_whenWrongParameterCount_throwsIllegalArgumentException() {
        final var params = new double[2];

        assertThrows(IllegalArgumentException.class,
                () -> COLMAPCameraModel.PINHOLE.toCamera(1L, WIDTH, HEIGHT, params));
    }

    /**
     * Verifies that converting back gives the same model and parameters, for every model.
     */
    @Test
    void toParameters_whenCameraOfEveryModel_returnsSameParameters() {
        for (var i = 0; i < MODEL_COUNT; i++) {
            final var model = COLMAPCameraModel.values()[i];
            final var camera = model.toCamera(i, WIDTH, HEIGHT, PARAMS[i]);

            assertSame(model, COLMAPCameraModel.closestTo(camera));
            assertFalse(COLMAPCameraModel.isApproximated(camera));
            assertArrayEquals(PARAMS[i], model.toParameters(camera), 0.0, model.name());
        }
    }

    /**
     * Verifies the model chosen for cameras that do not come from COLMAP.
     */
    @Test
    void closestTo_whenOtherSources_choosesFromDistortion() {
        final var same = new PinholeCameraIntrinsicParameters(500.0, 500.0, 320.0, 240.0, 0.0);
        final var different = new PinholeCameraIntrinsicParameters(500.0, 510.0, 320.0, 240.0, 0.0);

        assertSame(COLMAPCameraModel.PINHOLE, closestTo(same, null));
        assertSame(COLMAPCameraModel.SIMPLE_RADIAL, closestTo(same, new RadialDistortion(new double[]{0.1})));
        assertSame(COLMAPCameraModel.RADIAL, closestTo(same, new RadialDistortion(0.1, 0.2)));
        assertSame(COLMAPCameraModel.OPENCV, closestTo(different, new RadialDistortion(0.1, 0.2)));
        assertSame(COLMAPCameraModel.OPENCV, closestTo(same, new BrownConradyDistortion(0.1, 0.2, 0.0, 0.0, 0.0)));
        assertSame(COLMAPCameraModel.FULL_OPENCV,
                closestTo(same, new BrownConradyDistortion(0.1, 0.2, 0.0, 0.0, 0.3)));
        assertSame(COLMAPCameraModel.FULL_OPENCV, closestTo(same, new RationalDistortion()));
        assertSame(COLMAPCameraModel.OPENCV_FISHEYE, closestTo(same, new KannalaBrandtDistortion()));
        assertSame(COLMAPCameraModel.FOV, closestTo(same, new FieldOfViewDistortion(0.5)));
        assertSame(COLMAPCameraModel.THIN_PRISM_FISHEYE, closestTo(same, new ThinPrismFisheyeDistortion()));
        assertSame(COLMAPCameraModel.RADIAL,
                closestTo(same, new InverseDistortion(new BrownConradyDistortion(-0.05, 0.0, 0.0, 0.0, 0.0))));
        assertSame(COLMAPCameraModel.OPENCV,
                closestTo(different, new InverseDistortion(new BrownConradyDistortion(-0.05, 0.0, 0.0, 0.0, 0.0))));
    }

    /**
     * Verifies the parameters written for a Brown radial distortion given to an OPENCV model.
     */
    @Test
    void toParameters_whenRadialDistortionAndOpencv_padsTangentialTerms() {
        final var intrinsics = new PinholeCameraIntrinsicParameters(500.0, 510.0, 320.0, 240.0, 0.0);
        final var camera = new SfMCamera(1L, "X", WIDTH, HEIGHT, intrinsics, new RadialDistortion(0.1, 0.2),
                new double[0]);

        assertSame(COLMAPCameraModel.OPENCV, COLMAPCameraModel.closestTo(camera));
        assertArrayEquals(new double[]{500.0, 510.0, 320.0, 240.0, 0.1, 0.2, 0.0, 0.0},
                COLMAPCameraModel.OPENCV.toParameters(camera), 0.0);
    }

    /**
     * Verifies that a Brown-Conrady distortion fills the rational parameters with zeros.
     */
    @Test
    void toParameters_whenBrownConradyAndFullOpencv_padsRationalTerms() {
        final var intrinsics = new PinholeCameraIntrinsicParameters(500.0, 510.0, 320.0, 240.0, 0.0);
        final var camera = new SfMCamera(1L, "X", WIDTH, HEIGHT, intrinsics,
                new BrownConradyDistortion(0.1, 0.2, 0.01, 0.02, 0.3), new double[0]);

        assertArrayEquals(new double[]{500.0, 510.0, 320.0, 240.0, 0.1, 0.2, 0.01, 0.02, 0.3, 0.0, 0.0, 0.0},
                COLMAPCameraModel.FULL_OPENCV.toParameters(camera), 0.0);
    }

    /**
     * Verifies that an inverse distortion of NVM is fitted by a radial one within 0.1 pixels at the corner.
     */
    @Test
    void toParameters_whenNvmInverseDistortion_fitsRadialWithinTolerance() throws Exception {
        final var focal = 800.0;
        final var cx = WIDTH / 2.0;
        final var cy = HEIGHT / 2.0;
        final var intrinsics = new PinholeCameraIntrinsicParameters(focal, focal, cx, cy, 0.0);
        final var inverse = new InverseDistortion(new BrownConradyDistortion(-0.05, 0.0, 0.0, 0.0, 0.0));
        final var camera = new SfMCamera(1L, "NVM", WIDTH, HEIGHT, intrinsics, inverse, new double[]{focal, -0.05});

        assertTrue(COLMAPCameraModel.isApproximated(camera));
        final var model = COLMAPCameraModel.closestTo(camera);
        final var params = model.toParameters(camera);
        final var fitted = model.toCamera(1L, WIDTH, HEIGHT, params);

        assertEquals(COLMAPCameraModel.RADIAL, model);
        assertEquals(focal, params[0], 0.0);
        assertEquals(cx, params[1], 0.0);
        assertEquals(cy, params[2], 0.0);
        final var corner = new InhomogeneousPoint2D((0.0 - cx) / focal, (0.0 - cy) / focal);
        final var expected = new InhomogeneousPoint2D();
        final var actual = new InhomogeneousPoint2D();
        inverse.distort(corner, expected);
        fitted.getDistortion().distort(corner, actual);
        assertEquals(0.0, focal * Math.hypot(expected.getInhomX() - actual.getInhomX(),
                expected.getInhomY() - actual.getInhomY()), FIT_TOLERANCE_PIXELS);
    }

    /**
     * Verifies that a fit needs the size of the image.
     */
    @Test
    void toParameters_whenFitAndUnknownSize_throwsIllegalArgumentException() {
        final var intrinsics = new PinholeCameraIntrinsicParameters(800.0, 800.0, 500.0, 375.0, 0.0);
        final var inverse = new InverseDistortion(new BrownConradyDistortion(-0.05, 0.0, 0.0, 0.0, 0.0));
        final var camera = new SfMCamera(1L, "NVM", 0, 0, intrinsics, inverse, new double[0]);

        assertThrows(IllegalArgumentException.class, () -> COLMAPCameraModel.RADIAL.toParameters(camera));
    }

    /**
     * Verifies the errors of the conversion of cameras that are not representable.
     */
    @Test
    void closestTo_whenNotRepresentable_returnsOwnModelOrThrows() {
        final var rawCamera = COLMAPCameraModel.RAD_TAN_THIN_PRISM_FISHEYE.toCamera(1L, WIDTH, HEIGHT,
                PARAMS[MODEL_COUNT - 1]);
        final var foreign = new SfMCamera(2L, "equidistant", WIDTH, HEIGHT, null, null, new double[]{1.0});

        assertSame(COLMAPCameraModel.RAD_TAN_THIN_PRISM_FISHEYE, COLMAPCameraModel.closestTo(rawCamera));
        assertFalse(COLMAPCameraModel.isApproximated(rawCamera));
        assertArrayEquals(PARAMS[MODEL_COUNT - 1],
                COLMAPCameraModel.RAD_TAN_THIN_PRISM_FISHEYE.toParameters(rawCamera), 0.0);
        assertThrows(IllegalArgumentException.class, () -> COLMAPCameraModel.closestTo(foreign));
        assertThrows(IllegalArgumentException.class, () -> COLMAPCameraModel.closestTo(null));
        assertThrows(IllegalArgumentException.class, () -> COLMAPCameraModel.PINHOLE.toParameters(rawCamera));
    }

    /**
     * Verifies that a skewed camera without distortion maps to PINHOLE.
     */
    @Test
    void closestTo_whenSkewAndNoDistortion_returnsPinhole() {
        final var intrinsics = new PinholeCameraIntrinsicParameters(500.0, 500.0, 320.0, 240.0, 0.5);
        final var camera = new SfMCamera(1L, "PINHOLE", WIDTH, HEIGHT, intrinsics, null, new double[0]);

        assertSame(COLMAPCameraModel.PINHOLE, COLMAPCameraModel.closestTo(camera));
    }

    /**
     * Creates a camera and gets its closest model.
     *
     * @param intrinsics intrinsic parameters.
     * @param distortion distortion.
     * @return model.
     */
    private static COLMAPCameraModel closestTo(final PinholeCameraIntrinsicParameters intrinsics,
                                               final com.irurueta.geometry.distortion.Distortion distortion) {
        return COLMAPCameraModel.closestTo(new SfMCamera(1L, "OTHER", WIDTH, HEIGHT, intrinsics, distortion,
                new double[0]));
    }

    /**
     * Distorts a normalised point with the equations of COLMAP ({@code sensor/models.h}), written independently
     * of {@code irurueta-geometry}.
     *
     * @param model  model.
     * @param params parameters of the camera, in the order of COLMAP.
     * @param x      normalised x of the undistorted point.
     * @param y      normalised y of the undistorted point.
     * @return distorted normalised point.
     */
    private static double[] colmap(final COLMAPCameraModel model, final double[] params, final double x,
                                   final double y) {
        return switch (model) {
            case SIMPLE_PINHOLE, PINHOLE -> new double[]{x, y};
            case SIMPLE_RADIAL -> radial(x, y, params[3], 0.0);
            case RADIAL -> radial(x, y, params[3], params[4]);
            case OPENCV -> opencv(x, y, params[4], params[5], params[6], params[7], 0.0, 0.0, 0.0, 0.0);
            case FULL_OPENCV -> opencv(x, y, params[4], params[5], params[6], params[7], params[8], params[9],
                    params[10], params[11]);
            case OPENCV_FISHEYE -> fisheye(x, y, new double[]{params[4], params[5], params[6], params[7]});
            case SIMPLE_RADIAL_FISHEYE -> fisheye(x, y, new double[]{params[3], 0.0, 0.0, 0.0});
            case RADIAL_FISHEYE -> fisheye(x, y, new double[]{params[3], params[4], 0.0, 0.0});
            case FOV -> fov(x, y, params[4]);
            case THIN_PRISM_FISHEYE -> thinPrism(x, y, params);
            case RAD_TAN_THIN_PRISM_FISHEYE -> throw new IllegalArgumentException();
        };
    }

    /**
     * Radial model of COLMAP.
     *
     * @param x  x.
     * @param y  y.
     * @param k1 k1.
     * @param k2 k2.
     * @return distorted point.
     */
    private static double[] radial(final double x, final double y, final double k1, final double k2) {
        final var r2 = x * x + y * y;
        final var radial = k1 * r2 + k2 * r2 * r2;
        return new double[]{x + x * radial, y + y * radial};
    }

    /**
     * OpenCV and full OpenCV models of COLMAP.
     *
     * @param x  x.
     * @param y  y.
     * @param k1 k1.
     * @param k2 k2.
     * @param p1 p1.
     * @param p2 p2.
     * @param k3 k3.
     * @param k4 k4.
     * @param k5 k5.
     * @param k6 k6.
     * @return distorted point.
     */
    private static double[] opencv(final double x, final double y, final double k1, final double k2,
                                   final double p1, final double p2, final double k3, final double k4,
                                   final double k5, final double k6) {
        final var x2 = x * x;
        final var y2 = y * y;
        final var xy = x * y;
        final var r2 = x2 + y2;
        final var r4 = r2 * r2;
        final var r6 = r4 * r2;
        final var radial = (1.0 + k1 * r2 + k2 * r4 + k3 * r6) / (1.0 + k4 * r2 + k5 * r4 + k6 * r6) - 1.0;
        return new double[]{x + x * radial + 2.0 * p1 * xy + p2 * (r2 + 2.0 * x2),
                y + y * radial + p1 * (r2 + 2.0 * y2) + 2.0 * p2 * xy};
    }

    /**
     * Fisheye models of COLMAP.
     *
     * @param x x.
     * @param y y.
     * @param k k1 to k4.
     * @return distorted point.
     */
    private static double[] fisheye(final double x, final double y, final double[] k) {
        final var r = Math.hypot(x, y);
        final var theta = Math.atan(r);
        final var t2 = theta * theta;
        final var thetaD = theta * (1.0 + k[0] * t2 + k[1] * t2 * t2 + k[2] * t2 * t2 * t2
                + k[3] * t2 * t2 * t2 * t2);
        return new double[]{x * thetaD / r, y * thetaD / r};
    }

    /**
     * Field of view model of COLMAP.
     *
     * @param x     x.
     * @param y     y.
     * @param omega omega.
     * @return distorted point.
     */
    private static double[] fov(final double x, final double y, final double omega) {
        final var r = Math.hypot(x, y);
        final var factor = Math.atan(2.0 * r * Math.tan(omega / 2.0)) / (omega * r);
        return new double[]{x * factor, y * factor};
    }

    /**
     * Thin prism fisheye model of COLMAP.
     *
     * @param x      x.
     * @param y      y.
     * @param params parameters of the camera.
     * @return distorted point.
     */
    private static double[] thinPrism(final double x, final double y, final double[] params) {
        final var k1 = params[4];
        final var k2 = params[5];
        final var p1 = params[6];
        final var p2 = params[7];
        final var k3 = params[8];
        final var k4 = params[9];
        final var sx1 = params[10];
        final var sy1 = params[11];
        final var r = Math.hypot(x, y);
        final var theta = Math.atan(r);
        final var u = theta / r * x;
        final var v = theta / r * y;
        final var th2 = u * u + v * v;
        final var th4 = th2 * th2;
        final var radial = k1 * th2 + k2 * th4 + k3 * th2 * th4 + k4 * th4 * th4;
        return new double[]{u + u * radial + 2.0 * p1 * u * v + p2 * (th2 + 2.0 * u * u) + sx1 * th2,
                v + v * radial + p1 * (th2 + 2.0 * v * v) + 2.0 * p2 * u * v + sy1 * th2};
    }
}
