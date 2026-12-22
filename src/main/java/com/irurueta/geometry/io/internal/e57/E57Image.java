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
package com.irurueta.geometry.io.internal.e57;

import java.util.Map;

/**
 * Image of an E57 file (an element of {@code images2D}).
 * Arrays are kept by reference on purpose. Values that the file does not give are null (arrays) or 0 (numbers).
 * Image blobs (JPEG or PNG) are not decoded and not kept.
 *
 * @param name           name of the image.
 * @param guid           globally unique identifier of the image.
 * @param associatedGuid globally unique identifier of the scan associated to the image, or null.
 * @param rotation       quaternion {@code w, x, y, z} of the pose of the image, or null when there is no pose.
 * @param translation    translation {@code x, y, z} of the pose of the image, or null when there is no pose.
 * @param kind           kind of representation of the image, or null when the image has none that is known.
 * @param width          width of the image in pixels.
 * @param height         height of the image in pixels.
 * @param focalLength    focal length in metres (pinhole representation only).
 * @param pixelWidth     width of a pixel in metres (pinhole), or in radians or metres (spherical, cylindrical).
 * @param pixelHeight    height of a pixel in metres (pinhole), or in radians or metres (spherical, cylindrical).
 * @param principalPointX horizontal principal point in pixels (pinhole representation only).
 * @param principalPointY vertical principal point in pixels (pinhole and cylindrical representations).
 * @param rawValues      every numeric child of the representation, by name, as found in the file.
 */
public record E57Image(String name, String guid, String associatedGuid, double[] rotation, double[] translation,
                Kind kind, int width, int height, double focalLength, double pixelWidth, double pixelHeight,
                double principalPointX, double principalPointY, Map<String, Double> rawValues) {

    /**
     * Constructor.
     */
    public E57Image {
        rawValues = Map.copyOf(rawValues);
    }

    /**
     * Kind of representation of an image.
     */
    public enum Kind {

        /**
         * Pinhole camera model.
         */
        PINHOLE,

        /**
         * Spherical panorama.
         */
        SPHERICAL,

        /**
         * Cylindrical panorama.
         */
        CYLINDRICAL
    }
}
