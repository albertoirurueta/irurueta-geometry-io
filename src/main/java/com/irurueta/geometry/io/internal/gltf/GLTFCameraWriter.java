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

import com.irurueta.geometry.io.AnimationChannel;
import com.irurueta.geometry.io.AnimationSampler;
import com.irurueta.geometry.io.GeometryFeature;
import com.irurueta.geometry.io.SceneCamera;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Writes the cameras of a scene as cameras of glTF, and converts the channels that animate them.
 * <p>
 * glTF only has the vertical field of view, so a horizontal one gives {@code 2 * atan(tan(x / 2) / aspectRatio)}, which
 * is resampled when the field of view or the aspect ratio are animated. A camera with a horizontal field of view and
 * without aspect ratio is written with an aspect ratio of 1. The near plane of an orthographic camera cannot be
 * negative in glTF. What is changed or left out is added to a set of lost features.
 */
public final class GLTFCameraWriter {

    /**
     * Aspect ratio of a camera with a horizontal field of view that does not have one.
     */
    private static final double DEFAULT_ASPECT_RATIO = 1.0;

    /**
     * Far plane of an orthographic camera whose whole view volume is behind it, since glTF needs a positive one.
     */
    private static final double SMALLEST_FAR = Float.MIN_NORMAL;

    /**
     * Not instantiable.
     */
    private GLTFCameraWriter() {
    }

    /**
     * Builds the JSON of a camera.
     *
     * @param camera camera of the scene.
     * @param lost   set where {@link GeometryFeature#SCENE_CAMERAS} is added if the camera is changed.
     * @return JSON object of the camera.
     */
    public static String toJson(final SceneCamera camera, final Set<GeometryFeature> lost) {
        final var json = new StringBuilder("{");
        if (camera.getName() != null) {
            json.append("\"name\":").append(GLTFMaterialWriter.quote(camera.getName())).append(',');
        }
        final var perspective = camera.getType() == SceneCamera.Type.PERSPECTIVE;
        final var type = perspective ? GLTFFormat.KEY_PERSPECTIVE : GLTFFormat.KEY_ORTHOGRAPHIC;
        json.append("\"type\":\"").append(type).append("\",\"").append(type).append("\":{");
        var near = camera.getNear();
        var far = camera.getFar();
        if (perspective) {
            var yfov = camera.getVerticalFieldOfView();
            var aspectRatio = camera.getAspectRatio();
            if (camera.isHorizontal()) {
                if (camera.isAspectRatioAvailable()) {
                    yfov = verticalFieldOfView(camera.getHorizontalFieldOfView(), aspectRatio);
                } else {
                    yfov = camera.getHorizontalFieldOfView();
                    aspectRatio = DEFAULT_ASPECT_RATIO;
                    lost.add(GeometryFeature.SCENE_CAMERAS);
                }
            }
            append(json, GLTFFormat.KEY_YFOV, yfov);
            if (!Double.isNaN(aspectRatio)) {
                json.append(',');
                append(json, GLTFFormat.KEY_ASPECT_RATIO, aspectRatio);
            }
        } else {
            append(json, GLTFFormat.KEY_XMAG, camera.getHalfWidth());
            json.append(',');
            append(json, GLTFFormat.KEY_YMAG, camera.getHalfHeight());
            if (near < 0.0) {
                near = 0.0;
                far = far > 0.0 ? far : SMALLEST_FAR;
                lost.add(GeometryFeature.SCENE_CAMERAS);
            }
        }
        json.append(',');
        append(json, GLTFFormat.KEY_ZNEAR, near);
        if (Double.isFinite(far)) {
            json.append(',');
            append(json, GLTFFormat.KEY_ZFAR, far);
        }
        return json.append("}}").toString();
    }

    /**
     * Converts the channels of one camera in an animation, cut to its duration.
     *
     * @param sampler sampler of the animation.
     * @param index   index of the camera in the scene.
     * @param camera  the camera of that index.
     * @param lost    set where {@link GeometryFeature#ANIMATIONS} is added for channels that are left out or changed,
     *                and {@link GeometryFeature#SCENE_CAMERAS} for a horizontal field of view without aspect ratio.
     * @return one track for each animated property of the file, which is empty if the camera is not animated.
     * @throws IllegalArgumentException if a value does not fit in a {@code float}.
     */
    static List<CameraTrack> tracks(final AnimationSampler sampler, final int index, final SceneCamera camera,
                                    final Set<GeometryFeature> lost) {
        final var channels = channelsOf(sampler, index);
        final var result = new ArrayList<CameraTrack>();
        if (channels.isEmpty()) {
            return result;
        }
        final var duration = sampler.getAnimation().getDuration();
        final var perspective = camera.getType() == SceneCamera.Type.PERSPECTIVE;
        final var prefix = (perspective ? GLTFFormat.KEY_PERSPECTIVE : GLTFFormat.KEY_ORTHOGRAPHIC) + "/";
        if (perspective) {
            addFieldOfView(result, sampler, channels, camera, prefix, lost);
            final var aspectRatio = channels.get(AnimationChannel.Property.ASPECT_RATIO);
            if (aspectRatio != null) {
                if (camera.isAspectRatioAvailable()) {
                    result.add(new CameraTrack(prefix + GLTFFormat.KEY_ASPECT_RATIO,
                            convert(sampler, aspectRatio, camera.getAspectRatio(), duration)));
                } else {
                    lost.add(GeometryFeature.ANIMATIONS);
                }
            }
        } else {
            addValue(result, sampler, channels.get(AnimationChannel.Property.HALF_WIDTH), camera.getHalfWidth(),
                    prefix + GLTFFormat.KEY_XMAG);
            addValue(result, sampler, channels.get(AnimationChannel.Property.HALF_HEIGHT), camera.getHalfHeight(),
                    prefix + GLTFFormat.KEY_YMAG);
        }

        final var near = channels.get(AnimationChannel.Property.NEAR);
        if (near != null) {
            var track = convert(sampler, near, perspective ? camera.getNear() : Math.max(camera.getNear(), 0.0),
                    duration);
            if (!perspective && !track.isWithin(0.0, Double.POSITIVE_INFINITY)) {
                track = clampNear(sampler, near, duration, lost);
            }
            result.add(new CameraTrack(prefix + GLTFFormat.KEY_ZNEAR, track));
        }
        final var far = channels.get(AnimationChannel.Property.FAR);
        if (far != null) {
            if (Double.isFinite(camera.getFar())) {
                result.add(new CameraTrack(prefix + GLTFFormat.KEY_ZFAR,
                        convert(sampler, far, camera.getFar(), duration)));
            } else {
                lost.add(GeometryFeature.ANIMATIONS);
            }
        }
        return result;
    }

    /**
     * Adds the track of the vertical field of view of a perspective camera, if it changes.
     *
     * @param result   tracks where it is added.
     * @param sampler  sampler of the animation.
     * @param channels index of the channel of each animated property of the camera.
     * @param camera   the camera.
     * @param prefix   prefix of the name of the property.
     * @param lost     set where lost features are added.
     */
    private static void addFieldOfView(final List<CameraTrack> result, final AnimationSampler sampler,
                                       final Map<AnimationChannel.Property, Integer> channels,
                                       final SceneCamera camera, final String prefix,
                                       final Set<GeometryFeature> lost) {
        final var name = prefix + GLTFFormat.KEY_YFOV;
        if (!camera.isHorizontal()) {
            addValue(result, sampler, channels.get(AnimationChannel.Property.VERTICAL_FIELD_OF_VIEW),
                    camera.getVerticalFieldOfView(), name);
            return;
        }

        final var fieldOfView = channels.get(AnimationChannel.Property.HORIZONTAL_FIELD_OF_VIEW);
        if (!camera.isAspectRatioAvailable()) {
            if (fieldOfView != null) {
                lost.add(GeometryFeature.SCENE_CAMERAS);
            }
            addValue(result, sampler, fieldOfView, camera.getHorizontalFieldOfView(), name);
            return;
        }

        final var aspectRatio = channels.get(AnimationChannel.Property.ASPECT_RATIO);
        final var all = sampler.getAnimation().getChannels();
        final var used = new ArrayList<AnimationChannel>();
        if (fieldOfView != null) {
            used.add(all.get(fieldOfView));
        }
        if (aspectRatio != null) {
            used.add(all.get(aspectRatio));
        }
        if (used.isEmpty()) {
            return;
        }
        final var value = new double[1];
        result.add(new CameraTrack(name, GLTFTrackConverter.resample(used, (time, output) -> {
            var horizontal = camera.getHorizontalFieldOfView();
            if (fieldOfView != null) {
                sampler.sampleChannel(fieldOfView, time, value, 0);
                horizontal = value[0];
            }
            var aspect = camera.getAspectRatio();
            if (aspectRatio != null) {
                sampler.sampleChannel(aspectRatio, time, value, 0);
                aspect = value[0];
            }
            output[0] = verticalFieldOfView(horizontal, aspect);
        }, GLTFTrackSampler.Kind.values(1), sampler.getAnimation().getDuration())));
    }

    /**
     * Adds the track of a property that is the same in glTF, if it has a channel.
     *
     * @param result  tracks where it is added.
     * @param sampler sampler of the animation.
     * @param channel index of the channel, or null.
     * @param rest    value without animation.
     * @param name    name of the property.
     */
    private static void addValue(final List<CameraTrack> result, final AnimationSampler sampler,
                                 final Integer channel, final double rest, final String name) {
        if (channel != null) {
            result.add(new CameraTrack(name,
                    convert(sampler, channel, rest, sampler.getAnimation().getDuration())));
        }
    }

    /**
     * Converts the channel of one value.
     *
     * @param sampler  sampler of the animation.
     * @param channel  index of the channel.
     * @param rest     value without animation.
     * @param duration duration of the animation.
     * @return the track.
     */
    private static GLTFTrack convert(final AnimationSampler sampler, final int channel, final double rest,
                                     final double duration) {
        return GLTFTrackConverter.convert(sampler, new int[]{channel}, new double[]{rest}, duration);
    }

    /**
     * Resamples the near plane of an orthographic camera without its negative values.
     *
     * @param sampler  sampler of the animation.
     * @param channel  index of the channel.
     * @param duration duration of the animation.
     * @param lost     set where {@link GeometryFeature#ANIMATIONS} is added if a value is negative.
     * @return the track.
     */
    private static GLTFTrack clampNear(final AnimationSampler sampler, final int channel, final double duration,
                                       final Set<GeometryFeature> lost) {
        final var used = List.of(sampler.getAnimation().getChannels().get(channel));
        return GLTFTrackConverter.resample(used, (time, output) -> {
            sampler.sampleChannel(channel, time, output, 0);
            if (output[0] < 0.0) {
                output[0] = 0.0;
                lost.add(GeometryFeature.ANIMATIONS);
            }
        }, GLTFTrackSampler.Kind.values(1), duration);
    }

    /**
     * Gets the channels of one camera.
     *
     * @param sampler sampler of the animation.
     * @param camera  index of the camera.
     * @return index of the channel of each animated property.
     */
    private static Map<AnimationChannel.Property, Integer> channelsOf(final AnimationSampler sampler,
                                                                      final int camera) {
        final var result = new EnumMap<AnimationChannel.Property, Integer>(AnimationChannel.Property.class);
        final var channels = sampler.getAnimation().getChannels();
        for (var i = 0; i < channels.size(); i++) {
            final var channel = channels.get(i);
            if (channel.getTargetType() == AnimationChannel.TargetType.CAMERA && channel.getTargetIndex() == camera) {
                result.put(channel.getProperty(), i);
            }
        }
        return result;
    }

    /**
     * Computes a vertical field of view from a horizontal one.
     *
     * @param horizontal  horizontal field of view in radians.
     * @param aspectRatio width divided by height.
     * @return vertical field of view in radians.
     */
    private static double verticalFieldOfView(final double horizontal, final double aspectRatio) {
        // atan2 gives a number even if an interpolated aspect ratio is zero
        return 2.0 * Math.atan2(Math.tan(horizontal / 2.0), aspectRatio);
    }

    /**
     * Appends a member with a number to a JSON object.
     *
     * @param json  object being built.
     * @param name  name of the member.
     * @param value finite value.
     */
    private static void append(final StringBuilder json, final String name, final double value) {
        json.append('"').append(name).append("\":").append(value);
    }

    /**
     * Keyframes of one property of a camera.
     *
     * @param property property of the camera in the file, relative to it, such as {@code perspective/yfov}.
     * @param track    keyframes of the property.
     */
    record CameraTrack(String property, GLTFTrack track) {
    }
}
