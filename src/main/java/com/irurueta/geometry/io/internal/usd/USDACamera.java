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

import com.irurueta.geometry.io.AnimationChannel;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.SceneCamera;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Camera of a {@code Camera} prim: keeps its default values and time samples, and gives its {@link SceneCamera} and the
 * curves of its animated values.
 * <p>
 * A camera looks towards -Z with +Y up, as the ones of a scene. The vertical field of view of a perspective camera is
 * {@code 2 * atan(verticalAperture / (2 * focalLength))} and its aspect ratio is
 * {@code horizontalAperture / verticalAperture}. The half sizes of an orthographic camera are the apertures divided by
 * 20, in units of the scene.
 * <p>
 * The value of an attribute of the camera is its default value, or its earliest sample if it has no default, or else
 * the fallback of USD: a perspective projection, a focal length of 50, apertures of 20.955 and 15.2908, no aperture
 * offsets and a clipping range from 1 to 1000000.
 * <p>
 * Keeping values never fails: they are only checked by {@link #camera(String)} and {@link #curves(USDATimeline)}, so
 * that a reading that does not need cameras is not affected by them.
 */
final class USDACamera {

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
    private static final String HORIZONTAL_APERTURE = "horizontalAperture";

    /**
     * Name of the attribute of the vertical aperture.
     */
    private static final String VERTICAL_APERTURE = "verticalAperture";

    /**
     * Names of the attributes of the aperture offsets.
     */
    private static final List<String> APERTURE_OFFSETS =
            List.of("horizontalApertureOffset", "verticalApertureOffset");

    /**
     * Name of the attribute of the clipping range.
     */
    private static final String CLIPPING_RANGE = "clippingRange";

    /**
     * Token of a perspective projection.
     */
    private static final String PERSPECTIVE = "perspective";

    /**
     * Token of an orthographic projection.
     */
    private static final String ORTHOGRAPHIC = "orthographic";

    /**
     * Focal length of a camera that does not declare it.
     */
    private static final double DEFAULT_FOCAL_LENGTH = 50.0;

    /**
     * Horizontal aperture of a camera that does not declare it.
     */
    private static final double DEFAULT_HORIZONTAL_APERTURE = 20.955;

    /**
     * Vertical aperture of a camera that does not declare it.
     */
    private static final double DEFAULT_VERTICAL_APERTURE = 15.2908;

    /**
     * Near and far distances of a camera that does not declare them.
     */
    private static final double[] DEFAULT_CLIPPING_RANGE = {1.0, 1000000.0};

    /**
     * Divisor of an aperture that gives the half size of an orthographic camera: apertures are in tenths of a unit of
     * the scene.
     */
    private static final double APERTURE_PER_HALF_SIZE = 20.0;

    /**
     * End of the error message of a value that is not a number.
     */
    private static final String MUST_BE_NUMBERS = " must have numbers: ";

    /**
     * Text between the name of an attribute and the number of values that it needs.
     */
    private static final String MUST_HAVE = " must have ";

    /**
     * Creates the exception of an error from its message.
     */
    private final Function<String, GeometryDataException> errors;

    /**
     * Default values by attribute name, without the ones that are {@code None}.
     */
    private final Map<String, Object> defaults = new HashMap<>();

    /**
     * Time samples by attribute name, without empty ones.
     */
    private final Map<String, USDASamples> samples = new HashMap<>();

    /**
     * Creates the camera of a prim.
     *
     * @param errors creates the exception of an error from its message; it is expected to add the path of the prim.
     */
    USDACamera(final Function<String, GeometryDataException> errors) {
        this.errors = errors;
    }

    /**
     * Keeps the default value of an attribute of the prim. Attributes that a camera does not use are ignored.
     *
     * @param name  name of the attribute.
     * @param value value as given by the parser (a number, a token or a list of numbers), or null if it is
     *              {@code None}.
     */
    void attribute(final String name, final Object value) {
        if (value != null) {
            defaults.put(name, value);
        }
    }

    /**
     * Keeps the time samples of an attribute of the prim. Attributes that a camera does not use are ignored.
     *
     * @param attributeSamples samples of the attribute, all of them given.
     */
    void timeSamples(final USDASamples attributeSamples) {
        if (!attributeSamples.isEmpty()) {
            samples.put(attributeSamples.name(), attributeSamples);
        }
    }

    /**
     * Gets the camera with the values of the rest pose.
     *
     * @param name name of the camera, or null.
     * @return the camera.
     * @throws GeometryDataException if the projection is unknown or changes, there is an aperture offset other than 0,
     *                               or the values do not make a camera.
     */
    SceneCamera camera(final String name) throws GeometryDataException {
        final var orthographic = isOrthographic();
        checkApertureOffsets();
        final var horizontal = positive(HORIZONTAL_APERTURE, DEFAULT_HORIZONTAL_APERTURE);
        final var vertical = positive(VERTICAL_APERTURE, DEFAULT_VERTICAL_APERTURE);
        final var range = restValues(CLIPPING_RANGE, DEFAULT_CLIPPING_RANGE);
        try {
            if (orthographic) {
                return SceneCamera.orthographic(name, horizontal / APERTURE_PER_HALF_SIZE,
                        vertical / APERTURE_PER_HALF_SIZE, range[0], range[1]);
            }
            final var focalLength = positive(FOCAL_LENGTH, DEFAULT_FOCAL_LENGTH);
            return SceneCamera.perspective(name, fieldOfView(focalLength, vertical), horizontal / vertical, range[0],
                    range[1]);
        } catch (final IllegalArgumentException e) {
            throw errors.apply("The values do not make a camera: " + e.getMessage());
        }
    }

    /**
     * Gets the curves of the animated values of the camera, one for each animated property of a camera. A curve has a
     * single value at each time. The field of view and the aspect ratio are resampled, because they are not linear
     * between the samples of the attributes that give them.
     * <p>
     * Of the values of the rest pose only the ones that are joined with animated ones are checked here, the others are
     * by {@link #camera(String)}.
     *
     * @param timeline times of the layer.
     * @return the curves by property, which is empty if no value of the camera is animated.
     * @throws GeometryDataException if the projection is unknown or changes, there is an aperture offset other than 0,
     *                               a sample is blocked, a sample or a value joined with it does not make a camera, or
     *                               a resampled curve needs too many keyframes.
     */
    Map<AnimationChannel.Property, USDACurve> curves(final USDATimeline timeline) throws GeometryDataException {
        final var orthographic = isOrthographic();
        checkApertureOffsets();
        final var result = new EnumMap<AnimationChannel.Property, USDACurve>(AnimationChannel.Property.class);
        final var horizontal = positiveCurve(HORIZONTAL_APERTURE, timeline);
        final var vertical = positiveCurve(VERTICAL_APERTURE, timeline);
        if (orthographic) {
            final var factor = 1.0 / APERTURE_PER_HALF_SIZE;
            if (horizontal != null) {
                result.put(AnimationChannel.Property.HALF_WIDTH, horizontal.scale(factor));
            }
            if (vertical != null) {
                result.put(AnimationChannel.Property.HALF_HEIGHT, vertical.scale(factor));
            }
        } else {
            addPerspectiveCurves(positiveCurve(FOCAL_LENGTH, timeline), horizontal, vertical, result);
        }
        addClippingCurves(orthographic, timeline, result);
        return Collections.unmodifiableMap(result);
    }

    /**
     * Adds the curves of the field of view and the aspect ratio, if they are animated.
     *
     * @param focalLength curve of the focal length, or null if it is not animated.
     * @param horizontal  curve of the horizontal aperture, or null if it is not animated.
     * @param vertical    curve of the vertical aperture, or null if it is not animated.
     * @param result      curves where they are added.
     * @throws GeometryDataException if the curves cannot be computed.
     */
    private void addPerspectiveCurves(final USDACurve focalLength, final USDACurve horizontal,
                                      final USDACurve vertical,
                                      final Map<AnimationChannel.Property, USDACurve> result)
            throws GeometryDataException {
        if (focalLength != null || vertical != null) {
            // a constant curve takes the first time of the other one, so that it adds no keyframe
            final var time = (focalLength != null ? focalLength : vertical).times()[0];
            final var first = focalLength != null ? focalLength
                    : constant(FOCAL_LENGTH, DEFAULT_FOCAL_LENGTH, time);
            final var second = vertical != null ? vertical
                    : constant(VERTICAL_APERTURE, DEFAULT_VERTICAL_APERTURE, time);
            result.put(AnimationChannel.Property.VERTICAL_FIELD_OF_VIEW, first.merge(second).resample(values -> {
                final var angle = fieldOfView(values[0], values[1]);
                if (!(angle > 0.0 && angle < Math.PI)) {
                    throw errors.apply("The focal length " + values[0] + " and the vertical aperture " + values[1]
                            + " do not make a field of view");
                }
                return new double[]{angle};
            }, USDACurve.MAX_KEYFRAMES));
        }
        if (horizontal != null || vertical != null) {
            final var time = (horizontal != null ? horizontal : vertical).times()[0];
            final var first = horizontal != null ? horizontal
                    : constant(HORIZONTAL_APERTURE, DEFAULT_HORIZONTAL_APERTURE, time);
            final var second = vertical != null ? vertical
                    : constant(VERTICAL_APERTURE, DEFAULT_VERTICAL_APERTURE, time);
            result.put(AnimationChannel.Property.ASPECT_RATIO, first.merge(second)
                    .resample(values -> new double[]{values[0] / values[1]}, USDACurve.MAX_KEYFRAMES));
        }
    }

    /**
     * Adds the curves of the clipping planes, if they are animated.
     *
     * @param orthographic whether the camera is orthographic.
     * @param timeline     times of the layer.
     * @param result       curves where they are added.
     * @throws GeometryDataException if a sample is not a valid clipping range.
     */
    private void addClippingCurves(final boolean orthographic, final USDATimeline timeline,
                                   final Map<AnimationChannel.Property, USDACurve> result)
            throws GeometryDataException {
        final var curve = curve(CLIPPING_RANGE, DEFAULT_CLIPPING_RANGE.length, timeline);
        if (curve == null) {
            return;
        }
        // both planes are linear over the same times, hence checking the keyframes is enough
        for (final var time : curve.times()) {
            final var range = curve.valuesAt(time);
            if (!(range[1] > range[0] && (orthographic || range[0] > 0.0))) {
                throw errors.apply(CLIPPING_RANGE + " has a sample that does not make a camera: (" + range[0] + ", "
                        + range[1] + ")");
            }
        }
        result.put(AnimationChannel.Property.NEAR, curve.select(0));
        result.put(AnimationChannel.Property.FAR, curve.select(1));
    }

    /**
     * Gets the projection, checking that all its samples give the same one.
     *
     * @return true if it is orthographic.
     * @throws GeometryDataException if a projection is unknown, a sample is blocked or the projection changes.
     */
    private boolean isOrthographic() throws GeometryDataException {
        final var attributeSamples = samples.get(PROJECTION);
        var projection = defaults.get(PROJECTION);
        if (attributeSamples != null) {
            for (var i = 0; i < attributeSamples.size(); i++) {
                final var token = attributeSamples.tokenAt(i);
                if (token == null) {
                    throw errors.apply(PROJECTION + " has a sample that is blocked or is not a token");
                }
                if (projection == null) {
                    projection = token;
                } else if (!projection.equals(token)) {
                    throw errors.apply("The projection of a camera cannot change: " + projection + " and " + token);
                }
            }
        }
        if (projection == null || PERSPECTIVE.equals(projection)) {
            return false;
        }
        if (ORTHOGRAPHIC.equals(projection)) {
            return true;
        }
        throw errors.apply("Unknown " + PROJECTION + ": " + projection);
    }

    /**
     * Checks that the aperture offsets are 0, both their default values and their samples.
     *
     * @throws GeometryDataException if an offset is not 0 or a sample is blocked.
     */
    private void checkApertureOffsets() throws GeometryDataException {
        for (final var name : APERTURE_OFFSETS) {
            var offset = defaults.containsKey(name) ? number(name, defaults.get(name)) : 0.0;
            final var attributeSamples = samples.get(name);
            if (attributeSamples != null) {
                for (var i = 0; i < attributeSamples.size() && offset == 0.0; i++) {
                    offset = sample(attributeSamples, i, 1)[0];
                }
            }
            if (offset != 0.0) {
                throw errors.apply("Aperture offsets are not supported: " + name + " is " + offset);
            }
        }
    }

    /**
     * Gets the rest value of an attribute that must be positive and finite.
     *
     * @param name     name of the attribute.
     * @param fallback value if the attribute has no default and no samples.
     * @return the value.
     * @throws GeometryDataException if the value is not positive and finite.
     */
    private double positive(final String name, final double fallback) throws GeometryDataException {
        return checkPositive(name, restValues(name, new double[]{fallback})[0]);
    }

    /**
     * Gets the rest values of a numeric attribute.
     *
     * @param name     name of the attribute.
     * @param fallback values if the attribute has no default and no samples, which tell how many there must be.
     * @return the default values, else those of the earliest sample, else the fallback.
     * @throws GeometryDataException if there is another number of values, they are not numbers or the earliest sample
     *                               is blocked.
     */
    private double[] restValues(final String name, final double[] fallback) throws GeometryDataException {
        final var value = defaults.get(name);
        if (value == null) {
            final var attributeSamples = samples.get(name);
            return attributeSamples == null ? fallback : sample(attributeSamples, 0, fallback.length);
        }
        if (fallback.length == 1) {
            return new double[]{number(name, value)};
        }
        if (!(value instanceof List<?> list) || list.size() != fallback.length) {
            throw errors.apply(name + MUST_HAVE + fallback.length + " values: " + value);
        }
        final var result = new double[fallback.length];
        for (var i = 0; i < result.length; i++) {
            result[i] = number(name, list.get(i));
        }
        return result;
    }

    /**
     * Gets the values of a sample.
     *
     * @param attributeSamples samples of an attribute.
     * @param index            position of the sample by time.
     * @param width            number of values that it must have.
     * @return the values.
     * @throws GeometryDataException if the sample is blocked, is not numeric or has another number of values.
     */
    private double[] sample(final USDASamples attributeSamples, final int index, final int width)
            throws GeometryDataException {
        final var result = attributeSamples.valuesAt(index);
        if (result == null || result.length != width) {
            throw errors.apply(attributeSamples.name() + MUST_HAVE + width + " numbers in its sample at time "
                    + attributeSamples.timeAt(index));
        }
        return result;
    }

    /**
     * Converts a value of the parser into a number.
     *
     * @param name  name of the attribute.
     * @param value value.
     * @return the number.
     * @throws GeometryDataException if it is not a number.
     */
    private double number(final String name, final Object value) throws GeometryDataException {
        if (!(value instanceof Number number)) {
            throw errors.apply(name + MUST_BE_NUMBERS + value);
        }
        return number.doubleValue();
    }

    /**
     * Checks that a value is positive and finite.
     *
     * @param name  name of the attribute.
     * @param value value.
     * @return the value.
     * @throws GeometryDataException if it is not.
     */
    private double checkPositive(final String name, final double value) throws GeometryDataException {
        if (!(value > 0.0 && Double.isFinite(value))) {
            throw errors.apply(name + " must be positive and finite: " + value);
        }
        return value;
    }

    /**
     * Gets the curve of the samples of an attribute.
     *
     * @param name     name of the attribute.
     * @param width    number of values that each sample must have.
     * @param timeline times of the layer.
     * @return the curve, or null if the attribute has no samples.
     * @throws GeometryDataException if a sample is blocked, is not numeric or has another number of values.
     */
    private USDACurve curve(final String name, final int width, final USDATimeline timeline)
            throws GeometryDataException {
        final var attributeSamples = samples.get(name);
        if (attributeSamples == null) {
            return null;
        }
        final var result = USDACurve.of(attributeSamples, timeline, errors);
        if (result.componentCount() != width) {
            throw errors.apply(name + MUST_HAVE + width + " numbers in each sample");
        }
        return result;
    }

    /**
     * Gets the curve of the samples of an attribute of one value that must be positive.
     *
     * @param name     name of the attribute.
     * @param timeline times of the layer.
     * @return the curve, or null if the attribute has no samples.
     * @throws GeometryDataException if a sample is blocked or is not a positive number.
     */
    private USDACurve positiveCurve(final String name, final USDATimeline timeline) throws GeometryDataException {
        final var result = curve(name, 1, timeline);
        if (result != null) {
            for (final var value : result.values()) {
                checkPositive(name, value);
            }
        }
        return result;
    }

    /**
     * Gets the curve of an attribute that is not animated, to be joined with an animated one.
     *
     * @param name     name of the attribute.
     * @param fallback value if the attribute has no default.
     * @param time     time of its only keyframe, which must be one of the other curve to add none.
     * @return the curve.
     * @throws GeometryDataException if the value is not positive and finite.
     */
    private USDACurve constant(final String name, final double fallback, final double time)
            throws GeometryDataException {
        return USDACurve.linear(name, new double[]{time}, new double[]{positive(name, fallback)}, errors);
    }

    /**
     * Gets the vertical field of view of a perspective camera.
     *
     * @param focalLength focal length.
     * @param aperture    vertical aperture, in the same unit.
     * @return angle in radians.
     */
    private static double fieldOfView(final double focalLength, final double aperture) {
        return 2.0 * Math.atan(aperture / (2.0 * focalLength));
    }
}
