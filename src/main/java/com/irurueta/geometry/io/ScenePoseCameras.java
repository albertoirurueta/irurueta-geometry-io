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

import com.irurueta.geometry.GeometryInterpolator;
import com.irurueta.geometry.Transform4x4;
import java.util.Arrays;

/**
 * State of the cameras of a {@link ScenePose}, and the view and projection matrices that result from it.
 * <p>
 * All arrays are created by the constructor, and no other method allocates memory, except to report an error.
 * Matrices are column-major, depth goes from -1 to 1 and angles are in radians.
 * <p>
 * Matrices, quaternions and vectors are primitive arrays computed with {@code Transform4x4} of irurueta-geometry,
 * instead of {@code Matrix} of irurueta-algebra or {@code Quaternion} instances, for the reason given in
 * {@link ScenePose}: they are evaluated for every drawn frame without creating objects.
 */
final class ScenePoseCameras {

    /**
     * Number of parameters stored for each camera: field of view, aspect ratio, half width, half height, near and
     * far.
     */
    private static final int PARAMETERS = 6;

    /**
     * Position of the field of view in the parameters of a camera: the horizontal one of a horizontal camera and the
     * vertical one of the others.
     */
    private static final int FIELD_OF_VIEW = 0;

    /**
     * Position of the aspect ratio in the parameters of a camera.
     */
    private static final int ASPECT_RATIO = 1;

    /**
     * Position of the half width in the parameters of a camera.
     */
    private static final int HALF_WIDTH = 2;

    /**
     * Position of the half height in the parameters of a camera.
     */
    private static final int HALF_HEIGHT = 3;

    /**
     * Position of the near distance in the parameters of a camera.
     */
    private static final int NEAR = 4;

    /**
     * Position of the far distance in the parameters of a camera.
     */
    private static final int FAR = 5;

    /**
     * Position of the translation in a matrix in column-major order.
     */
    private static final int TRANSLATION_OFFSET = 12;

    /**
     * Scene of the cameras.
     */
    private final Scene scene;

    /**
     * Parameters of all the cameras, {@link #PARAMETERS} values per camera. Values that a camera does not have are
     * {@code NaN}.
     */
    private final double[] parameters;

    /**
     * Scratch array with the translation of a node.
     */
    private final double[] translation = new double[Transform4x4.VECTOR_LENGTH];

    /**
     * Scratch array with the rotation quaternion of a node.
     */
    private final double[] rotation = new double[ScenePose.QUATERNION_LENGTH];

    /**
     * Scratch array with the scale of a node.
     */
    private final double[] scale = new double[Transform4x4.VECTOR_LENGTH];

    /**
     * Scale of the rigid part of a node, which is 1 in every axis.
     */
    private final double[] unitScale = {1.0, 1.0, 1.0};

    /**
     * Scratch array where the view matrix is computed before rounding it.
     */
    private final double[] matrix = new double[Transform4x4.MATRIX_LENGTH];

    /**
     * Scratch array with a global matrix rounded to {@code float}.
     */
    private final float[] roundedMatrix = new float[Transform4x4.MATRIX_LENGTH];

    /**
     * Scratch array with the translation of a matrix rounded to {@code float}.
     */
    private final float[] roundedTranslation = new float[Transform4x4.VECTOR_LENGTH];

    /**
     * Scratch array with the rotation of a matrix rounded to {@code float}.
     */
    private final float[] roundedRotation = new float[ScenePose.QUATERNION_LENGTH];

    /**
     * Scratch array with the scale of a matrix rounded to {@code float}.
     */
    private final float[] roundedScale = new float[Transform4x4.VECTOR_LENGTH];

    /**
     * Creates the rest state of the cameras of a scene.
     *
     * @param scene scene of the cameras.
     * @throws ArithmeticException if the scene has so many cameras that their parameters do not fit in an array.
     */
    ScenePoseCameras(final Scene scene) {
        this.scene = scene;
        parameters = new double[Math.multiplyExact(scene.getCameras().size(), PARAMETERS)];
    }

    /**
     * Restores the parameters that the cameras have in the scene.
     */
    void reset() {
        final var cameras = scene.getCameras();
        for (var i = 0; i < cameras.size(); i++) {
            final var camera = cameras.get(i);
            final var position = i * PARAMETERS;
            parameters[position + FIELD_OF_VIEW] = camera.isHorizontal()
                    ? camera.getHorizontalFieldOfView() : camera.getVerticalFieldOfView();
            parameters[position + ASPECT_RATIO] = camera.getAspectRatio();
            parameters[position + HALF_WIDTH] = camera.getHalfWidth();
            parameters[position + HALF_HEIGHT] = camera.getHalfHeight();
            parameters[position + NEAR] = camera.getNear();
            parameters[position + FAR] = camera.getFar();
        }
    }

    /**
     * Sets a parameter of a camera.
     *
     * @param camera   index of the camera.
     * @param property property of the camera.
     * @param value    new value.
     * @throws IllegalArgumentException if there is no camera with the given index, the camera does not have the
     *                                  property or the value is {@code NaN}.
     */
    void set(final int camera, final AnimationChannel.Property property, final double value) {
        final var position = position(camera, property);
        if (Double.isNaN(value)) {
            throw new IllegalArgumentException("value must not be NaN");
        }
        parameters[position] = value;
    }

    /**
     * Gets a parameter of a camera.
     *
     * @param camera   index of the camera.
     * @param property property of the camera.
     * @return value of the parameter.
     * @throws IllegalArgumentException if there is no camera with the given index or the camera does not have the
     *                                  property.
     */
    double get(final int camera, final AnimationChannel.Property property) {
        return parameters[position(camera, property)];
    }

    /**
     * Writes the projection matrix of a camera with its own aspect ratio.
     *
     * @param camera index of the camera.
     * @param result array where the 16 values are stored.
     * @param offset position of the matrix in the array.
     * @return true if the projection exists, false if zeros were written.
     * @throws IllegalArgumentException if there is no camera with the given index, the array is null or the matrix
     *                                  does not fit in it.
     */
    boolean writeProjection(final int camera, final float[] result, final int offset) {
        final var sceneCamera = checkCamera(camera);
        ScenePose.checkResult(result, offset, Transform4x4.MATRIX_LENGTH);
        final var position = camera * PARAMETERS;
        if (sceneCamera.getType() == SceneCamera.Type.PERSPECTIVE) {
            final var aspectRatio = parameters[position + ASPECT_RATIO];
            final var fieldOfView = sceneCamera.isHorizontal()
                    ? toVerticalFieldOfView(position, aspectRatio) : parameters[position + FIELD_OF_VIEW];
            return writePerspective(position, fieldOfView, aspectRatio, result, offset);
        }
        return writeOrthographic(position, parameters[position + HALF_WIDTH], result, offset);
    }

    /**
     * Writes the projection matrix of a camera for the aspect ratio of a viewport.
     *
     * @param camera      index of the camera.
     * @param aspectRatio width divided by height of the viewport.
     * @param result      array where the 16 values are stored.
     * @param offset      position of the matrix in the array.
     * @return true if the projection exists, false if zeros were written.
     * @throws IllegalArgumentException if there is no camera with the given index, the aspect ratio is not positive
     *                                  and finite, the array is null or the matrix does not fit in it.
     */
    boolean writeProjection(final int camera, final double aspectRatio, final float[] result, final int offset) {
        final var sceneCamera = checkCamera(camera);
        if (!isPositiveAndFinite(aspectRatio)) {
            throw new IllegalArgumentException("aspect ratio must be positive and finite: " + aspectRatio);
        }
        ScenePose.checkResult(result, offset, Transform4x4.MATRIX_LENGTH);
        final var position = camera * PARAMETERS;
        if (sceneCamera.getType() == SceneCamera.Type.PERSPECTIVE) {
            var fieldOfView = parameters[position + FIELD_OF_VIEW];
            if (sceneCamera.isHorizontal()) {
                // the camera keeps its vertical field of view if it has an aspect ratio of its own
                final var ownAspectRatio = parameters[position + ASPECT_RATIO];
                fieldOfView = toVerticalFieldOfView(position,
                        Double.isNaN(ownAspectRatio) ? aspectRatio : ownAspectRatio);
            }
            return writePerspective(position, fieldOfView, aspectRatio, result, offset);
        }
        return writeOrthographic(position, parameters[position + HALF_HEIGHT] * aspectRatio, result, offset);
    }

    /**
     * Writes the view matrix of a node: the inverse of the translation and rotation of its global matrix.
     * <p>
     * A matrix that does not have them with the precision of {@code double} values, as happens when a node was
     * defined with a matrix of {@code float} values, is decomposed with the precision of {@code float} values.
     *
     * @param globalMatrices global matrices of the nodes, which must be up to date.
     * @param position       position of the global matrix of the node.
     * @param result         array where the 16 values are stored, where the range fits.
     * @param offset         position of the matrix in the array.
     * @return true if the view matrix exists, false if zeros were written.
     */
    boolean writeView(final double[] globalMatrices, final int position, final float[] result, final int offset) {
        // a matrix that mirrors gets a negative scale in X, and has no rigid part
        if (decompose(globalMatrices, position) && scale[0] > 0.0) {
            Transform4x4.compose(translation, 0, rotation, 0, unitScale, 0, matrix, 0);
            if (Transform4x4.invert(matrix, 0, matrix, 0)) {
                for (var i = 0; i < Transform4x4.MATRIX_LENGTH; i++) {
                    result[offset + i] = (float) matrix[i];
                }
                return true;
            }
        }
        Arrays.fill(result, offset, offset + Transform4x4.MATRIX_LENGTH, 0.0f);
        return false;
    }

    /**
     * Makes these parameters the blend of those of two poses, which can include this one. A parameter that is not
     * finite in any of them comes from the nearest one.
     *
     * @param a      cameras obtained with a factor of 0.
     * @param b      cameras obtained with a factor of 1.
     * @param factor blending factor, between 0 and 1.
     */
    void blend(final ScenePoseCameras a, final ScenePoseCameras b, final double factor) {
        final var nearest = factor < ScenePose.NEAREST_THRESHOLD ? a : b;
        for (var i = 0; i < parameters.length; i++) {
            if (factor > 0.0 && factor < 1.0 && Double.isFinite(a.parameters[i])
                    && Double.isFinite(b.parameters[i])) {
                GeometryInterpolator.interpolate(a.parameters, i, b.parameters, i, 1, factor, parameters, i);
            } else {
                parameters[i] = nearest.parameters[i];
            }
        }
    }

    /**
     * Decomposes a global matrix into {@link #translation}, {@link #rotation} and {@link #scale}.
     *
     * @param globalMatrices global matrices of the nodes.
     * @param position       position of the matrix.
     * @return true if the matrix could be decomposed.
     */
    private boolean decompose(final double[] globalMatrices, final int position) {
        if (Transform4x4.decompose(globalMatrices, position, translation, 0, rotation, 0, scale, 0)) {
            return true;
        }
        for (var i = 0; i < Transform4x4.MATRIX_LENGTH; i++) {
            roundedMatrix[i] = (float) globalMatrices[position + i];
        }
        if (!Transform4x4.decompose(roundedMatrix, 0, roundedTranslation, 0, roundedRotation, 0, roundedScale, 0)) {
            return false;
        }
        // the translation keeps the precision of the global matrix
        System.arraycopy(globalMatrices, position + TRANSLATION_OFFSET,
                translation, 0, Transform4x4.VECTOR_LENGTH);
        for (var i = 0; i < ScenePose.QUATERNION_LENGTH; i++) {
            rotation[i] = roundedRotation[i];
        }
        scale[0] = roundedScale[0];
        return true;
    }

    /**
     * Gets the vertical field of view of a horizontal camera.
     *
     * @param position    position of the parameters of the camera.
     * @param aspectRatio width divided by height that relates both fields of view.
     * @return the vertical field of view, or {@code NaN} if the horizontal field of view or the aspect ratio are not
     * valid.
     */
    private double toVerticalFieldOfView(final int position, final double aspectRatio) {
        final var horizontal = parameters[position + FIELD_OF_VIEW];
        // the tangent of a value out of range could give a valid vertical field of view
        if (horizontal > 0.0 && horizontal < Math.PI && isPositiveAndFinite(aspectRatio)) {
            return 2.0 * Math.atan(Math.tan(horizontal / 2.0) / aspectRatio);
        }
        return Double.NaN;
    }

    /**
     * Writes a perspective projection, or zeros if the values do not define one.
     *
     * @param position    position of the parameters of the camera.
     * @param fieldOfView vertical field of view.
     * @param aspectRatio width divided by height.
     * @param result      array where the 16 values are stored.
     * @param offset      position of the matrix in the array.
     * @return true if the projection exists.
     */
    private boolean writePerspective(final int position, final double fieldOfView, final double aspectRatio,
                                     final float[] result, final int offset) {
        final var near = parameters[position + NEAR];
        final var far = parameters[position + FAR];
        // the conditions of Transform4x4, checked first so that no exception is created
        if (fieldOfView > 0.0 && fieldOfView < Math.PI && isPositiveAndFinite(aspectRatio) && near > 0.0
                && far > near) {
            Transform4x4.perspective(fieldOfView, aspectRatio, near, far, result, offset);
            return true;
        }
        Arrays.fill(result, offset, offset + Transform4x4.MATRIX_LENGTH, 0.0f);
        return false;
    }

    /**
     * Writes an orthographic projection, or zeros if the values do not define one.
     *
     * @param position  position of the parameters of the camera.
     * @param halfWidth half of the width of the view volume.
     * @param result    array where the 16 values are stored.
     * @param offset    position of the matrix in the array.
     * @return true if the projection exists.
     */
    private boolean writeOrthographic(final int position, final double halfWidth, final float[] result,
                                      final int offset) {
        final var halfHeight = parameters[position + HALF_HEIGHT];
        final var near = parameters[position + NEAR];
        final var far = parameters[position + FAR];
        // the conditions of Transform4x4, checked first so that no exception is created
        if (isPositiveAndFinite(halfWidth) && isPositiveAndFinite(halfHeight) && Double.isFinite(near)
                && Double.isFinite(far) && far > near) {
            Transform4x4.orthographic(halfWidth, halfHeight, near, far, result, offset);
            return true;
        }
        Arrays.fill(result, offset, offset + Transform4x4.MATRIX_LENGTH, 0.0f);
        return false;
    }

    /**
     * Checks that there is a camera with an index.
     *
     * @param camera index of the camera.
     * @return the camera.
     * @throws IllegalArgumentException if there is no camera with the given index.
     */
    private SceneCamera checkCamera(final int camera) {
        final var cameras = scene.getCameras();
        if (camera < 0 || camera >= cameras.size()) {
            throw new IllegalArgumentException("there is no camera with index " + camera);
        }
        return cameras.get(camera);
    }

    /**
     * Gets the position of a parameter of a camera.
     *
     * @param camera   index of the camera.
     * @param property property of the camera.
     * @return position in {@link #parameters}.
     * @throws IllegalArgumentException if there is no camera with the given index or the camera does not have the
     *                                  property.
     */
    private int position(final int camera, final AnimationChannel.Property property) {
        final var sceneCamera = checkCamera(camera);
        if (property == null) {
            throw new IllegalArgumentException("property must not be null");
        }
        final var parameter = switch (property) {
            case VERTICAL_FIELD_OF_VIEW, HORIZONTAL_FIELD_OF_VIEW -> FIELD_OF_VIEW;
            case ASPECT_RATIO -> ASPECT_RATIO;
            case HALF_WIDTH -> HALF_WIDTH;
            case HALF_HEIGHT -> HALF_HEIGHT;
            case NEAR -> NEAR;
            case FAR -> FAR;
            default -> throw new IllegalArgumentException(property + " is not a property of cameras");
        };
        if (!Scene.hasProperty(sceneCamera, property)) {
            throw new IllegalArgumentException("the camera " + camera + " does not have the property " + property);
        }
        return camera * PARAMETERS + parameter;
    }

    /**
     * Indicates whether a value is positive and finite.
     *
     * @param value value to check.
     * @return true if it is.
     */
    private static boolean isPositiveAndFinite(final double value) {
        return value > 0.0 && Double.isFinite(value);
    }
}
