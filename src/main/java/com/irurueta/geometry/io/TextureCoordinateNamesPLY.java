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
 * Names of the vertex properties of a PLY file that hold the texture coordinates. Readers recognise all of them, but
 * some programs only understand one pair.
 */
public enum TextureCoordinateNamesPLY {
    /**
     * Properties {@code u} and {@code v}.
     */
    U_V("u", "v"),

    /**
     * Properties {@code s} and {@code t}.
     */
    S_T("s", "t"),

    /**
     * Properties {@code texture_u} and {@code texture_v}.
     */
    TEXTURE_U_TEXTURE_V("texture_u", "texture_v");

    /**
     * Name of the property holding the horizontal texture coordinate.
     */
    private final String horizontalName;

    /**
     * Name of the property holding the vertical texture coordinate.
     */
    private final String verticalName;

    /**
     * Constructor.
     *
     * @param horizontalName name of the property holding the horizontal texture coordinate.
     * @param verticalName   name of the property holding the vertical texture coordinate.
     */
    TextureCoordinateNamesPLY(final String horizontalName, final String verticalName) {
        this.horizontalName = horizontalName;
        this.verticalName = verticalName;
    }

    /**
     * Gets the name of the property holding the horizontal texture coordinate.
     *
     * @return name of the horizontal coordinate property.
     */
    public String getHorizontalName() {
        return horizontalName;
    }

    /**
     * Gets the name of the property holding the vertical texture coordinate.
     *
     * @return name of the vertical coordinate property.
     */
    public String getVerticalName() {
        return verticalName;
    }
}
