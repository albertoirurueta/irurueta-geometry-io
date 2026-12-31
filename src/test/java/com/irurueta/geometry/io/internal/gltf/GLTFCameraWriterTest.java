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

import com.irurueta.geometry.io.Animation;
import com.irurueta.geometry.io.AnimationChannel;
import com.irurueta.geometry.io.AnimationSampler;
import com.irurueta.geometry.io.GeometryFeature;
import com.irurueta.geometry.io.Scene;
import com.irurueta.geometry.io.SceneCamera;
import java.util.EnumSet;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests of {@link GLTFCameraWriter}.
 */
class GLTFCameraWriterTest {

    /**
     * A field of view.
     */
    private static final double FIELD_OF_VIEW = 1.0;

    /**
     * Another field of view.
     */
    private static final double WIDE_FIELD_OF_VIEW = 2.0;

    /**
     * An aspect ratio.
     */
    private static final double ASPECT = 2.0;

    /**
     * Near plane.
     */
    private static final double NEAR = 0.5;

    /**
     * Far plane.
     */
    private static final double FAR = 10.0;

    /**
     * Times of two keyframes.
     */
    private static final double[] TIMES = {0.0, 1.0};

    /**
     * Error of values stored as floats.
     */
    private static final double EXACT = 1e-6;

    /**
     * Error of resampled values.
     */
    private static final double RESAMPLED = 1e-3;

    /**
     * Number of times where tracks are compared.
     */
    private static final int SAMPLES = 100;

    /**
     * A perspective camera with all its values.
     */
    @Test
    void toJson_whenPerspective_writesAllValues() {
        final var lost = EnumSet.noneOf(GeometryFeature.class);

        final var json = GLTFCameraWriter.toJson(
                SceneCamera.perspective("a\"b", FIELD_OF_VIEW, ASPECT, NEAR, FAR), lost);

        assertEquals("{\"name\":\"a\\\"b\",\"type\":\"perspective\",\"perspective\":{\"yfov\":1.0,"
                + "\"aspectRatio\":2.0,\"znear\":0.5,\"zfar\":10.0}}", json);
        assertTrue(lost.isEmpty());
    }

    /**
     * An infinite far plane and a missing aspect ratio are left out.
     */
    @Test
    void toJson_whenNoAspectRatioAndInfiniteFar_leavesThemOut() {
        final var lost = EnumSet.noneOf(GeometryFeature.class);

        final var json = GLTFCameraWriter.toJson(
                SceneCamera.perspective(null, FIELD_OF_VIEW, NEAR, Double.POSITIVE_INFINITY), lost);

        assertEquals("{\"type\":\"perspective\",\"perspective\":{\"yfov\":1.0,\"znear\":0.5}}", json);
        assertTrue(lost.isEmpty());
    }

    /**
     * A horizontal field of view is converted with the aspect ratio.
     */
    @Test
    void toJson_whenHorizontalWithAspectRatio_writesTheVerticalFieldOfView() {
        final var lost = EnumSet.noneOf(GeometryFeature.class);
        final var camera = SceneCamera.perspectiveHorizontal(null, FIELD_OF_VIEW, ASPECT, NEAR, FAR);

        final var json = GLTFCameraWriter.toJson(camera, lost);

        assertTrue(json.contains("\"yfov\":" + vertical(FIELD_OF_VIEW, ASPECT)));
        assertTrue(json.contains("\"aspectRatio\":2.0"));
        assertTrue(lost.isEmpty());
    }

    /**
     * A horizontal field of view without aspect ratio is written with an aspect ratio of 1.
     */
    @Test
    void toJson_whenHorizontalWithoutAspectRatio_writesAspectRatioOneAndReportsIt() {
        final var lost = EnumSet.noneOf(GeometryFeature.class);

        final var json = GLTFCameraWriter.toJson(
                SceneCamera.perspectiveHorizontal(null, FIELD_OF_VIEW, NEAR, FAR), lost);

        assertTrue(json.contains("\"yfov\":1.0,\"aspectRatio\":1.0"));
        assertEquals(EnumSet.of(GeometryFeature.SCENE_CAMERAS), lost);
    }

    /**
     * An orthographic camera writes half sizes.
     */
    @Test
    void toJson_whenOrthographic_writesHalfSizes() {
        final var lost = EnumSet.noneOf(GeometryFeature.class);

        final var json = GLTFCameraWriter.toJson(SceneCamera.orthographic(null, ASPECT, FIELD_OF_VIEW, NEAR, FAR),
                lost);

        assertEquals("{\"type\":\"orthographic\",\"orthographic\":{\"xmag\":2.0,\"ymag\":1.0,"
                + "\"znear\":0.5,\"zfar\":10.0}}", json);
        assertTrue(lost.isEmpty());
    }

    /**
     * A negative near plane becomes 0.
     */
    @Test
    void toJson_whenOrthographicNearIsNegative_writesZeroAndReportsIt() {
        final var lost = EnumSet.noneOf(GeometryFeature.class);

        final var json = GLTFCameraWriter.toJson(SceneCamera.orthographic(null, 1.0, 1.0, -NEAR, FAR), lost);

        assertTrue(json.contains("\"znear\":0.0,\"zfar\":10.0"));
        assertEquals(EnumSet.of(GeometryFeature.SCENE_CAMERAS), lost);
    }

    /**
     * A view volume behind the camera keeps a positive far plane.
     */
    @Test
    void toJson_whenOrthographicFarIsNotPositive_writesTheSmallestFar() {
        final var lost = EnumSet.noneOf(GeometryFeature.class);

        final var json = GLTFCameraWriter.toJson(SceneCamera.orthographic(null, 1.0, 1.0, -FAR, -NEAR), lost);

        assertTrue(json.contains("\"zfar\":" + (double) Float.MIN_NORMAL));
        assertEquals(EnumSet.of(GeometryFeature.SCENE_CAMERAS), lost);
    }

    /**
     * A camera without channels has no tracks.
     */
    @Test
    void tracks_whenNotAnimated_returnsNoTracks() {
        final var camera = SceneCamera.perspective(null, FIELD_OF_VIEW, NEAR, FAR);
        final var lost = EnumSet.noneOf(GeometryFeature.class);

        assertTrue(tracks(camera, lost, List.of()).isEmpty());
        assertTrue(lost.isEmpty());
    }

    /**
     * Every property of a perspective camera has a track with the same keyframes.
     */
    @Test
    void tracks_whenPerspectiveAnimated_keepsKeyframesOfEveryProperty() {
        final var camera = SceneCamera.perspective(null, FIELD_OF_VIEW, ASPECT, NEAR, FAR);
        final var lost = EnumSet.noneOf(GeometryFeature.class);

        final var result = tracks(camera, lost, List.of(
                linear(AnimationChannel.Property.FAR, FAR, FAR + 1.0),
                linear(AnimationChannel.Property.NEAR, NEAR, 1.0),
                linear(AnimationChannel.Property.ASPECT_RATIO, ASPECT, 1.0),
                linear(AnimationChannel.Property.VERTICAL_FIELD_OF_VIEW, FIELD_OF_VIEW, WIDE_FIELD_OF_VIEW)));

        assertEquals(List.of("perspective/yfov", "perspective/aspectRatio", "perspective/znear",
                "perspective/zfar"), names(result));
        assertArrayEquals(new float[]{1.0f, 2.0f}, result.getFirst().track().getValues());
        assertTrue(lost.isEmpty());
    }

    /**
     * Pointers to values that the camera does not define are left out.
     */
    @Test
    void tracks_whenAspectRatioAndFarAreNotDefined_leavesThemOutAndReportsIt() {
        final var camera = SceneCamera.perspective(null, FIELD_OF_VIEW, NEAR, Double.POSITIVE_INFINITY);
        final var lost = EnumSet.noneOf(GeometryFeature.class);

        final var result = tracks(camera, lost, List.of(
                linear(AnimationChannel.Property.ASPECT_RATIO, ASPECT, 1.0),
                linear(AnimationChannel.Property.FAR, FAR, FAR + 1.0)));

        assertTrue(result.isEmpty());
        assertEquals(EnumSet.of(GeometryFeature.ANIMATIONS), lost);
    }

    /**
     * An animated horizontal field of view and aspect ratio are resampled together.
     */
    @Test
    void tracks_whenHorizontalAndAspectRatioAnimated_resamplesTheVerticalFieldOfView() {
        final var camera = SceneCamera.perspectiveHorizontal(null, FIELD_OF_VIEW, ASPECT, NEAR, FAR);
        final var lost = EnumSet.noneOf(GeometryFeature.class);

        final var result = tracks(camera, lost, List.of(
                linear(AnimationChannel.Property.HORIZONTAL_FIELD_OF_VIEW, FIELD_OF_VIEW, WIDE_FIELD_OF_VIEW),
                linear(AnimationChannel.Property.ASPECT_RATIO, ASPECT, 1.0)));

        assertEquals(List.of("perspective/yfov", "perspective/aspectRatio"), names(result));
        assertVerticalFieldOfView(result.getFirst().track(), FIELD_OF_VIEW, WIDE_FIELD_OF_VIEW, ASPECT, 1.0);
        assertTrue(lost.isEmpty());
    }

    /**
     * Only one of them animated is combined with the rest value of the other.
     */
    @Test
    void tracks_whenOnlyOneOfHorizontalAndAspectRatioAnimated_usesTheRestValueOfTheOther() {
        final var camera = SceneCamera.perspectiveHorizontal(null, FIELD_OF_VIEW, ASPECT, NEAR, FAR);
        final var lost = EnumSet.noneOf(GeometryFeature.class);

        final var fieldOfView = tracks(camera, lost, List.of(
                linear(AnimationChannel.Property.HORIZONTAL_FIELD_OF_VIEW, FIELD_OF_VIEW, WIDE_FIELD_OF_VIEW)));
        final var aspectRatio = tracks(camera, lost, List.of(
                linear(AnimationChannel.Property.ASPECT_RATIO, ASPECT, 1.0)));
        final var near = tracks(camera, lost, List.of(linear(AnimationChannel.Property.NEAR, NEAR, 1.0)));

        assertVerticalFieldOfView(fieldOfView.getFirst().track(), FIELD_OF_VIEW, WIDE_FIELD_OF_VIEW, ASPECT,
                ASPECT);
        assertVerticalFieldOfView(aspectRatio.getFirst().track(), FIELD_OF_VIEW, FIELD_OF_VIEW, ASPECT, 1.0);
        assertEquals(List.of("perspective/znear"), names(near));
        assertTrue(lost.isEmpty());
    }

    /**
     * Without aspect ratio, the horizontal field of view is the vertical one.
     */
    @Test
    void tracks_whenHorizontalWithoutAspectRatio_copiesTheFieldOfViewAndReportsIt() {
        final var camera = SceneCamera.perspectiveHorizontal(null, FIELD_OF_VIEW, NEAR, FAR);
        final var lost = EnumSet.noneOf(GeometryFeature.class);

        final var result = tracks(camera, lost, List.of(
                linear(AnimationChannel.Property.HORIZONTAL_FIELD_OF_VIEW, FIELD_OF_VIEW, WIDE_FIELD_OF_VIEW)));

        assertArrayEquals(new float[]{1.0f, 2.0f}, result.getFirst().track().getValues());
        assertEquals(EnumSet.of(GeometryFeature.SCENE_CAMERAS), lost);
    }

    /**
     * A horizontal camera without aspect ratio and without field of view channel has no field of view track.
     */
    @Test
    void tracks_whenHorizontalWithoutAspectRatioAnimatesAspectRatio_reportsOnlyTheAnimation() {
        final var camera = SceneCamera.perspectiveHorizontal(null, FIELD_OF_VIEW, NEAR, FAR);
        final var lost = EnumSet.noneOf(GeometryFeature.class);

        final var result = tracks(camera, lost, List.of(linear(AnimationChannel.Property.ASPECT_RATIO, ASPECT,
                1.0)));

        assertTrue(result.isEmpty());
        assertEquals(EnumSet.of(GeometryFeature.ANIMATIONS), lost);
    }

    /**
     * Half sizes and planes of an orthographic camera are tracks.
     */
    @Test
    void tracks_whenOrthographicAnimated_writesHalfSizes() {
        final var camera = SceneCamera.orthographic(null, 1.0, 1.0, NEAR, FAR);
        final var lost = EnumSet.noneOf(GeometryFeature.class);

        final var result = tracks(camera, lost, List.of(
                linear(AnimationChannel.Property.HALF_WIDTH, 1.0, ASPECT),
                linear(AnimationChannel.Property.HALF_HEIGHT, 1.0, ASPECT),
                linear(AnimationChannel.Property.NEAR, NEAR, 1.0),
                linear(AnimationChannel.Property.FAR, FAR, FAR + 1.0)));

        assertEquals(List.of("orthographic/xmag", "orthographic/ymag", "orthographic/znear", "orthographic/zfar"),
                names(result));
        assertTrue(lost.isEmpty());
    }

    /**
     * Negative keyframes of the near plane are clamped.
     */
    @Test
    void tracks_whenOrthographicNearKeyframeIsNegative_clampsItAndReportsIt() {
        final var camera = SceneCamera.orthographic(null, 1.0, 1.0, -NEAR, FAR);
        final var lost = EnumSet.noneOf(GeometryFeature.class);

        final var track = tracks(camera, lost, List.of(linear(AnimationChannel.Property.NEAR, -1.0, 1.0)))
                .getFirst().track();

        final var times = track.getTimes();
        final var values = track.getValues();
        for (var k = 0; k < times.length; k++) {
            assertEquals(Math.max(0.0, -1.0 + 2.0 * times[k]), values[k], RESAMPLED);
        }
        assertEquals(EnumSet.of(GeometryFeature.ANIMATIONS), lost);
    }

    /**
     * A cubic near plane whose control points are negative, but not its values, is not reported.
     */
    @Test
    void tracks_whenOnlyControlPointsOfNearAreNegative_reportsNothing() {
        final var camera = SceneCamera.orthographic(null, 1.0, 1.0, NEAR, FAR);
        final var lost = EnumSet.noneOf(GeometryFeature.class);

        final var result = tracks(camera, lost, List.of(AnimationChannel.cubicSpline(0,
                AnimationChannel.Property.NEAR, TIMES, new double[]{NEAR, NEAR}, new double[2],
                new double[]{-2.0, 0.0})));

        assertEquals(1, result.size());
        assertTrue(lost.isEmpty());
    }

    /**
     * Channels of other cameras are not converted.
     */
    @Test
    void tracks_whenChannelIsOfAnotherCamera_ignoresIt() {
        final var camera = SceneCamera.perspective(null, FIELD_OF_VIEW, NEAR, FAR);
        final var builder = new Scene.Builder();
        builder.addCamera(camera);
        builder.addCamera(camera);
        final var animation = new Animation(null, List.of(
                AnimationChannel.linear(1, AnimationChannel.Property.NEAR, TIMES, new double[]{NEAR, 1.0})));
        builder.addAnimation(animation);

        final var result = GLTFCameraWriter.tracks(new AnimationSampler(builder.build(), animation), 0, camera,
                EnumSet.noneOf(GeometryFeature.class));

        assertTrue(result.isEmpty());
    }

    /**
     * Checks a resampled vertical field of view.
     *
     * @param track      the track.
     * @param fromAngle  horizontal field of view at time 0.
     * @param toAngle    horizontal field of view at time 1.
     * @param fromAspect aspect ratio at time 0.
     * @param toAspect   aspect ratio at time 1.
     */
    private static void assertVerticalFieldOfView(final GLTFTrack track, final double fromAngle,
                                                  final double toAngle, final double fromAspect,
                                                  final double toAspect) {
        final var times = track.getTimes();
        final var values = track.getValues();
        for (var i = 0; i <= SAMPLES; i++) {
            final var time = (double) i / SAMPLES;
            var k = 1;
            while (k < times.length - 1 && times[k] < time) {
                k++;
            }
            final var fraction = (time - times[k - 1]) / (times[k] - times[k - 1]);
            final var value = values[k - 1] + (values[k] - values[k - 1]) * fraction;
            final var expected = vertical(fromAngle + (toAngle - fromAngle) * time,
                    fromAspect + (toAspect - fromAspect) * time);
            assertEquals(expected, value, RESAMPLED);
        }
        assertEquals(vertical(fromAngle, fromAspect), values[0], EXACT);
    }

    /**
     * Computes a vertical field of view.
     *
     * @param horizontal horizontal field of view.
     * @param aspect     aspect ratio.
     * @return vertical field of view.
     */
    private static double vertical(final double horizontal, final double aspect) {
        return 2.0 * Math.atan(Math.tan(horizontal / 2.0) / aspect);
    }

    /**
     * Creates a linear channel of the first camera.
     *
     * @param property animated property.
     * @param from     value at time 0.
     * @param to       value at time 1.
     * @return the channel.
     */
    private static AnimationChannel linear(final AnimationChannel.Property property, final double from,
                                           final double to) {
        return AnimationChannel.linear(0, property, TIMES, new double[]{from, to});
    }

    /**
     * Converts the channels of a camera.
     *
     * @param camera   the camera.
     * @param lost     set of lost features.
     * @param channels channels of the camera.
     * @return the tracks.
     */
    private static List<GLTFCameraWriter.CameraTrack> tracks(final SceneCamera camera,
                                                             final EnumSet<GeometryFeature> lost,
                                                             final List<AnimationChannel> channels) {
        final var builder = new Scene.Builder();
        builder.addCamera(camera);
        final var animation = new Animation(null, channels);
        builder.addAnimation(animation);
        return GLTFCameraWriter.tracks(new AnimationSampler(builder.build(), animation), 0, camera, lost);
    }

    /**
     * Gets the properties of some tracks.
     *
     * @param tracks the tracks.
     * @return their properties.
     */
    private static List<String> names(final List<GLTFCameraWriter.CameraTrack> tracks) {
        return tracks.stream().map(GLTFCameraWriter.CameraTrack::property).toList();
    }
}
