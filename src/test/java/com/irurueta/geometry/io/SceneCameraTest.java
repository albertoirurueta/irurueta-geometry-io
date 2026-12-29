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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Tests of {@link SceneCamera}.
 */
class SceneCameraTest {

    /**
     * Name of the cameras.
     */
    private static final String NAME = "camera";

    /**
     * Vertical field of view in radians.
     */
    private static final double FIELD_OF_VIEW = Math.PI / 3.0;

    /**
     * Width divided by height.
     */
    private static final double ASPECT_RATIO = 16.0 / 9.0;

    /**
     * Half width of the orthographic view volume.
     */
    private static final double HALF_WIDTH = 4.0;

    /**
     * Half height of the orthographic view volume.
     */
    private static final double HALF_HEIGHT = 3.0;

    /**
     * Distance to the near clipping plane.
     */
    private static final double NEAR = 0.1;

    /**
     * Distance to the far clipping plane.
     */
    private static final double FAR = 100.0;

    /**
     * Field of view greater than pi.
     */
    private static final double FIELD_OF_VIEW_ABOVE_PI = 4.0;

    /**
     * Distance that is in front of the camera but closer than the near clipping plane.
     */
    private static final double BEFORE_NEAR = 0.05;

    /**
     * Distance to a near clipping plane behind the camera.
     */
    private static final double BEHIND_NEAR = -10.0;

    /**
     * Horizontal field of view in radians.
     */
    private static final double HORIZONTAL_FIELD_OF_VIEW = Math.PI / 2.0;

    /**
     * Vertical field of view of the horizontal one with the aspect ratio: 2 * atan(9 / 16).
     */
    private static final double DERIVED_FIELD_OF_VIEW = 1.0247789206214755;

    /**
     * Aspect ratio so small that the vertical field of view rounds to pi.
     */
    private static final double TOO_NARROW_ASPECT_RATIO = 1e-300;

    /**
     * Aspect ratio so large that the vertical field of view of a tiny horizontal one underflows to zero.
     */
    private static final double TOO_WIDE_ASPECT_RATIO = Double.MAX_VALUE;

    /**
     * Horizontal field of view close to zero.
     */
    private static final double TINY_FIELD_OF_VIEW = 1e-300;

    /**
     * Absolute error of computed angles.
     */
    private static final double ERROR = 1e-12;

    /**
     * A perspective camera with an aspect ratio keeps its values and has no half sizes.
     */
    @Test
    void perspective_whenAspectRatioIsGiven_returnsCameraWithValues() {
        final var camera = SceneCamera.perspective(NAME, FIELD_OF_VIEW, ASPECT_RATIO, NEAR, FAR);

        assertEquals(NAME, camera.getName());
        assertEquals(SceneCamera.Type.PERSPECTIVE, camera.getType());
        assertEquals(FIELD_OF_VIEW, camera.getVerticalFieldOfView());
        assertTrue(camera.isAspectRatioAvailable());
        assertEquals(ASPECT_RATIO, camera.getAspectRatio());
        assertTrue(Double.isNaN(camera.getHalfWidth()));
        assertTrue(Double.isNaN(camera.getHalfHeight()));
        assertEquals(NEAR, camera.getNear());
        assertEquals(FAR, camera.getFar());
    }

    /**
     * A perspective camera without an aspect ratio reports that it is not available.
     */
    @Test
    void perspective_whenNoAspectRatioIsGiven_returnsCameraWithoutIt() {
        final var camera = SceneCamera.perspective(NAME, FIELD_OF_VIEW, NEAR, FAR);

        assertEquals(SceneCamera.Type.PERSPECTIVE, camera.getType());
        assertEquals(FIELD_OF_VIEW, camera.getVerticalFieldOfView());
        assertFalse(camera.isAspectRatioAvailable());
        assertTrue(Double.isNaN(camera.getAspectRatio()));
        assertTrue(Double.isNaN(camera.getHalfWidth()));
        assertTrue(Double.isNaN(camera.getHalfHeight()));
        assertEquals(NEAR, camera.getNear());
        assertEquals(FAR, camera.getFar());
    }

    /**
     * A perspective camera can have its far plane at infinity, with or without aspect ratio.
     */
    @Test
    void perspective_whenFarIsInfinite_returnsInfiniteProjection() {
        final var camera1 = SceneCamera.perspective(NAME, FIELD_OF_VIEW, ASPECT_RATIO, NEAR,
                Double.POSITIVE_INFINITY);
        final var camera2 = SceneCamera.perspective(NAME, FIELD_OF_VIEW, NEAR, Double.POSITIVE_INFINITY);

        assertEquals(Double.POSITIVE_INFINITY, camera1.getFar());
        assertEquals(Double.POSITIVE_INFINITY, camera2.getFar());
    }

    /**
     * The name of a perspective camera is optional.
     */
    @Test
    void perspective_whenNameIsNull_returnsUnnamedCamera() {
        assertNull(SceneCamera.perspective(null, FIELD_OF_VIEW, NEAR, FAR).getName());
    }

    /**
     * A field of view outside (0, pi) is rejected by both perspective factories.
     *
     * @param value value under test.
     */
    @ParameterizedTest
    @ValueSource(doubles = {Double.NaN, 0.0, -1.0, Math.PI, FIELD_OF_VIEW_ABOVE_PI, Double.POSITIVE_INFINITY})
    void perspective_whenFieldOfViewIsInvalid_throwsIllegalArgumentException(final double value) {
        assertThrows(IllegalArgumentException.class,
                () -> SceneCamera.perspective(NAME, value, ASPECT_RATIO, NEAR, FAR));
        assertThrows(IllegalArgumentException.class,
                () -> SceneCamera.perspective(NAME, value, NEAR, FAR));
    }

    /**
     * An aspect ratio that is not positive and finite is rejected.
     *
     * @param value value under test.
     */
    @ParameterizedTest
    @ValueSource(doubles = {Double.NaN, 0.0, -1.0, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY})
    void perspective_whenAspectRatioIsInvalid_throwsIllegalArgumentException(final double value) {
        assertThrows(IllegalArgumentException.class,
                () -> SceneCamera.perspective(NAME, FIELD_OF_VIEW, value, NEAR, FAR));
    }

    /**
     * A near distance that is not positive, or is infinite, is rejected by both perspective factories.
     *
     * @param value value under test.
     */
    @ParameterizedTest
    @ValueSource(doubles = {Double.NaN, 0.0, -1.0, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY})
    void perspective_whenNearIsInvalid_throwsIllegalArgumentException(final double value) {
        assertThrows(IllegalArgumentException.class,
                () -> SceneCamera.perspective(NAME, FIELD_OF_VIEW, ASPECT_RATIO, value, FAR));
        assertThrows(IllegalArgumentException.class,
                () -> SceneCamera.perspective(NAME, FIELD_OF_VIEW, value, FAR));
    }

    /**
     * A far distance that is not greater than the near one is rejected by both perspective factories.
     *
     * @param value value under test.
     */
    @ParameterizedTest
    @ValueSource(doubles = {Double.NaN, 0.0, -1.0, NEAR, BEFORE_NEAR, Double.NEGATIVE_INFINITY})
    void perspective_whenFarIsNotBeyondNear_throwsIllegalArgumentException(final double value) {
        assertThrows(IllegalArgumentException.class,
                () -> SceneCamera.perspective(NAME, FIELD_OF_VIEW, ASPECT_RATIO, NEAR, value));
        assertThrows(IllegalArgumentException.class,
                () -> SceneCamera.perspective(NAME, FIELD_OF_VIEW, NEAR, value));
    }

    /**
     * A perspective camera defined by its horizontal field of view and with an aspect ratio also has a vertical
     * one.
     */
    @Test
    void perspectiveHorizontal_whenAspectRatioIsGiven_returnsCameraWithBothFieldsOfView() {
        final var camera = SceneCamera.perspectiveHorizontal(NAME, HORIZONTAL_FIELD_OF_VIEW, ASPECT_RATIO, NEAR,
                FAR);

        assertEquals(NAME, camera.getName());
        assertEquals(SceneCamera.Type.PERSPECTIVE, camera.getType());
        assertTrue(camera.isHorizontal());
        assertEquals(HORIZONTAL_FIELD_OF_VIEW, camera.getHorizontalFieldOfView());
        assertEquals(DERIVED_FIELD_OF_VIEW, camera.getVerticalFieldOfView(), ERROR);
        assertTrue(camera.isAspectRatioAvailable());
        assertEquals(ASPECT_RATIO, camera.getAspectRatio());
        assertTrue(Double.isNaN(camera.getHalfWidth()));
        assertTrue(Double.isNaN(camera.getHalfHeight()));
        assertEquals(NEAR, camera.getNear());
        assertEquals(FAR, camera.getFar());
    }

    /**
     * A perspective camera defined by its horizontal field of view and without an aspect ratio has no vertical one.
     */
    @Test
    void perspectiveHorizontal_whenNoAspectRatioIsGiven_returnsCameraWithoutVerticalFieldOfView() {
        final var camera = SceneCamera.perspectiveHorizontal(null, HORIZONTAL_FIELD_OF_VIEW, NEAR,
                Double.POSITIVE_INFINITY);

        assertNull(camera.getName());
        assertEquals(SceneCamera.Type.PERSPECTIVE, camera.getType());
        assertTrue(camera.isHorizontal());
        assertEquals(HORIZONTAL_FIELD_OF_VIEW, camera.getHorizontalFieldOfView());
        assertTrue(Double.isNaN(camera.getVerticalFieldOfView()));
        assertFalse(camera.isAspectRatioAvailable());
        assertTrue(Double.isNaN(camera.getAspectRatio()));
        assertTrue(Double.isNaN(camera.getHalfWidth()));
        assertTrue(Double.isNaN(camera.getHalfHeight()));
        assertEquals(NEAR, camera.getNear());
        assertEquals(Double.POSITIVE_INFINITY, camera.getFar());
    }

    /**
     * Cameras that are not defined by a horizontal field of view report that they do not have one.
     */
    @Test
    void isHorizontal_whenCameraIsNotDefinedByHorizontalFieldOfView_returnsFalse() {
        final var camera1 = SceneCamera.perspective(NAME, FIELD_OF_VIEW, ASPECT_RATIO, NEAR, FAR);
        final var camera2 = SceneCamera.orthographic(NAME, HALF_WIDTH, HALF_HEIGHT, NEAR, FAR);

        assertFalse(camera1.isHorizontal());
        assertTrue(Double.isNaN(camera1.getHorizontalFieldOfView()));
        assertFalse(camera2.isHorizontal());
        assertTrue(Double.isNaN(camera2.getHorizontalFieldOfView()));
    }

    /**
     * A horizontal field of view outside (0, pi) is rejected by both factories.
     *
     * @param value value under test.
     */
    @ParameterizedTest
    @ValueSource(doubles = {Double.NaN, 0.0, -1.0, Math.PI, FIELD_OF_VIEW_ABOVE_PI, Double.POSITIVE_INFINITY})
    void perspectiveHorizontal_whenFieldOfViewIsInvalid_throwsIllegalArgumentException(final double value) {
        assertThrows(IllegalArgumentException.class,
                () -> SceneCamera.perspectiveHorizontal(NAME, value, ASPECT_RATIO, NEAR, FAR));
        assertThrows(IllegalArgumentException.class,
                () -> SceneCamera.perspectiveHorizontal(NAME, value, NEAR, FAR));
    }

    /**
     * An aspect ratio that is not positive and finite is rejected.
     *
     * @param value value under test.
     */
    @ParameterizedTest
    @ValueSource(doubles = {Double.NaN, 0.0, -1.0, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY})
    void perspectiveHorizontal_whenAspectRatioIsInvalid_throwsIllegalArgumentException(final double value) {
        assertThrows(IllegalArgumentException.class,
                () -> SceneCamera.perspectiveHorizontal(NAME, HORIZONTAL_FIELD_OF_VIEW, value, NEAR, FAR));
    }

    /**
     * An aspect ratio so extreme that the vertical field of view is not in (0, pi) is rejected.
     */
    @Test
    void perspectiveHorizontal_whenVerticalFieldOfViewIsOutOfRange_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class, () -> SceneCamera.perspectiveHorizontal(NAME,
                HORIZONTAL_FIELD_OF_VIEW, TOO_NARROW_ASPECT_RATIO, NEAR, FAR));
        assertThrows(IllegalArgumentException.class, () -> SceneCamera.perspectiveHorizontal(NAME,
                TINY_FIELD_OF_VIEW, TOO_WIDE_ASPECT_RATIO, NEAR, FAR));
    }

    /**
     * A near distance that is not positive, or is infinite, is rejected by both factories.
     *
     * @param value value under test.
     */
    @ParameterizedTest
    @ValueSource(doubles = {Double.NaN, 0.0, -1.0, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY})
    void perspectiveHorizontal_whenNearIsInvalid_throwsIllegalArgumentException(final double value) {
        assertThrows(IllegalArgumentException.class,
                () -> SceneCamera.perspectiveHorizontal(NAME, HORIZONTAL_FIELD_OF_VIEW, ASPECT_RATIO, value, FAR));
        assertThrows(IllegalArgumentException.class,
                () -> SceneCamera.perspectiveHorizontal(NAME, HORIZONTAL_FIELD_OF_VIEW, value, FAR));
    }

    /**
     * A far distance that is not greater than the near one is rejected by both factories.
     *
     * @param value value under test.
     */
    @ParameterizedTest
    @ValueSource(doubles = {Double.NaN, 0.0, -1.0, NEAR, BEFORE_NEAR, Double.NEGATIVE_INFINITY})
    void perspectiveHorizontal_whenFarIsNotBeyondNear_throwsIllegalArgumentException(final double value) {
        assertThrows(IllegalArgumentException.class,
                () -> SceneCamera.perspectiveHorizontal(NAME, HORIZONTAL_FIELD_OF_VIEW, ASPECT_RATIO, NEAR, value));
        assertThrows(IllegalArgumentException.class,
                () -> SceneCamera.perspectiveHorizontal(NAME, HORIZONTAL_FIELD_OF_VIEW, NEAR, value));
    }

    /**
     * An orthographic camera keeps its values and has no perspective ones.
     */
    @Test
    void orthographic_whenValuesAreValid_returnsCameraWithValues() {
        final var camera = SceneCamera.orthographic(NAME, HALF_WIDTH, HALF_HEIGHT, NEAR, FAR);

        assertEquals(NAME, camera.getName());
        assertEquals(SceneCamera.Type.ORTHOGRAPHIC, camera.getType());
        assertTrue(Double.isNaN(camera.getVerticalFieldOfView()));
        assertFalse(camera.isAspectRatioAvailable());
        assertTrue(Double.isNaN(camera.getAspectRatio()));
        assertEquals(HALF_WIDTH, camera.getHalfWidth());
        assertEquals(HALF_HEIGHT, camera.getHalfHeight());
        assertEquals(NEAR, camera.getNear());
        assertEquals(FAR, camera.getFar());
    }

    /**
     * The near plane of an orthographic camera can be at or behind the camera.
     *
     * @param value value under test.
     */
    @ParameterizedTest
    @ValueSource(doubles = {0.0, BEHIND_NEAR})
    void orthographic_whenNearIsZeroOrNegative_returnsCamera(final double value) {
        final var camera = SceneCamera.orthographic(null, HALF_WIDTH, HALF_HEIGHT, value, FAR);

        assertNull(camera.getName());
        assertEquals(value, camera.getNear());
    }

    /**
     * A half width that is not positive and finite is rejected.
     *
     * @param value value under test.
     */
    @ParameterizedTest
    @ValueSource(doubles = {Double.NaN, 0.0, -1.0, Double.POSITIVE_INFINITY})
    void orthographic_whenHalfWidthIsInvalid_throwsIllegalArgumentException(final double value) {
        assertThrows(IllegalArgumentException.class,
                () -> SceneCamera.orthographic(NAME, value, HALF_HEIGHT, NEAR, FAR));
    }

    /**
     * A half height that is not positive and finite is rejected.
     *
     * @param value value under test.
     */
    @ParameterizedTest
    @ValueSource(doubles = {Double.NaN, 0.0, -1.0, Double.POSITIVE_INFINITY})
    void orthographic_whenHalfHeightIsInvalid_throwsIllegalArgumentException(final double value) {
        assertThrows(IllegalArgumentException.class,
                () -> SceneCamera.orthographic(NAME, HALF_WIDTH, value, NEAR, FAR));
    }

    /**
     * A near distance that is not finite is rejected.
     *
     * @param value value under test.
     */
    @ParameterizedTest
    @ValueSource(doubles = {Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY})
    void orthographic_whenNearIsNotFinite_throwsIllegalArgumentException(final double value) {
        assertThrows(IllegalArgumentException.class,
                () -> SceneCamera.orthographic(NAME, HALF_WIDTH, HALF_HEIGHT, value, FAR));
    }

    /**
     * A far distance that is infinite or not greater than the near one is rejected.
     *
     * @param value value under test.
     */
    @ParameterizedTest
    @ValueSource(doubles = {Double.NaN, Double.POSITIVE_INFINITY, NEAR, 0.0, -1.0})
    void orthographic_whenFarIsInvalid_throwsIllegalArgumentException(final double value) {
        assertThrows(IllegalArgumentException.class,
                () -> SceneCamera.orthographic(NAME, HALF_WIDTH, HALF_HEIGHT, NEAR, value));
    }
}
