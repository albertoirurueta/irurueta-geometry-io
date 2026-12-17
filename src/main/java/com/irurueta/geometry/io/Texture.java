/*
 * Copyright (C) 2012 Alberto Irurueta Carro (alberto@irurueta.com)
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

import java.io.File;

/**
 * Contains data related to a texture.
 */
public class Texture {

    /**
     * Path to file containing texture image in any of the supported formats.
     */
    private final String fileName;

    /**
     * Reference to file actually containing the texture image.
     */
    private File file;

    /**
     * With of texture image expressed in pixels.
     */
    private int width;

    /**
     * Height of texture image expressed in pixels.
     */
    private int height;

    /**
     * Indicates if texture is valid or not. A texture will be considered to be
     * invalid when its image cannot be loaded because the file cannot be found,
     * it is corrupted or its format is not supported.
     */
    private boolean valid;

    /**
     * ID assigned to this texture. ID must be unique so that texture can be
     * uniquely identified.
     */
    private final int id;

    /**
     * Scale applied to the U texture coordinate. The sampled coordinate is
     * <code>offset + scale * uv</code>.
     */
    private float scaleU = 1.0f;

    /**
     * Scale applied to the V texture coordinate. The sampled coordinate is
     * <code>offset + scale * uv</code>.
     */
    private float scaleV = 1.0f;

    /**
     * Offset added to the U texture coordinate. The sampled coordinate is
     * <code>offset + scale * uv</code>.
     */
    private float offsetU;

    /**
     * Offset added to the V texture coordinate. The sampled coordinate is
     * <code>offset + scale * uv</code>.
     */
    private float offsetV;

    /**
     * Wrap mode along the U coordinate.
     */
    private TextureWrapMode wrapModeU = TextureWrapMode.REPEAT;

    /**
     * Wrap mode along the V coordinate.
     */
    private TextureWrapMode wrapModeV = TextureWrapMode.REPEAT;

    /**
     * Index of the set of texture coordinates (UV set) used by this texture.
     * Must be either 0 or 1.
     */
    private int textureCoordinatesSet;

    /**
     * Constructor.
     *
     * @param id id to be set for this texture.
     */
    public Texture(final int id) {
        fileName = "";
        this.id = id;
        file = null;
        width = height = -1;
        valid = false;
    }

    /**
     * Constructor.
     *
     * @param fileName path to file containing texture image in any of the
     *                 supported formats.
     * @param id       id to be set for this texture.
     */
    public Texture(final String fileName, final int id) {
        this.fileName = fileName;
        this.id = id;
        file = new File(fileName);
        width = height = -1;
        valid = false;
    }

    /**
     * Returns path to file containing texture image in any of the supported
     * formats.
     *
     * @return path to file containing texture image in any of the supported
     * formats.
     */
    public String getFileName() {
        return fileName;
    }

    /**
     * Indicates if file name has been provided or not.
     *
     * @return true if file names has been provided, false otherwise.
     */
    public boolean isFileNameAvailable() {
        return !fileName.isEmpty();
    }

    /**
     * Returns id assigned to this texture. ID must be unique so that texture
     * can be uniquely identified.
     *
     * @return id assigned to this texture.
     */
    public int getId() {
        return id;
    }

    /**
     * Returns reference to file actually containing the texture image.
     *
     * @return reference to file actually containing the texture image.
     */
    public File getFile() {
        return file;
    }

    /**
     * Sets file containing the texture image.
     *
     * @param file file containing the texture image.
     */
    public void setFile(final File file) {
        this.file = file;
    }

    /**
     * Indicates if file containing the texture image has already been provided.
     *
     * @return true if file containing the texture image is available, false
     * otherwise.
     */
    public boolean isFileAvailable() {
        return file != null;
    }

    /**
     * Returns texture image width expressed in pixels.
     *
     * @return texture image width expressed in pixels.
     */
    public int getWidth() {
        return width;
    }

    /**
     * Sets texture image width expressed in pixels.
     *
     * @param width texture image width to be set and expressed in pixels.
     */
    public void setWidth(final int width) {
        this.width = width;
    }

    /**
     * Indicates whether width has been provided (when its value is positive).
     *
     * @return true if width is available, false otherwise.
     */
    public boolean isWidthAvailable() {
        return width >= 0;
    }

    /**
     * Returns texture image height expressed in pixels.
     *
     * @return texture image height expressed in pixels.
     */
    public int getHeight() {
        return height;
    }

    /**
     * Sets texture image height expressed in pixels.
     *
     * @param height texture image height to be set and expressed in pixels.
     */
    public void setHeight(final int height) {
        this.height = height;
    }

    /**
     * Indicates whether height has been provided (when its value is positive).
     *
     * @return true if height is available, false otherwise.
     */
    public boolean isHeightAvailable() {
        return height >= 0;
    }

    /**
     * Indicates if texture is valid or not. A texture will be considered to be
     * invalid when its image cannot be loaded because the file cannot be found,
     * it is corrupted or its format is not supported.
     *
     * @return true if texture is valid, false otherwise.
     */
    public boolean isValid() {
        return valid;
    }

    /**
     * Specifies whether a texture is valid or not. A texture will be considered
     * to be invalid when its image cannot be loaded because the file cannot be
     * found, it is corrupted or its format is not supported.
     *
     * @param valid whether texture is to be set as valid or not.
     */
    public void setValid(final boolean valid) {
        this.valid = valid;
    }

    /**
     * Returns scale of the U texture coordinate. The sampled coordinate is <code>offset + scale * uv</code>.
     *
     * @return scale of the U texture coordinate.
     */
    public float getScaleU() {
        return scaleU;
    }

    /**
     * Sets scale of the U texture coordinate. The sampled coordinate is <code>offset + scale * uv</code>.
     *
     * @param scaleU scale of the U texture coordinate to be set.
     */
    public void setScaleU(final float scaleU) {
        this.scaleU = scaleU;
    }

    /**
     * Returns scale of the V texture coordinate. The sampled coordinate is <code>offset + scale * uv</code>.
     *
     * @return scale of the V texture coordinate.
     */
    public float getScaleV() {
        return scaleV;
    }

    /**
     * Sets scale of the V texture coordinate. The sampled coordinate is <code>offset + scale * uv</code>.
     *
     * @param scaleV scale of the V texture coordinate to be set.
     */
    public void setScaleV(final float scaleV) {
        this.scaleV = scaleV;
    }

    /**
     * Returns offset of the U texture coordinate. The sampled coordinate is <code>offset + scale * uv</code>.
     *
     * @return offset of the U texture coordinate.
     */
    public float getOffsetU() {
        return offsetU;
    }

    /**
     * Sets offset of the U texture coordinate. The sampled coordinate is <code>offset + scale * uv</code>.
     *
     * @param offsetU offset of the U texture coordinate to be set.
     */
    public void setOffsetU(final float offsetU) {
        this.offsetU = offsetU;
    }

    /**
     * Returns offset of the V texture coordinate. The sampled coordinate is <code>offset + scale * uv</code>.
     *
     * @return offset of the V texture coordinate.
     */
    public float getOffsetV() {
        return offsetV;
    }

    /**
     * Sets offset of the V texture coordinate. The sampled coordinate is <code>offset + scale * uv</code>.
     *
     * @param offsetV offset of the V texture coordinate to be set.
     */
    public void setOffsetV(final float offsetV) {
        this.offsetV = offsetV;
    }

    /**
     * Returns wrap mode along the U coordinate.
     *
     * @return wrap mode along the U coordinate (never null).
     */
    public TextureWrapMode getWrapModeU() {
        return wrapModeU;
    }

    /**
     * Sets wrap mode along the U coordinate.
     *
     * @param wrapModeU wrap mode to be set.
     * @throws IllegalArgumentException if provided value is null.
     */
    public void setWrapModeU(final TextureWrapMode wrapModeU) {
        if (wrapModeU == null) {
            throw new IllegalArgumentException("wrapModeU cannot be null");
        }
        this.wrapModeU = wrapModeU;
    }

    /**
     * Returns wrap mode along the V coordinate.
     *
     * @return wrap mode along the V coordinate (never null).
     */
    public TextureWrapMode getWrapModeV() {
        return wrapModeV;
    }

    /**
     * Sets wrap mode along the V coordinate.
     *
     * @param wrapModeV wrap mode to be set.
     * @throws IllegalArgumentException if provided value is null.
     */
    public void setWrapModeV(final TextureWrapMode wrapModeV) {
        if (wrapModeV == null) {
            throw new IllegalArgumentException("wrapModeV cannot be null");
        }
        this.wrapModeV = wrapModeV;
    }

    /**
     * Returns index of the set of texture coordinates (UV set) used by this
     * texture.
     *
     * @return index of the set of texture coordinates, either 0 (default) or 1.
     */
    public int getTextureCoordinatesSet() {
        return textureCoordinatesSet;
    }

    /**
     * Sets index of the set of texture coordinates (UV set) used by this
     * texture.
     *
     * @param textureCoordinatesSet index of the set of texture coordinates.
     * @throws IllegalArgumentException if value is neither 0 nor 1.
     */
    public void setTextureCoordinatesSet(final int textureCoordinatesSet) {
        if (textureCoordinatesSet != 0 && textureCoordinatesSet != 1) {
            throw new IllegalArgumentException("textureCoordinatesSet must be 0 or 1");
        }
        this.textureCoordinatesSet = textureCoordinatesSet;
    }

    /**
     * Indicates if sampling parameters have their default values: scale 1,
     * offset 0, repeat wrap modes and texture coordinates set 0.
     *
     * @return true if all sampling parameters have their default values, false
     * otherwise.
     */
    public boolean isSamplingDefault() {
        return scaleU == 1.0f && scaleV == 1.0f && offsetU == 0.0f && offsetV == 0.0f
                && wrapModeU == TextureWrapMode.REPEAT && wrapModeV == TextureWrapMode.REPEAT
                && textureCoordinatesSet == 0;
    }
}
