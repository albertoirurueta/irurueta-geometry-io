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
package com.irurueta.geometry.io.internal.gltf;

import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.SceneCamera;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link GLTFCameraDecoder}.
 */
class GLTFCameraDecoderTest {

    /**
     * Type of a perspective camera.
     */
    private static final String PERSPECTIVE = "perspective";

    /**
     * Type of an orthographic camera.
     */
    private static final String ORTHOGRAPHIC = "orthographic";

    /**
     * Name of a camera.
     */
    private static final String NAME = "camera";

    /**
     * Value that is absent.
     */
    private static final double ABSENT = Double.NaN;

    /**
     * Aspect ratio.
     */
    private static final double ASPECT_RATIO = 1.5;

    /**
     * Vertical field of view in radians.
     */
    private static final double YFOV = 0.8;

    /**
     * Horizontal magnification.
     */
    private static final double XMAG = 3.0;

    /**
     * Vertical magnification.
     */
    private static final double YMAG = 2.0;

    /**
     * Distance to the near plane.
     */
    private static final double ZNEAR = 0.5;

    /**
     * Distance to the far plane.
     */
    private static final double ZFAR = 100.0;

    /**
     * Checks all the values of a perspective camera.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void decode_whenPerspective_returnsPerspectiveCamera() throws GeometryDataException {
        final var camera = decodeSingle(perspective(ASPECT_RATIO, YFOV, ZNEAR, ZFAR));

        assertEquals(NAME, camera.getName());
        assertEquals(SceneCamera.Type.PERSPECTIVE, camera.getType());
        assertEquals(ASPECT_RATIO, camera.getAspectRatio());
        assertEquals(YFOV, camera.getVerticalFieldOfView());
        assertEquals(ZNEAR, camera.getNear());
        assertEquals(ZFAR, camera.getFar());
    }

    /**
     * Checks that an absent far plane is infinite and an absent aspect ratio is not available.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void decode_whenPerspectiveValuesAreAbsent_returnsInfiniteFarAndNoAspectRatio() throws GeometryDataException {
        final var camera = decodeSingle(perspective(ABSENT, YFOV, ZNEAR, ABSENT));

        assertFalse(camera.isAspectRatioAvailable());
        assertEquals(YFOV, camera.getVerticalFieldOfView());
        assertEquals(Double.POSITIVE_INFINITY, camera.getFar());
    }

    /**
     * Checks all the values of an orthographic camera.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void decode_whenOrthographic_returnsOrthographicCamera() throws GeometryDataException {
        final var camera = decodeSingle(orthographic(XMAG, YMAG, ZNEAR, ZFAR));

        assertEquals(NAME, camera.getName());
        assertEquals(SceneCamera.Type.ORTHOGRAPHIC, camera.getType());
        assertEquals(XMAG, camera.getHalfWidth());
        assertEquals(YMAG, camera.getHalfHeight());
        assertEquals(ZNEAR, camera.getNear());
        assertEquals(ZFAR, camera.getFar());
    }

    /**
     * Checks that negative magnifications give positive half sizes.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void decode_whenMagnificationsAreNegative_returnsAbsoluteValues() throws GeometryDataException {
        final var camera = decodeSingle(orthographic(-XMAG, -YMAG, ZNEAR, ZFAR));

        assertEquals(XMAG, camera.getHalfWidth());
        assertEquals(YMAG, camera.getHalfHeight());
    }

    /**
     * Checks that the order of the cameras is kept.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void decode_whenSeveralCameras_keepsTheirOrder() throws GeometryDataException {
        final var result = GLTFCameraDecoder.decode(List.of(
                orthographic(XMAG, YMAG, ZNEAR, ZFAR), perspective(ASPECT_RATIO, YFOV, ZNEAR, ZFAR)));

        assertEquals(List.of(SceneCamera.Type.ORTHOGRAPHIC, SceneCamera.Type.PERSPECTIVE),
                result.stream().map(SceneCamera::getType).toList());
    }

    /**
     * Checks that there are no cameras when the document has none.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void decode_whenNoCameras_returnsEmptyList() throws GeometryDataException {
        assertTrue(GLTFCameraDecoder.decode(List.of()).isEmpty());
    }

    /**
     * Checks that a missing or wrong value fails with the index of the camera.
     *
     * @param invalid camera with a wrong value.
     */
    @ParameterizedTest
    @MethodSource("invalidCameras")
    void decode_whenValueIsMissingOrNotValid_throwsGeometryDataException(final GLTFDocument.Camera invalid) {
        final var cameras = List.of(perspective(ASPECT_RATIO, YFOV, ZNEAR, ZFAR), invalid);

        final var exception = assertThrows(GeometryDataException.class, () -> GLTFCameraDecoder.decode(cameras));

        assertTrue(exception.getMessage().startsWith("cameras[1]"));
    }

    /**
     * Creates cameras with a missing or wrong value.
     *
     * @return cameras.
     */
    private static Stream<GLTFDocument.Camera> invalidCameras() {
        return Stream.of(
                perspective(ASPECT_RATIO, ABSENT, ZNEAR, ZFAR),
                perspective(ASPECT_RATIO, 0.0, ZNEAR, ZFAR),
                perspective(ASPECT_RATIO, Math.PI, ZNEAR, ZFAR),
                perspective(0.0, YFOV, ZNEAR, ZFAR),
                perspective(-ASPECT_RATIO, YFOV, ZNEAR, ZFAR),
                perspective(ASPECT_RATIO, YFOV, ABSENT, ZFAR),
                perspective(ABSENT, YFOV, 0.0, ZFAR),
                perspective(ASPECT_RATIO, YFOV, ZNEAR, ZNEAR),
                orthographic(ABSENT, YMAG, ZNEAR, ZFAR),
                orthographic(0.0, YMAG, ZNEAR, ZFAR),
                orthographic(XMAG, ABSENT, ZNEAR, ZFAR),
                orthographic(XMAG, 0.0, ZNEAR, ZFAR),
                orthographic(XMAG, YMAG, ABSENT, ZFAR),
                orthographic(XMAG, YMAG, ZNEAR, ABSENT),
                orthographic(XMAG, YMAG, ZFAR, ZNEAR));
    }

    /**
     * Decodes one camera.
     *
     * @param camera camera of the document.
     * @return camera of the scene.
     * @throws GeometryDataException if the camera is not valid.
     */
    private static SceneCamera decodeSingle(final GLTFDocument.Camera camera) throws GeometryDataException {
        return GLTFCameraDecoder.decode(List.of(camera)).getFirst();
    }

    /**
     * Creates a perspective camera of a document.
     *
     * @param aspectRatio aspect ratio.
     * @param yfov        vertical field of view.
     * @param znear       near plane.
     * @param zfar        far plane.
     * @return camera.
     */
    private static GLTFDocument.Camera perspective(final double aspectRatio, final double yfov, final double znear,
            final double zfar) {
        return new GLTFDocument.Camera(NAME, PERSPECTIVE, aspectRatio, yfov, ABSENT, ABSENT, znear, zfar);
    }

    /**
     * Creates an orthographic camera of a document.
     *
     * @param xmag  horizontal magnification.
     * @param ymag  vertical magnification.
     * @param znear near plane.
     * @param zfar  far plane.
     * @return camera.
     */
    private static GLTFDocument.Camera orthographic(final double xmag, final double ymag, final double znear,
            final double zfar) {
        return new GLTFDocument.Camera(NAME, ORTHOGRAPHIC, ABSENT, ABSENT, xmag, ymag, znear, zfar);
    }
}
