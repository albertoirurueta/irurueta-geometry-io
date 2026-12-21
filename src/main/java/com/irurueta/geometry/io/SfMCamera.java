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

import com.irurueta.geometry.PinholeCameraIntrinsicParameters;
import com.irurueta.geometry.distortion.Distortion;

/**
 * Camera (image sensor and lens) of a structure-from-motion reconstruction, as stored by COLMAP, NVM, Bundler,
 * Meshroom or E57 files.
 * <p>
 * This class exists because {@code irurueta-geometry} has no record of an image sensor that keeps its size in pixels,
 * the name of the camera model of the source and the raw parameters of the file together with the intrinsic
 * parameters and the lens distortion. {@link PinholeCameraIntrinsicParameters} and {@link Distortion} are used
 * directly for the parts that {@code irurueta-geometry} can represent.
 * <p>
 * Conventions: intrinsic parameters are expressed in pixels, with the origin of the image at its top-left corner and
 * the y axis pointing down (the convention of COLMAP), and the distortion works on normalised coordinates, that is,
 * the coordinates of the pixel once the principal point is subtracted and the focal length is divided. A camera
 * whose model cannot be represented by {@code irurueta-geometry} has no intrinsic parameters and no distortion
 * ({@link #isRepresentable()} is {@code false}), and its parameters are kept as found in the file
 * ({@link #getRawParameters()}).
 * <p>
 * Instances keep the objects they are given by reference and are not meant to be modified.
 */
public final class SfMCamera {

    /**
     * Identifier of the camera, as found in the file.
     */
    private final long id;

    /**
     * Name of the camera model of the source format.
     */
    private final String modelName;

    /**
     * Width of the image in pixels, or 0 when unknown.
     */
    private final int width;

    /**
     * Height of the image in pixels, or 0 when unknown.
     */
    private final int height;

    /**
     * Intrinsic parameters, or null when the model is not representable.
     */
    private final PinholeCameraIntrinsicParameters intrinsics;

    /**
     * Lens distortion, or null when there is none or it is not representable.
     */
    private final Distortion distortion;

    /**
     * Parameters as found in the file.
     */
    private final double[] rawParameters;

    /**
     * Constructor.
     *
     * @param id            identifier of the camera.
     * @param modelName     name of the camera model of the source format.
     * @param width         width of the image in pixels, 0 when unknown.
     * @param height        height of the image in pixels, 0 when unknown.
     * @param intrinsics    intrinsic parameters in pixels, or null when the model is not representable.
     * @param distortion    lens distortion in normalised coordinates, or null when there is none or it is not
     *                      representable.
     * @param rawParameters parameters as found in the file, empty when the format has no such list.
     * @throws IllegalArgumentException if the model name or the raw parameters are null, or a size is negative.
     */
    public SfMCamera(final long id, final String modelName, final int width, final int height,
                     final PinholeCameraIntrinsicParameters intrinsics, final Distortion distortion,
                     final double[] rawParameters) {
        if (modelName == null) {
            throw new IllegalArgumentException("modelName must not be null");
        }
        if (rawParameters == null) {
            throw new IllegalArgumentException("rawParameters must not be null");
        }
        if (width < 0 || height < 0) {
            throw new IllegalArgumentException("width and height must not be negative");
        }
        this.id = id;
        this.modelName = modelName;
        this.width = width;
        this.height = height;
        this.intrinsics = intrinsics;
        this.distortion = distortion;
        this.rawParameters = rawParameters;
    }

    /**
     * Gets the identifier of the camera.
     *
     * @return identifier.
     */
    public long getId() {
        return id;
    }

    /**
     * Gets the name of the camera model of the source format, such as {@code PINHOLE} or {@code OPENCV}.
     *
     * @return model name.
     */
    public String getModelName() {
        return modelName;
    }

    /**
     * Gets the width of the image.
     *
     * @return width in pixels, 0 when unknown.
     */
    public int getWidth() {
        return width;
    }

    /**
     * Gets the height of the image.
     *
     * @return height in pixels, 0 when unknown.
     */
    public int getHeight() {
        return height;
    }

    /**
     * Gets the intrinsic parameters.
     *
     * @return intrinsic parameters in pixels, or null when the model is not representable.
     */
    public PinholeCameraIntrinsicParameters getIntrinsics() {
        return intrinsics;
    }

    /**
     * Gets the lens distortion.
     *
     * @return distortion, or null when there is none or it is not representable.
     */
    public Distortion getDistortion() {
        return distortion;
    }

    /**
     * Gets the parameters as found in the file.
     *
     * @return raw parameters, kept by reference.
     */
    public double[] getRawParameters() {
        return rawParameters;
    }

    /**
     * Indicates whether the camera model is represented by {@code irurueta-geometry} types.
     *
     * @return true if {@link #getIntrinsics()} is not null.
     */
    public boolean isRepresentable() {
        return intrinsics != null;
    }
}
