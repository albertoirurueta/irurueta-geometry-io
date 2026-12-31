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
package com.irurueta.geometry.io.internal.core;

/**
 * Converts color components between sRGB and linear values with the sRGB transfer function. The methods run for
 * each vertex, so they do not allocate memory.
 */
public final class SRGBColors {

    /**
     * Maximum value of a Phong color component.
     */
    private static final float MAX_COLOR = 255.0f;

    /**
     * Last sRGB value of the linear segment of the sRGB transfer function.
     */
    private static final double SRGB_LINEAR_LIMIT = 0.04045;

    /**
     * Last linear value of the linear segment of the inverse sRGB transfer
     * function.
     */
    private static final double LINEAR_LIMIT = 0.0031308;

    /**
     * Slope of the linear segment of the sRGB transfer function.
     */
    private static final double SRGB_SLOPE = 12.92;

    /**
     * Scale of the power segment of the sRGB transfer function.
     */
    private static final double SRGB_SCALE = 1.055;

    /**
     * Offset of the power segment of the sRGB transfer function.
     */
    private static final double SRGB_OFFSET = 0.055;

    /**
     * Gamma of the power segment of the sRGB transfer function.
     */
    private static final double SRGB_GAMMA = 2.4;

    /**
     * Constructor to prevent instantiation.
     */
    private SRGBColors() {
    }

    /**
     * Converts a sRGB component from 0 to 255 into a linear value from 0 to 1.
     *
     * @param component sRGB component.
     * @return linear value.
     */
    public static float toLinear(final short component) {
        final double c = component / MAX_COLOR;
        return (float) linearFromUnit(c);
    }

    /**
     * Converts a sRGB value from 0 to 1 into a linear value from 0 to 1. It is used for colors that are not whole
     * components, such as those of animations.
     *
     * @param srgb sRGB value.
     * @return linear value.
     */
    public static double linearFromUnit(final double srgb) {
        return srgb <= SRGB_LINEAR_LIMIT ? srgb / SRGB_SLOPE
                : Math.pow((srgb + SRGB_OFFSET) / SRGB_SCALE, SRGB_GAMMA);
    }

    /**
     * Converts a linear value from 0 to 1 into a sRGB component from 0 to 255.
     *
     * @param linear linear value, clamped to the range 0 to 1.
     * @return sRGB component.
     */
    public static short toSrgb(final float linear) {
        final double l = Math.min(Math.max(linear, 0.0f), 1.0f);
        final var c = l <= LINEAR_LIMIT ? l * SRGB_SLOPE : SRGB_SCALE * Math.pow(l, 1.0 / SRGB_GAMMA) - SRGB_OFFSET;
        return (short) Math.round(c * MAX_COLOR);
    }
}
