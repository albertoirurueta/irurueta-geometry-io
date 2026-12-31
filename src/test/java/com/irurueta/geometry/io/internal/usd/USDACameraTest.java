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
package com.irurueta.geometry.io.internal.usd;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.irurueta.geometry.io.AnimationChannel.Property;
import com.irurueta.geometry.io.AnimationTarget;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.SceneCamera;
import java.util.List;
import java.util.Set;
import java.util.function.DoubleUnaryOperator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Tests of {@link USDACamera}.
 */
class USDACameraTest {

    /**
     * Name of the camera.
     */
    private static final String NAME = "camera";

    /**
     * Prefix that the errors function adds.
     */
    private static final String PREFIX = "/Camera: ";

    /**
     * Name of the attribute of the projection.
     */
    private static final String PROJECTION = "projection";

    /**
     * Name of the attribute of the focal length.
     */
    private static final String FOCAL_LENGTH = "focalLength";

    /**
     * Name of the attribute of the horizontal aperture.
     */
    private static final String HORIZONTAL = "horizontalAperture";

    /**
     * Name of the attribute of the vertical aperture.
     */
    private static final String VERTICAL = "verticalAperture";

    /**
     * Name of the attribute of the clipping range.
     */
    private static final String CLIPPING_RANGE = "clippingRange";

    /**
     * Token of an orthographic projection.
     */
    private static final String ORTHOGRAPHIC = "orthographic";

    /**
     * Token of a perspective projection.
     */
    private static final String PERSPECTIVE = "perspective";

    /**
     * Fallback focal length.
     */
    private static final double DEFAULT_FOCAL_LENGTH = 50.0;

    /**
     * Fallback horizontal aperture.
     */
    private static final double DEFAULT_HORIZONTAL = 20.955;

    /**
     * Fallback vertical aperture.
     */
    private static final double DEFAULT_VERTICAL = 15.2908;

    /**
     * Fallback near distance.
     */
    private static final double DEFAULT_NEAR = 1.0;

    /**
     * Fallback far distance.
     */
    private static final double DEFAULT_FAR = 1000000.0;

    /**
     * Tolerance of exact values.
     */
    private static final double TOLERANCE = 1e-12;

    /**
     * Largest error of a resampled curve.
     */
    private static final double MAX_ERROR = 1e-6;

    /**
     * Number of intervals in which curves are compared with the exact values.
     */
    private static final int CHECKS = 2000;

    /**
     * Time codes per second.
     */
    private static final double RATE = 24.0;

    /**
     * Time code of the first sample.
     */
    private static final double FIRST_CODE = 0.0;

    /**
     * Time code of the last sample.
     */
    private static final double LAST_CODE = 48.0;

    /**
     * Seconds of the last sample.
     */
    private static final double END = LAST_CODE / RATE;

    /**
     * Focal length given as an integer.
     */
    private static final long LONG_FOCAL_LENGTH = 35L;

    /**
     * Focal length of a camera.
     */
    private static final double FOCAL = 35.0;

    /**
     * Horizontal aperture of a camera.
     */
    private static final double WIDTH = 36.0;

    /**
     * Vertical aperture of a camera.
     */
    private static final double HEIGHT = 24.0;

    /**
     * Half a unit.
     */
    private static final double HALF = 0.5;

    /**
     * One hundred given as an integer.
     */
    private static final long LONG_HUNDRED = 100L;

    /**
     * One hundred.
     */
    private static final double HUNDRED = 100.0;

    /**
     * One and a half.
     */
    private static final double ONE_AND_A_HALF = 1.5;

    /**
     * Forty.
     */
    private static final double FORTY = 40.0;

    /**
     * Thirty.
     */
    private static final double THIRTY = 30.0;

    /**
     * Near distance behind an orthographic camera.
     */
    private static final double NEGATIVE_NEAR = -5.0;

    /**
     * Ten.
     */
    private static final double TEN = 10.0;

    /**
     * Twenty.
     */
    private static final double TWENTY = 20.0;

    /**
     * Three.
     */
    private static final double THREE = 3.0;

    /**
     * Fifty.
     */
    private static final double FIFTY = 50.0;

    /**
     * Sixty.
     */
    private static final double SIXTY = 60.0;

    /**
     * Aperture whose field of view rounds to a straight angle.
     */
    private static final double HUGE_APERTURE = 1e300;

    /**
     * A camera without attributes is perspective with the fallback values.
     *
     * @throws GeometryDataException never.
     */
    @Test
    void camera_whenNoAttributes_usesFallbacks() throws GeometryDataException {
        final var camera = create().camera(NAME);

        assertEquals(NAME, camera.getName());
        assertEquals(SceneCamera.Type.PERSPECTIVE, camera.getType());
        assertEquals(fieldOfView(DEFAULT_FOCAL_LENGTH, DEFAULT_VERTICAL), camera.getVerticalFieldOfView(),
                TOLERANCE);
        assertEquals(DEFAULT_HORIZONTAL / DEFAULT_VERTICAL, camera.getAspectRatio(), TOLERANCE);
        assertEquals(DEFAULT_NEAR, camera.getNear(), TOLERANCE);
        assertEquals(DEFAULT_FAR, camera.getFar(), TOLERANCE);
    }

    /**
     * A perspective camera takes its default values.
     *
     * @throws GeometryDataException never.
     */
    @Test
    void camera_whenPerspectiveWithValues_usesThem() throws GeometryDataException {
        final var usdCamera = create();
        usdCamera.attribute(PROJECTION, PERSPECTIVE);
        usdCamera.attribute(FOCAL_LENGTH, LONG_FOCAL_LENGTH);
        usdCamera.attribute(HORIZONTAL, WIDTH);
        usdCamera.attribute(VERTICAL, HEIGHT);
        usdCamera.attribute(CLIPPING_RANGE, List.of(HALF, LONG_HUNDRED));
        usdCamera.attribute("horizontalApertureOffset", 0.0);
        usdCamera.attribute("fStop", "unused");

        final var camera = usdCamera.camera(null);

        assertNull(camera.getName());
        assertEquals(fieldOfView(FOCAL, HEIGHT), camera.getVerticalFieldOfView(), TOLERANCE);
        assertEquals(ONE_AND_A_HALF, camera.getAspectRatio(), TOLERANCE);
        assertEquals(HALF, camera.getNear(), TOLERANCE);
        assertEquals(HUNDRED, camera.getFar(), TOLERANCE);
    }

    /**
     * An orthographic camera has half sizes of a twentieth of the apertures, ignores the focal length and can have a
     * negative near distance.
     *
     * @throws GeometryDataException never.
     */
    @Test
    void camera_whenOrthographic_givesHalfSizes() throws GeometryDataException {
        final var usdCamera = create();
        usdCamera.attribute(PROJECTION, ORTHOGRAPHIC);
        usdCamera.attribute(FOCAL_LENGTH, -1.0);
        usdCamera.attribute(HORIZONTAL, FORTY);
        usdCamera.attribute(VERTICAL, THIRTY);
        usdCamera.attribute(CLIPPING_RANGE, List.of(NEGATIVE_NEAR, TEN));

        final var camera = usdCamera.camera(NAME);

        assertEquals(SceneCamera.Type.ORTHOGRAPHIC, camera.getType());
        assertEquals(2.0, camera.getHalfWidth(), TOLERANCE);
        assertEquals(ONE_AND_A_HALF, camera.getHalfHeight(), TOLERANCE);
        assertEquals(NEGATIVE_NEAR, camera.getNear(), TOLERANCE);
        assertEquals(TEN, camera.getFar(), TOLERANCE);
    }

    /**
     * Without a default value the rest pose takes the earliest sample, and with one it takes the default.
     *
     * @throws GeometryDataException never.
     */
    @Test
    void camera_whenSampled_usesDefaultElseEarliestSample() throws GeometryDataException {
        final var usdCamera = create();
        usdCamera.timeSamples(tokens(PROJECTION, PERSPECTIVE, PERSPECTIVE));
        usdCamera.timeSamples(numbers(FOCAL_LENGTH, new double[]{20.0}, new double[]{80.0}));
        usdCamera.attribute(VERTICAL, TEN);
        usdCamera.timeSamples(numbers(VERTICAL, new double[]{99.0}, new double[]{99.0}));
        usdCamera.timeSamples(numbers(CLIPPING_RANGE, new double[]{2.0, 3.0}, new double[]{4.0, 5.0}));
        usdCamera.attribute(HORIZONTAL, null);

        final var camera = usdCamera.camera(NAME);

        assertEquals(fieldOfView(TWENTY, TEN), camera.getVerticalFieldOfView(), TOLERANCE);
        assertEquals(DEFAULT_HORIZONTAL / 10.0, camera.getAspectRatio(), TOLERANCE);
        assertEquals(2.0, camera.getNear(), TOLERANCE);
        assertEquals(THREE, camera.getFar(), TOLERANCE);
    }

    /**
     * A camera without samples, or with empty ones, has no curves.
     *
     * @throws GeometryDataException never.
     */
    @Test
    void curves_whenNothingIsAnimated_isEmpty() throws GeometryDataException {
        final var usdCamera = create();
        usdCamera.attribute(FOCAL_LENGTH, FOCAL);
        usdCamera.timeSamples(new USDASamples(FOCAL_LENGTH, USDACameraTest::error));

        assertTrue(usdCamera.curves(timeline()).isEmpty());
    }

    /**
     * A projection and offsets that are sampled but constant give no curves.
     *
     * @throws GeometryDataException never.
     */
    @Test
    void curves_whenOnlyProjectionAndOffsetsAreSampled_isEmpty() throws GeometryDataException {
        final var usdCamera = create();
        usdCamera.attribute(PROJECTION, ORTHOGRAPHIC);
        usdCamera.timeSamples(tokens(PROJECTION, ORTHOGRAPHIC, ORTHOGRAPHIC));
        usdCamera.timeSamples(numbers("verticalApertureOffset", new double[]{0.0}, new double[]{0.0}));

        assertTrue(usdCamera.curves(timeline()).isEmpty());
    }

    /**
     * An animated focal length gives the exact field of view and no aspect ratio.
     *
     * @throws GeometryDataException never.
     */
    @Test
    void curves_whenFocalLengthIsAnimated_resamplesFieldOfView() throws GeometryDataException {
        final var usdCamera = create();
        usdCamera.timeSamples(numbers(FOCAL_LENGTH, new double[]{10.0}, new double[]{100.0}));

        final var curves = usdCamera.curves(timeline());

        assertEquals(Set.of(Property.VERTICAL_FIELD_OF_VIEW), curves.keySet());
        assertCurve(curves.get(Property.VERTICAL_FIELD_OF_VIEW),
                t -> fieldOfView(interpolate(TEN, HUNDRED, t), DEFAULT_VERTICAL));
        curves.get(Property.VERTICAL_FIELD_OF_VIEW)
                .toChannel(AnimationTarget.of(Property.VERTICAL_FIELD_OF_VIEW, 0));
    }

    /**
     * An animated vertical aperture gives the field of view and the aspect ratio.
     *
     * @throws GeometryDataException never.
     */
    @Test
    void curves_whenVerticalApertureIsAnimated_givesFieldOfViewAndAspectRatio() throws GeometryDataException {
        final var usdCamera = create();
        usdCamera.attribute(HORIZONTAL, WIDTH);
        usdCamera.timeSamples(numbers(VERTICAL, new double[]{10.0}, new double[]{40.0}));

        final var curves = usdCamera.curves(timeline());

        assertEquals(Set.of(Property.VERTICAL_FIELD_OF_VIEW, Property.ASPECT_RATIO), curves.keySet());
        assertCurve(curves.get(Property.VERTICAL_FIELD_OF_VIEW),
                t -> fieldOfView(DEFAULT_FOCAL_LENGTH, interpolate(TEN, FORTY, t)));
        assertCurve(curves.get(Property.ASPECT_RATIO), t -> 36.0 / interpolate(TEN, FORTY, t));
    }

    /**
     * An animated horizontal aperture only animates the aspect ratio, which needs no more keyframes.
     *
     * @throws GeometryDataException never.
     */
    @Test
    void curves_whenHorizontalApertureIsAnimated_givesAspectRatio() throws GeometryDataException {
        final var usdCamera = create();
        usdCamera.timeSamples(numbers(HORIZONTAL, new double[]{10.0}, new double[]{40.0}));

        final var curves = usdCamera.curves(timeline());

        assertEquals(Set.of(Property.ASPECT_RATIO), curves.keySet());
        assertEquals(2, curves.get(Property.ASPECT_RATIO).size());
        assertCurve(curves.get(Property.ASPECT_RATIO), t -> interpolate(TEN, FORTY, t) / DEFAULT_VERTICAL);
    }

    /**
     * The field of view and the aspect ratio are computed over the union of the times of what gives them.
     *
     * @throws GeometryDataException never.
     */
    @Test
    void curves_whenSampledAtDifferentTimes_usesUnionOfTimes() throws GeometryDataException {
        final var usdCamera = create();
        usdCamera.timeSamples(numbers(FOCAL_LENGTH, new double[]{10.0}, new double[]{50.0}));
        final var vertical = new USDASamples(VERTICAL, USDACameraTest::error);
        add(vertical, LAST_CODE / 2.0, TEN);
        add(vertical, LAST_CODE, THIRTY);
        usdCamera.timeSamples(vertical);
        usdCamera.timeSamples(numbers(HORIZONTAL, new double[]{20.0}, new double[]{60.0}));

        final var curves = usdCamera.curves(timeline());

        final DoubleUnaryOperator height = t -> t < END / 2.0 ? TEN : TEN + 20.0 * (t - END / 2.0) / (END / 2.0);
        assertCurve(curves.get(Property.VERTICAL_FIELD_OF_VIEW),
                t -> fieldOfView(interpolate(TEN, FIFTY, t), height.applyAsDouble(t)));
        assertCurve(curves.get(Property.ASPECT_RATIO),
                t -> interpolate(TWENTY, SIXTY, t) / height.applyAsDouble(t));
    }

    /**
     * Apertures of an orthographic camera animate its half sizes, and its focal length is not used.
     *
     * @throws GeometryDataException never.
     */
    @Test
    void curves_whenOrthographic_givesHalfSizes() throws GeometryDataException {
        final var usdCamera = create();
        usdCamera.attribute(PROJECTION, ORTHOGRAPHIC);
        usdCamera.timeSamples(numbers(FOCAL_LENGTH, new double[]{-1.0}, new double[]{2.0}));
        usdCamera.timeSamples(numbers(HORIZONTAL, new double[]{20.0}, new double[]{60.0}));
        usdCamera.timeSamples(numbers(VERTICAL, new double[]{40.0}, new double[]{10.0}));

        final var curves = usdCamera.curves(timeline());

        assertEquals(Set.of(Property.HALF_WIDTH, Property.HALF_HEIGHT), curves.keySet());
        assertCurve(curves.get(Property.HALF_WIDTH), t -> interpolate(TWENTY, SIXTY, t) / TWENTY);
        assertCurve(curves.get(Property.HALF_HEIGHT), t -> interpolate(FORTY, TEN, t) / 20.0);
    }

    /**
     * An animated clipping range gives the near and far curves.
     *
     * @throws GeometryDataException never.
     */
    @Test
    void curves_whenClippingRangeIsAnimated_givesNearAndFar() throws GeometryDataException {
        final var usdCamera = create();
        usdCamera.timeSamples(numbers(CLIPPING_RANGE, new double[]{1.0, 10.0}, new double[]{3.0, 50.0}));

        final var curves = usdCamera.curves(timeline());

        assertEquals(Set.of(Property.NEAR, Property.FAR), curves.keySet());
        assertCurve(curves.get(Property.NEAR), t -> interpolate(1.0, THREE, t));
        assertCurve(curves.get(Property.FAR), t -> interpolate(TEN, FIFTY, t));
    }

    /**
     * An orthographic camera can have an animated negative near distance.
     *
     * @throws GeometryDataException never.
     */
    @Test
    void curves_whenOrthographicWithNegativeNear_givesNear() throws GeometryDataException {
        final var usdCamera = create();
        usdCamera.attribute(PROJECTION, ORTHOGRAPHIC);
        usdCamera.timeSamples(numbers(CLIPPING_RANGE, new double[]{-4.0, 10.0}, new double[]{-2.0, 10.0}));

        assertArrayEquals(new double[]{-4.0, -2.0}, usdCamera.curves(timeline()).get(Property.NEAR).values(),
                TOLERANCE);
    }

    /**
     * An unknown projection fails.
     */
    @Test
    void camera_whenProjectionIsUnknown_throwsGeometryDataException() {
        final var usdCamera = create();
        usdCamera.attribute(PROJECTION, "fisheye");

        assertFails(() -> usdCamera.camera(NAME), PROJECTION);
    }

    /**
     * A sample with another projection than the default or the other samples fails.
     *
     * @param value default projection, or nothing.
     */
    @ParameterizedTest
    @CsvSource({"orthographic", "''"})
    void curves_whenProjectionChanges_throwsGeometryDataException(final String value) {
        final var usdCamera = create();
        usdCamera.attribute(PROJECTION, value.isEmpty() ? null : value);
        usdCamera.timeSamples(tokens(PROJECTION, ORTHOGRAPHIC, PERSPECTIVE));

        assertFails(() -> usdCamera.curves(timeline()), "cannot change");
        assertFails(() -> usdCamera.camera(NAME), "cannot change");
    }

    /**
     * A blocked sample of the projection fails.
     */
    @Test
    void curves_whenProjectionSampleIsBlocked_throwsGeometryDataException() {
        final var usdCamera = create();
        usdCamera.timeSamples(tokens(PROJECTION, PERSPECTIVE, null));

        assertFails(() -> usdCamera.curves(timeline()), "blocked");
    }

    /**
     * An aperture offset other than 0 fails, as a default or in any sample.
     *
     * @param name name of the offset.
     */
    @ParameterizedTest
    @ValueSource(strings = {"horizontalApertureOffset", "verticalApertureOffset"})
    void camera_whenApertureOffsetIsNotZero_throwsGeometryDataException(final String name) {
        final var withDefault = create();
        withDefault.attribute(name, HALF);
        final var sampled = create();
        sampled.timeSamples(numbers(name, new double[]{0.0}, new double[]{1.0}));

        assertFails(() -> withDefault.camera(NAME), name);
        assertFails(() -> withDefault.curves(timeline()), name);
        assertFails(() -> sampled.camera(NAME), name);
        assertFails(() -> sampled.curves(timeline()), name);
    }

    /**
     * Default values that do not make a camera fail.
     *
     * @param name  name of the attribute.
     * @param value wrong value.
     */
    @ParameterizedTest
    @CsvSource({"focalLength,0", "focalLength,-50", "horizontalAperture,0", "verticalAperture,-1",
            "verticalAperture,Infinity"})
    void camera_whenValueIsNotPositive_throwsGeometryDataException(final String name, final double value) {
        final var usdCamera = create();
        usdCamera.attribute(name, value);

        assertFails(() -> usdCamera.camera(NAME), name);
    }

    /**
     * A clipping range that does not make a camera fails.
     *
     * @param near near distance.
     * @param far  far distance.
     */
    @ParameterizedTest
    @CsvSource({"0,10", "5,5", "5,1"})
    void camera_whenClippingRangeIsWrong_throwsGeometryDataException(final double near, final double far) {
        final var usdCamera = create();
        usdCamera.attribute(CLIPPING_RANGE, List.of(near, far));

        assertFails(() -> usdCamera.camera(NAME), "camera");
    }

    /**
     * Values that are not numbers or have another size fail.
     */
    @Test
    void camera_whenValueHasWrongType_throwsGeometryDataException() {
        final var token = create();
        token.attribute(FOCAL_LENGTH, "long");
        final var scalarRange = create();
        scalarRange.attribute(CLIPPING_RANGE, 1.0);
        final var shortRange = create();
        shortRange.attribute(CLIPPING_RANGE, List.of(1.0));
        final var tupleSample = create();
        tupleSample.timeSamples(numbers(FOCAL_LENGTH, new double[]{1.0, 2.0}, new double[]{1.0, 2.0}));

        assertFails(() -> token.camera(NAME), FOCAL_LENGTH);
        assertFails(() -> scalarRange.camera(NAME), CLIPPING_RANGE);
        assertFails(() -> shortRange.camera(NAME), CLIPPING_RANGE);
        assertFails(() -> tupleSample.camera(NAME), FOCAL_LENGTH);
        assertFails(() -> tupleSample.curves(timeline()), FOCAL_LENGTH);
    }

    /**
     * A sample that is not positive fails, even if the earliest one is valid.
     *
     * @param name name of the attribute.
     */
    @ParameterizedTest
    @ValueSource(strings = {FOCAL_LENGTH, HORIZONTAL, VERTICAL})
    void curves_whenSampleIsNotPositive_throwsGeometryDataException(final String name) {
        final var usdCamera = create();
        usdCamera.timeSamples(numbers(name, new double[]{10.0}, new double[]{0.0}));

        assertFails(() -> usdCamera.curves(timeline()), name);
    }

    /**
     * A value that is not animated but is joined with an animated one has to be positive.
     */
    @Test
    void curves_whenConstantValueIsNotPositive_throwsGeometryDataException() {
        final var usdCamera = create();
        usdCamera.attribute(VERTICAL, 0.0);
        usdCamera.timeSamples(numbers(FOCAL_LENGTH, new double[]{10.0}, new double[]{20.0}));

        assertFails(() -> usdCamera.curves(timeline()), VERTICAL);
    }

    /**
     * Values whose field of view rounds to a straight angle fail.
     */
    @Test
    void curves_whenFieldOfViewIsNotValid_throwsGeometryDataException() {
        final var usdCamera = create();
        usdCamera.attribute(VERTICAL, HUGE_APERTURE);
        usdCamera.timeSamples(numbers(FOCAL_LENGTH, new double[]{1.0}, new double[]{2.0}));

        assertFails(() -> usdCamera.curves(timeline()), "field of view");
    }

    /**
     * A clipping range sample that does not make a perspective camera fails.
     *
     * @param near near distance of the last sample.
     * @param far  far distance of the last sample.
     */
    @ParameterizedTest
    @CsvSource({"0,10", "5,5"})
    void curves_whenClippingSampleIsWrong_throwsGeometryDataException(final double near, final double far) {
        final var usdCamera = create();
        usdCamera.timeSamples(numbers(CLIPPING_RANGE, new double[]{1.0, 10.0}, new double[]{near, far}));

        assertFails(() -> usdCamera.curves(timeline()), CLIPPING_RANGE);
    }

    /**
     * A clipping range of another number of values fails.
     */
    @Test
    void curves_whenClippingSampleHasWrongSize_throwsGeometryDataException() {
        final var usdCamera = create();
        usdCamera.timeSamples(numbers(CLIPPING_RANGE, new double[]{1.0}, new double[]{2.0}));

        assertFails(() -> usdCamera.curves(timeline()), CLIPPING_RANGE);
    }

    /**
     * A blocked sample of a value that is read fails.
     *
     * @param name name of the attribute.
     */
    @ParameterizedTest
    @ValueSource(strings = {FOCAL_LENGTH, HORIZONTAL, VERTICAL, CLIPPING_RANGE, "horizontalApertureOffset"})
    void curves_whenSampleIsBlocked_throwsGeometryDataException(final String name) {
        final var usdCamera = create();
        usdCamera.timeSamples(tokens(name, null, null));

        assertFails(() -> usdCamera.curves(timeline()), name);
    }

    /**
     * Creates a camera.
     *
     * @return the camera.
     */
    private static USDACamera create() {
        return new USDACamera(USDACameraTest::error);
    }

    /**
     * Creates the exception of an error.
     *
     * @param message message.
     * @return the exception.
     */
    private static GeometryDataException error(final String message) {
        return new GeometryDataException(PREFIX + message);
    }

    /**
     * Creates the times of a layer with two samples.
     *
     * @return the times.
     * @throws GeometryDataException never.
     */
    private static USDATimeline timeline() throws GeometryDataException {
        return USDATimeline.of(RATE, null, null, null, FIRST_CODE, LAST_CODE, USDACameraTest::error);
    }

    /**
     * Creates numeric samples at the first and last time codes.
     *
     * @param name  name of the attribute.
     * @param first values of the first sample.
     * @param last  values of the last sample.
     * @return the samples.
     */
    private static USDASamples numbers(final String name, final double[] first, final double[] last) {
        final var result = new USDASamples(name, USDACameraTest::error);
        add(result, FIRST_CODE, first);
        add(result, LAST_CODE, last);
        return result;
    }

    /**
     * Creates token samples at the first and last time codes.
     *
     * @param name  name of the attribute.
     * @param first token of the first sample, or null if blocked.
     * @param last  token of the last sample, or null if blocked.
     * @return the samples.
     */
    private static USDASamples tokens(final String name, final String first, final String last) {
        final var result = new USDASamples(name, USDACameraTest::error);
        try {
            result.begin(FIRST_CODE);
            result.addToken(first);
            result.end();
            result.begin(LAST_CODE);
            result.addToken(last);
            result.end();
        } catch (final GeometryDataException e) {
            throw new IllegalStateException(e);
        }
        return result;
    }

    /**
     * Adds a numeric sample.
     *
     * @param samples samples.
     * @param code    time code.
     * @param values  values.
     */
    private static void add(final USDASamples samples, final double code, final double... values) {
        try {
            samples.begin(code);
            for (final var value : values) {
                samples.add(value);
            }
            samples.end();
        } catch (final GeometryDataException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Interpolates linearly between the first and last samples.
     *
     * @param first first value.
     * @param last  last value.
     * @param time  seconds.
     * @return the value.
     */
    private static double interpolate(final double first, final double last, final double time) {
        return first + (last - first) * time / END;
    }

    /**
     * Gets the exact vertical field of view.
     *
     * @param focalLength focal length.
     * @param aperture    vertical aperture.
     * @return angle in radians.
     */
    private static double fieldOfView(final double focalLength, final double aperture) {
        return 2.0 * Math.atan(aperture / (2.0 * focalLength));
    }

    /**
     * Compares a curve with its exact values between the first and last samples.
     *
     * @param curve curve.
     * @param exact exact value at a time in seconds.
     */
    private static void assertCurve(final USDACurve curve, final DoubleUnaryOperator exact) {
        assertEquals(1, curve.componentCount());
        for (var i = 0; i <= CHECKS; i++) {
            final var time = END * i / CHECKS;
            assertEquals(exact.applyAsDouble(time), curve.valuesAt(time)[0], MAX_ERROR);
        }
    }

    /**
     * Checks that something fails with a message that has the path of the prim and a text.
     *
     * @param executable what fails.
     * @param text       text of the message.
     */
    private static void assertFails(final Executable executable, final String text) {
        final var message = assertThrows(GeometryDataException.class, executable).getMessage();
        assertTrue(message.startsWith(PREFIX), message);
        assertTrue(message.contains(text), message);
    }
}
