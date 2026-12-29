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

/**
 * Camera of a {@link Scene}, as defined by 3D scene formats: a perspective or an orthographic projection with its
 * clipping planes. Instances are immutable.
 * <p>
 * A camera looks towards -Z with +Y up in its own space (+X points to the right). Distances are expressed in the
 * units of the scene and angles in radians. A perspective camera is defined by its vertical field of view or, as some
 * formats do, by its horizontal one (see {@link #isHorizontal()}). The projection matrix of a camera can be built
 * with the {@code perspective} and {@code orthographic} methods of {@code com.irurueta.geometry.Transform4x4}, which
 * follow OpenGL conventions (depth between -1 and 1) and store matrices in column-major order. The values accepted by
 * the factories of this class are the ones accepted by those methods.
 * <p>
 * {@code com.irurueta.geometry.PinholeCamera} is not used because it has no clipping planes, no orthographic
 * projection and does not follow OpenGL conventions. This class is not named {@code Camera} because
 * {@code irurueta-geometry} already has a type with that name.
 * <p>
 * This class is not related to {@link GeometryFeature#CAMERAS}, which refers to the cameras of a
 * structure-from-motion reconstruction.
 */
public final class SceneCamera {

    /**
     * Description of the aspect ratio in error messages.
     */
    private static final String ASPECT_RATIO = "aspect ratio";

    /**
     * Description of the vertical field of view in error messages.
     */
    private static final String VERTICAL_FIELD_OF_VIEW = "vertical field of view";

    /**
     * Description of the horizontal field of view in error messages.
     */
    private static final String HORIZONTAL_FIELD_OF_VIEW = "horizontal field of view";

    /**
     * Name of the camera, or {@code null} if it has none.
     */
    private final String name;

    /**
     * Type of projection.
     */
    private final Type type;

    /**
     * Vertical field of view in radians, or {@code NaN} if the camera is orthographic or it is defined by its
     * horizontal field of view and has no aspect ratio.
     */
    private final double verticalFieldOfView;

    /**
     * Horizontal field of view in radians, or {@code NaN} if the camera is not defined by it.
     */
    private final double horizontalFieldOfView;

    /**
     * Width divided by height, or {@code NaN} if it is not available or the camera is orthographic.
     */
    private final double aspectRatio;

    /**
     * Half of the width of the view volume, or {@code NaN} if the camera is perspective.
     */
    private final double halfWidth;

    /**
     * Half of the height of the view volume, or {@code NaN} if the camera is perspective.
     */
    private final double halfHeight;

    /**
     * Distance to the near clipping plane.
     */
    private final double near;

    /**
     * Distance to the far clipping plane.
     */
    private final double far;

    /**
     * Constructor. Arguments must have already been validated.
     *
     * @param name       name of the camera, or {@code null}.
     * @param type       type of projection.
     * @param horizontal aspect ratio (possibly {@code NaN}) of a perspective camera, or half width of an
     *                   orthographic one.
     * @param vertical   vertical field of view of a perspective camera, or half height of an orthographic one.
     * @param near       distance to the near clipping plane.
     * @param far        distance to the far clipping plane.
     */
    private SceneCamera(final String name, final Type type, final double horizontal, final double vertical,
            final double near, final double far) {
        this.name = name;
        this.type = type;
        if (type == Type.PERSPECTIVE) {
            verticalFieldOfView = vertical;
            horizontalFieldOfView = Double.NaN;
            aspectRatio = horizontal;
            halfWidth = Double.NaN;
            halfHeight = Double.NaN;
        } else {
            verticalFieldOfView = Double.NaN;
            horizontalFieldOfView = Double.NaN;
            aspectRatio = Double.NaN;
            halfWidth = horizontal;
            halfHeight = vertical;
        }
        this.near = near;
        this.far = far;
    }

    /**
     * Constructor of a perspective camera defined by its horizontal field of view. Arguments must have already been
     * validated.
     *
     * @param name                  name of the camera, or {@code null}.
     * @param horizontalFieldOfView horizontal field of view in radians.
     * @param aspectRatio           width divided by height, possibly {@code NaN}.
     * @param near                  distance to the near clipping plane.
     * @param far                   distance to the far clipping plane.
     */
    private SceneCamera(final String name, final double horizontalFieldOfView, final double aspectRatio,
            final double near, final double far) {
        this.name = name;
        type = Type.PERSPECTIVE;
        verticalFieldOfView = toVerticalFieldOfView(horizontalFieldOfView, aspectRatio);
        this.horizontalFieldOfView = horizontalFieldOfView;
        this.aspectRatio = aspectRatio;
        halfWidth = Double.NaN;
        halfHeight = Double.NaN;
        this.near = near;
        this.far = far;
    }

    /**
     * Creates a perspective camera.
     *
     * @param name                name of the camera, or {@code null} if it has none.
     * @param verticalFieldOfView vertical field of view in radians, in (0, pi).
     * @param aspectRatio         width divided by height of the viewport, positive and finite.
     * @param near                distance to the near clipping plane, positive.
     * @param far                 distance to the far clipping plane, greater than near. It can be
     *                            {@link Double#POSITIVE_INFINITY} for an infinite projection.
     * @return a new perspective camera.
     * @throws IllegalArgumentException if the field of view is not in (0, pi), the aspect ratio is not positive and
     *                                  finite, near is not positive, far is not greater than near, or any value is
     *                                  {@code NaN}.
     */
    public static SceneCamera perspective(final String name, final double verticalFieldOfView,
            final double aspectRatio, final double near, final double far) {
        checkPositiveAndFinite(aspectRatio, ASPECT_RATIO);
        checkPerspective(verticalFieldOfView, VERTICAL_FIELD_OF_VIEW, near, far);
        return new SceneCamera(name, Type.PERSPECTIVE, aspectRatio, verticalFieldOfView, near, far);
    }

    /**
     * Creates a perspective camera without an aspect ratio, so that the one of the viewport must be used.
     *
     * @param name                name of the camera, or {@code null} if it has none.
     * @param verticalFieldOfView vertical field of view in radians, in (0, pi).
     * @param near                distance to the near clipping plane, positive.
     * @param far                 distance to the far clipping plane, greater than near. It can be
     *                            {@link Double#POSITIVE_INFINITY} for an infinite projection.
     * @return a new perspective camera.
     * @throws IllegalArgumentException if the field of view is not in (0, pi), near is not positive, far is not
     *                                  greater than near, or any value is {@code NaN}.
     */
    public static SceneCamera perspective(final String name, final double verticalFieldOfView, final double near,
            final double far) {
        checkPerspective(verticalFieldOfView, VERTICAL_FIELD_OF_VIEW, near, far);
        return new SceneCamera(name, Type.PERSPECTIVE, Double.NaN, verticalFieldOfView, near, far);
    }

    /**
     * Creates a perspective camera defined by its horizontal field of view. Its vertical field of view is
     * {@code 2 * atan(tan(horizontalFieldOfView / 2) / aspectRatio)}.
     *
     * @param name                  name of the camera, or {@code null} if it has none.
     * @param horizontalFieldOfView horizontal field of view in radians, in (0, pi).
     * @param aspectRatio           width divided by height of the viewport, positive and finite.
     * @param near                  distance to the near clipping plane, positive.
     * @param far                   distance to the far clipping plane, greater than near. It can be
     *                              {@link Double#POSITIVE_INFINITY} for an infinite projection.
     * @return a new perspective camera.
     * @throws IllegalArgumentException if the field of view is not in (0, pi), the aspect ratio is not positive and
     *                                  finite, the resulting vertical field of view is not in (0, pi) because the
     *                                  aspect ratio is extreme, near is not positive, far is not greater than near,
     *                                  or any value is {@code NaN}.
     */
    public static SceneCamera perspectiveHorizontal(final String name, final double horizontalFieldOfView,
            final double aspectRatio, final double near, final double far) {
        checkPositiveAndFinite(aspectRatio, ASPECT_RATIO);
        checkPerspective(horizontalFieldOfView, HORIZONTAL_FIELD_OF_VIEW, near, far);
        checkFieldOfView(toVerticalFieldOfView(horizontalFieldOfView, aspectRatio), VERTICAL_FIELD_OF_VIEW);
        return new SceneCamera(name, horizontalFieldOfView, aspectRatio, near, far);
    }

    /**
     * Creates a perspective camera defined by its horizontal field of view and without an aspect ratio, so that the
     * one of the viewport must be used. Its vertical field of view is not available.
     *
     * @param name                  name of the camera, or {@code null} if it has none.
     * @param horizontalFieldOfView horizontal field of view in radians, in (0, pi).
     * @param near                  distance to the near clipping plane, positive.
     * @param far                   distance to the far clipping plane, greater than near. It can be
     *                              {@link Double#POSITIVE_INFINITY} for an infinite projection.
     * @return a new perspective camera.
     * @throws IllegalArgumentException if the field of view is not in (0, pi), near is not positive, far is not
     *                                  greater than near, or any value is {@code NaN}.
     */
    public static SceneCamera perspectiveHorizontal(final String name, final double horizontalFieldOfView,
            final double near, final double far) {
        checkPerspective(horizontalFieldOfView, HORIZONTAL_FIELD_OF_VIEW, near, far);
        return new SceneCamera(name, horizontalFieldOfView, Double.NaN, near, far);
    }

    /**
     * Creates an orthographic camera.
     *
     * @param name       name of the camera, or {@code null} if it has none.
     * @param halfWidth  half of the width of the view volume, positive and finite.
     * @param halfHeight half of the height of the view volume, positive and finite.
     * @param near       distance to the near clipping plane, finite. It can be zero or negative.
     * @param far        distance to the far clipping plane, finite and greater than near.
     * @return a new orthographic camera.
     * @throws IllegalArgumentException if a half size is not positive and finite, near or far is not finite, or far
     *                                  is not greater than near.
     */
    public static SceneCamera orthographic(final String name, final double halfWidth, final double halfHeight,
            final double near, final double far) {
        checkPositiveAndFinite(halfWidth, "half width");
        checkPositiveAndFinite(halfHeight, "half height");
        if (!Double.isFinite(near) || !Double.isFinite(far)) {
            throw new IllegalArgumentException("near and far of an orthographic camera must be finite, but are "
                    + near + " and " + far);
        }
        checkFarBeyondNear(near, far);
        return new SceneCamera(name, Type.ORTHOGRAPHIC, halfWidth, halfHeight, near, far);
    }

    /**
     * Gets the name of this camera.
     *
     * @return name of the camera, or {@code null} if it has none.
     */
    public String getName() {
        return name;
    }

    /**
     * Gets the type of projection of this camera.
     *
     * @return type of projection.
     */
    public Type getType() {
        return type;
    }

    /**
     * Gets the vertical field of view of a perspective camera.
     *
     * @return vertical field of view in radians, or {@code NaN} if the camera is orthographic or it is defined by
     * its horizontal field of view and has no aspect ratio.
     */
    public double getVerticalFieldOfView() {
        return verticalFieldOfView;
    }

    /**
     * Indicates whether this camera is perspective and defined by its horizontal field of view.
     *
     * @return {@code true} if the camera is defined by its horizontal field of view, {@code false} otherwise.
     */
    public boolean isHorizontal() {
        return !Double.isNaN(horizontalFieldOfView);
    }

    /**
     * Gets the horizontal field of view of a perspective camera defined by it.
     *
     * @return horizontal field of view in radians, or {@code NaN} if the camera is not defined by it.
     */
    public double getHorizontalFieldOfView() {
        return horizontalFieldOfView;
    }

    /**
     * Indicates whether this camera defines an aspect ratio.
     *
     * @return {@code true} if the camera is perspective and has an aspect ratio, {@code false} otherwise.
     */
    public boolean isAspectRatioAvailable() {
        return !Double.isNaN(aspectRatio);
    }

    /**
     * Gets the aspect ratio of a perspective camera.
     *
     * @return width divided by height, or {@code NaN} if it is not available or the camera is orthographic.
     */
    public double getAspectRatio() {
        return aspectRatio;
    }

    /**
     * Gets half of the width of the view volume of an orthographic camera.
     *
     * @return half width, or {@code NaN} if the camera is perspective.
     */
    public double getHalfWidth() {
        return halfWidth;
    }

    /**
     * Gets half of the height of the view volume of an orthographic camera.
     *
     * @return half height, or {@code NaN} if the camera is perspective.
     */
    public double getHalfHeight() {
        return halfHeight;
    }

    /**
     * Gets the distance to the near clipping plane.
     *
     * @return distance to the near clipping plane.
     */
    public double getNear() {
        return near;
    }

    /**
     * Gets the distance to the far clipping plane.
     *
     * @return distance to the far clipping plane, which is {@link Double#POSITIVE_INFINITY} for an infinite
     * perspective projection.
     */
    public double getFar() {
        return far;
    }

    /**
     * Computes the vertical field of view of a camera defined by its horizontal one.
     *
     * @param horizontalFieldOfView horizontal field of view in radians.
     * @param aspectRatio           width divided by height, possibly {@code NaN}.
     * @return vertical field of view in radians, or {@code NaN} if the aspect ratio is {@code NaN}.
     */
    private static double toVerticalFieldOfView(final double horizontalFieldOfView, final double aspectRatio) {
        return 2.0 * Math.atan(Math.tan(horizontalFieldOfView / 2.0) / aspectRatio);
    }

    /**
     * Checks the values common to all kinds of perspective camera. Conditions are written so that {@code NaN}
     * values are rejected.
     *
     * @param fieldOfView field of view that defines the camera, in radians.
     * @param description name of the field of view, used in the message of the exception.
     * @param near        distance to the near clipping plane.
     * @param far         distance to the far clipping plane.
     * @throws IllegalArgumentException if the field of view is not in (0, pi), near is not positive or far is not
     *                                  greater than near.
     */
    private static void checkPerspective(final double fieldOfView, final String description, final double near,
            final double far) {
        checkFieldOfView(fieldOfView, description);
        if (!(near > 0.0)) {
            throw new IllegalArgumentException("near of a perspective camera must be positive: " + near);
        }
        checkFarBeyondNear(near, far);
    }

    /**
     * Checks that a field of view is in (0, pi).
     *
     * @param fieldOfView field of view in radians.
     * @param description name of the field of view, used in the message of the exception.
     * @throws IllegalArgumentException if the field of view is not in (0, pi).
     */
    private static void checkFieldOfView(final double fieldOfView, final String description) {
        if (!(fieldOfView > 0.0 && fieldOfView < Math.PI)) {
            throw new IllegalArgumentException(description + " must be in (0, pi): " + fieldOfView);
        }
    }

    /**
     * Checks that a value is positive and finite.
     *
     * @param value       value to check.
     * @param description name of the value, used in the message of the exception.
     * @throws IllegalArgumentException if the value is not positive and finite.
     */
    private static void checkPositiveAndFinite(final double value, final String description) {
        if (!(value > 0.0 && Double.isFinite(value))) {
            throw new IllegalArgumentException(description + " must be positive and finite: " + value);
        }
    }

    /**
     * Checks that the far clipping plane is beyond the near one.
     *
     * @param near distance to the near clipping plane.
     * @param far  distance to the far clipping plane.
     * @throws IllegalArgumentException if far is not greater than near or any of them is {@code NaN}.
     */
    private static void checkFarBeyondNear(final double near, final double far) {
        if (!(far > near)) {
            throw new IllegalArgumentException("far must be greater than near: near " + near + ", far " + far);
        }
    }

    /**
     * Type of projection of a camera.
     */
    public enum Type {
        /**
         * Perspective projection, defined by a vertical or a horizontal field of view and an optional aspect ratio.
         */
        PERSPECTIVE,

        /**
         * Orthographic projection, defined by the half sizes of the view volume.
         */
        ORTHOGRAPHIC
    }
}
