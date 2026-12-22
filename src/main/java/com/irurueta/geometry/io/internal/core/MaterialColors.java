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

import com.irurueta.geometry.io.Material;

/**
 * Colors of a {@link Material} as they are stored by writers, with the components that are not available replaced by
 * their default value.
 */
public final class MaterialColors {

    /**
     * Constructor to prevent instantiation.
     */
    private MaterialColors() {
    }

    /**
     * Returns the base color to be stored by writers, with the components that are not available replaced by their
     * default value (1, as in glTF), so that a partly defined base color is not lost.
     *
     * @param material material holding the color.
     * @return red, green, blue and alpha, or null if no component is available.
     */
    public static float[] baseColorToWrite(final Material material) {
        if (!material.isBaseColorRedAvailable() && !material.isBaseColorGreenAvailable()
                && !material.isBaseColorBlueAvailable() && !material.isBaseColorAlphaAvailable()) {
            return null;
        }
        return new float[]{
                material.isBaseColorRedAvailable() ? material.getBaseColorRed() : 1.0f,
                material.isBaseColorGreenAvailable() ? material.getBaseColorGreen() : 1.0f,
                material.isBaseColorBlueAvailable() ? material.getBaseColorBlue() : 1.0f,
                material.isBaseColorAlphaAvailable() ? material.getBaseColorAlpha() : 1.0f
        };
    }

    /**
     * Returns the emissive color to be stored by writers, with the components that are not available replaced by
     * their default value (0, as in glTF), so that a partly defined emissive color is not lost.
     *
     * @param material material holding the color.
     * @return red, green and blue, or null if no component is available.
     */
    public static float[] emissiveColorToWrite(final Material material) {
        if (!material.isEmissiveColorRedAvailable() && !material.isEmissiveColorGreenAvailable()
                && !material.isEmissiveColorBlueAvailable()) {
            return null;
        }
        return new float[]{
                material.isEmissiveColorRedAvailable() ? material.getEmissiveColorRed() : 0.0f,
                material.isEmissiveColorGreenAvailable() ? material.getEmissiveColorGreen() : 0.0f,
                material.isEmissiveColorBlueAvailable() ? material.getEmissiveColorBlue() : 0.0f
        };
    }
}
