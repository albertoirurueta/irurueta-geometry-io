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

/**
 * Structure containing parameters defining a material, such as color, texture,
 * etc.
 */
public class Material {

    /**
     * Material ID.
     * This value is generated automatically when loading a 3D file, and it is
     * intended to uniquely identify a material.
     */
    private int id;

    /**
     * Ambient red color component value. If defined, must be between 0 and 255
     * (both included).
     */
    private short ambientRedColor = -1;

    /**
     * Ambient green color component value. If defined, must be between 0 and
     * 255 (both included).
     */
    private short ambientGreenColor = -1;

    /**
     * Ambient blue color component value. If defined, must be between 0 and 255
     * (both included).
     */
    private short ambientBlueColor = -1;

    /**
     * Diffuse red color component value. If defined, must be between 0 and 255
     * (both included).
     */
    private short diffuseRedColor = -1;

    /**
     * Diffuse green color component value. If defined, must be between 0 and
     * 255 (both included).
     */
    private short diffuseGreenColor = -1;

    /**
     * Diffuse blue color component value. If defined, must be between 0 and 255
     * (both included).
     */
    private short diffuseBlueColor = -1;

    /**
     * Specular red color component value. If defined, must be between 0 and 255
     * (both included).
     */
    private short specularRedColor = -1;

    /**
     * Specular green color component value. If defined, must be between 0 and
     * 255 (both included).
     */
    private short specularGreenColor = -1;

    /**
     * Specular blue color component value. If defined, must be between 0 and
     * 255 (both included).
     */
    private short specularBlueColor = -1;


    /**
     * Specular coefficient that determines how much shininess the material has.
     */
    private float specularCoefficient;

    /**
     * Indicates if specular coefficient is available or not.
     */
    private boolean specularCoefficientAvailable;

    /**
     * Ambient texture.
     */
    private Texture ambientTextureMap;

    /**
     * Diffuse texture.
     */
    private Texture diffuseTextureMap;

    /**
     * Specular texture.
     */
    private Texture specularTextureMap;

    /**
     * Alpha texture.
     */
    private Texture alphaTextureMap;

    /**
     * Bump texture.
     */
    private Texture bumpTextureMap;

    /**
     * Transparency value. If defined, must be a value between 0 and 100 (both
     * included).
     */
    private short transparency = -1;

    /**
     * Illumination of this material.
     */
    private Illumination illumination;

    /**
     * base color red component value. Linear value between 0 and 1 (both included). Negative if not available.
     */
    private float baseColorRed = -1.0f;

    /**
     * base color green component value. Linear value between 0 and 1 (both included). Negative if not available.
     */
    private float baseColorGreen = -1.0f;

    /**
     * base color blue component value. Linear value between 0 and 1 (both included). Negative if not available.
     */
    private float baseColorBlue = -1.0f;

    /**
     * base color alpha component value. Linear value between 0 and 1 (both included). Negative if not available.
     */
    private float baseColorAlpha = -1.0f;

    /**
     * metallic factor value. Linear value between 0 (dielectric) and 1 (metal). Negative if not available.
     */
    private float metallicFactor = -1.0f;

    /**
     * roughness factor value. Linear value between 0 (smooth) and 1 (rough). Negative if not available.
     */
    private float roughnessFactor = -1.0f;

    /**
     * alpha cutoff value. Linear value between 0 and 1, used when the alpha mode is mask. Negative if not available.
     */
    private float alphaCutoff = -1.0f;

    /**
     * emissive color red component value. Linear value, which can be greater than 1. Negative if not available.
     */
    private float emissiveColorRed = -1.0f;

    /**
     * emissive color green component value. Linear value, which can be greater than 1. Negative if not available.
     */
    private float emissiveColorGreen = -1.0f;

    /**
     * emissive color blue component value. Linear value, which can be greater than 1. Negative if not available.
     */
    private float emissiveColorBlue = -1.0f;

    /**
     * Alpha mode. Null if not available.
     */
    private AlphaMode alphaMode;

    /**
     * Indicates whether both faces of the surface must be rendered.
     */
    private boolean doubleSided;

    /**
     * Base color texture.
     */
    private Texture baseColorTextureMap;

    /**
     * Metallic texture.
     */
    private Texture metallicTextureMap;

    /**
     * Roughness texture.
     */
    private Texture roughnessTextureMap;

    /**
     * Emissive texture.
     */
    private Texture emissiveTextureMap;

    /**
     * Normal texture.
     */
    private Texture normalTextureMap;

    /**
     * Occlusion texture.
     */
    private Texture occlusionTextureMap;

    /**
     * Returns id of material.
     * This value is generated automatically when loading a 3D file, and it is
     * intended to uniquely identify a material
     *
     * @return id of material.
     */
    public int getId() {
        return id;
    }

    /**
     * Sets id of material.
     * This value must be generated when loading a 3D file, and it is intended
     * to uniquely identify a material.
     *
     * @param id id of material to be set.
     */
    public void setId(final int id) {
        this.id = id;
    }

    /**
     * Returns ambient red color component value. If defined, must be between 0
     * and 255 (both included).
     *
     * @return ambient red color component value.
     */
    public short getAmbientRedColor() {
        return ambientRedColor;
    }

    /**
     * Sets ambient red color component value. If defined, must be between 0 and
     * 255 (both included).
     *
     * @param ambientRedColor ambient red color component value to be set.
     */
    public void setAmbientRedColor(final short ambientRedColor) {
        this.ambientRedColor = ambientRedColor;
    }

    /**
     * Indicates if ambient red color component value is available.
     * Returns true if ambient red color is not negative.
     *
     * @return true if ambient red color is not negative.
     */
    public boolean isAmbientRedColorAvailable() {
        return ambientRedColor >= 0;
    }

    /**
     * Returns ambient green color component value. If defined, must be between
     * 0 and 255 (both included).
     *
     * @return ambient green color component value.
     */
    public short getAmbientGreenColor() {
        return ambientGreenColor;
    }

    /**
     * Sets ambient green color component value. If defined, must be between 0
     * and 255 (both included).
     *
     * @param ambientGreenColor ambient green color component value to be set.
     */
    public void setAmbientGreenColor(final short ambientGreenColor) {
        this.ambientGreenColor = ambientGreenColor;
    }

    /**
     * Indicates if ambient green color component value is available.
     * Returns true if ambient green color is not negative.
     *
     * @return true if ambient green color is not negative.
     */
    public boolean isAmbientGreenColorAvailable() {
        return ambientGreenColor >= 0;
    }

    /**
     * Returns ambient blue color component value. If defined, must be between
     * 0 and 255 (both included).
     *
     * @return ambient blue color component value.
     */
    public short getAmbientBlueColor() {
        return ambientBlueColor;
    }

    /**
     * Sets ambient blue color component value. If defined, must be between 0
     * and 255 (both included).
     *
     * @param ambientBlueColor ambient blue color component value to be set.
     */
    public void setAmbientBlueColor(final short ambientBlueColor) {
        this.ambientBlueColor = ambientBlueColor;
    }

    /**
     * Indicates if ambient blue color component value is available.
     * Returns true if ambient blue color is not negative.
     *
     * @return true if ambient blue color is not negative.
     */
    public boolean isAmbientBlueColorAvailable() {
        return ambientBlueColor >= 0;
    }

    /**
     * Sets all color components of ambient color.
     * Ambient color usually refers to the color of the light that gives a
     * certain tonality to all the objects of a scene.
     *
     * @param red   ambient red color component to be set. If defined, must be
     *              between 0 and 255 (both included).
     * @param green ambient green color component to be set. If defined, must be
     *              between 0 and 255 (both included).
     * @param blue  ambient blue color component to be set. If defined, must be
     *              between 0 and 255 (both included).
     */
    public void setAmbientColor(final short red, final short green, final short blue) {
        ambientRedColor = red;
        ambientGreenColor = green;
        ambientBlueColor = blue;
    }

    /**
     * Indicates if ambient color has been defined.
     *
     * @return true if all components of ambient color have been defined (are
     * not negative).
     */
    public boolean isAmbientColorAvailable() {
        return ambientRedColor >= 0 && ambientGreenColor >= 0 && ambientBlueColor >= 0;
    }

    /**
     * Returns diffuse red color component value. If defined, must be between 0
     * and 255 (both included).
     *
     * @return diffuse red color component value.
     */
    public short getDiffuseRedColor() {
        return diffuseRedColor;
    }

    /**
     * Sets diffuse red color component value. If defined, must be between 0 and
     * 255 (both included).
     *
     * @param diffuseRedColor diffuse red color component value to be set.
     */
    public void setDiffuseRedColor(final short diffuseRedColor) {
        this.diffuseRedColor = diffuseRedColor;
    }

    /**
     * Indicates if diffuse red color component value is available.
     * Returns true if diffuse red color is not negative.
     *
     * @return true if diffuse red color is not negative.
     */
    public boolean isDiffuseRedColorAvailable() {
        return diffuseRedColor >= 0;
    }

    /**
     * Returns diffuse green color component value. If defined, must be between
     * 0 and 255 (both included).
     *
     * @return diffuse green color component value.
     */
    public short getDiffuseGreenColor() {
        return diffuseGreenColor;
    }

    /**
     * Sets diffuse green color component value. If defined, must be between 0
     * and 255 (both included).
     *
     * @param diffuseGreenColor diffuse green color component value to be set.
     */
    public void setDiffuseGreenColor(final short diffuseGreenColor) {
        this.diffuseGreenColor = diffuseGreenColor;
    }

    /**
     * Indicates if diffuse green color component value is available.
     * Returns true if diffuse green color is not negative.
     *
     * @return true if diffuse green color is not negative.
     */
    public boolean isDiffuseGreenColorAvailable() {
        return diffuseGreenColor >= 0;
    }

    /**
     * Returns diffuse blue color component value. If defined, must be between
     * 0 and 255 (both included).
     *
     * @return diffuse blue color component value.
     */
    public short getDiffuseBlueColor() {
        return diffuseBlueColor;
    }

    /**
     * Sets diffuse blue color component value. If defined, must be between 0
     * and 255 (both included).
     *
     * @param diffuseBlueColor diffuse blue color component value to be set.
     */
    public void setDiffuseBlueColor(final short diffuseBlueColor) {
        this.diffuseBlueColor = diffuseBlueColor;
    }

    /**
     * Indicates if diffuse blue color component value is available.
     * Returns true if diffuse blue color is not negative.
     *
     * @return true if diffuse blue color is not negative.
     */
    public boolean isDiffuseBlueColorAvailable() {
        return diffuseBlueColor >= 0;
    }

    /**
     * Sets all color components of diffuse color.
     * Diffuse color usually refers to the surface color of a given object
     * without accounting for highlights or shininess.
     *
     * @param red   diffuse red color component to be set. If defined, must be
     *              between 0 and 255 (both included).
     * @param green diffuse green color component to be set. If defined, must be
     *              between 0 and 255 (both included).
     * @param blue  diffuse blue color component to be set. If defined, must be
     *              between 0 and 255 (both included).
     */
    public void setDiffuseColor(final short red, final short green, final short blue) {
        diffuseRedColor = red;
        diffuseGreenColor = green;
        diffuseBlueColor = blue;
    }

    /**
     * Indicates if diffuse color has been defined.
     *
     * @return true if all components of diffuse color have been defined (are
     * not negative).
     */
    public boolean isDiffuseColorAvailable() {
        return diffuseRedColor >= 0 && diffuseGreenColor >= 0 && diffuseBlueColor >= 0;
    }

    /**
     * Returns specular red color component value. If defined, must be between 0
     * and 255 (both included).
     *
     * @return specular red color component value.
     */
    public short getSpecularRedColor() {
        return specularRedColor;
    }

    /**
     * Sets specular red color component value. If defined, must be between 0
     * and 255 (both included).
     *
     * @param specularRedColor specular red color component value to be set.
     */
    public void setSpecularRedColor(final short specularRedColor) {
        this.specularRedColor = specularRedColor;
    }

    /**
     * Indicates if specular red color component value is available.
     * Returns true if specular red color is not negative.
     *
     * @return true if specular red color is not negative.
     */
    public boolean isSpecularRedColorAvailable() {
        return specularRedColor >= 0;
    }

    /**
     * Returns specular green color component value. If defined, must be between
     * 0 and 255 (both included).
     *
     * @return specular green color component value.
     */
    public short getSpecularGreenColor() {
        return specularGreenColor;
    }

    /**
     * Sets specular green color component value. If defined, must be between 0
     * and 255 (both included).
     *
     * @param specularGreenColor specular green color component value to be set.
     */
    public void setSpecularGreenColor(final short specularGreenColor) {
        this.specularGreenColor = specularGreenColor;
    }

    /**
     * Indicates if specular green color component value is available.
     * Returns true if specular green color is not negative.
     *
     * @return true if specular green color is not negative.
     */
    public boolean isSpecularGreenColorAvailable() {
        return specularGreenColor >= 0;
    }

    /**
     * Returns specular blue color component value. If defined, must be between
     * 0 and 255 (both included).
     *
     * @return specular blue color component value.
     */
    public short getSpecularBlueColor() {
        return specularBlueColor;
    }

    /**
     * Sets specular blue color component value. If defined, must be between 0
     * and 255 (both included).
     *
     * @param specularBlueColor specular blue color component value to be set.
     */
    public void setSpecularBlueColor(final short specularBlueColor) {
        this.specularBlueColor = specularBlueColor;
    }

    /**
     * Indicates if specular blue color component value is available.
     * Returns true if specular blue color is not negative.
     *
     * @return true if specular blue color is not negative.
     */
    public boolean isSpecularBlueColorAvailable() {
        return specularBlueColor >= 0;
    }

    /**
     * Sets all color components of specular color.
     * Specular color usually refers to the color of the highlights on an object
     * surface when it shines because of the light.
     *
     * @param red   specular red color component to be set. If defined, must be
     *              between 0 and 255 (both included).
     * @param green specular green color component to be set. If defined, must
     *              be between 0 and 255 (both included).
     * @param blue  specular blue color component to be set. If defined, must be
     *              between 0 and 255 (both included).
     */
    public void setSpecularColor(final short red, final short green, final short blue) {
        specularRedColor = red;
        specularGreenColor = green;
        specularBlueColor = blue;
    }

    /**
     * Indicates if specular color has been defined.
     *
     * @return true if all components of specular color have been defined (are
     * not negative).
     */
    public boolean isSpecularColorAvailable() {
        return specularRedColor >= 0 && specularGreenColor >= 0 && specularBlueColor >= 0;
    }

    /**
     * Returns specular coefficient. This indicates the amount of shininess of
     * an object.
     *
     * @return specular coefficient.
     */
    public float getSpecularCoefficient() {
        return specularCoefficient;
    }

    /**
     * Sets specular coefficient. This indicates the amount of shininess of an
     * object.
     *
     * @param specularCoefficient specular coefficient to be set.
     */
    public void setSpecularCoefficient(final float specularCoefficient) {
        this.specularCoefficient = specularCoefficient;
        specularCoefficientAvailable = true;
    }

    /**
     * Indicates if specular coefficient has been defined for this material.
     *
     * @return true if specular coefficient has been defined and is available,
     * false otherwise.
     */
    public boolean isSpecularCoefficientAvailable() {
        return specularCoefficientAvailable;
    }

    /**
     * Returns ambient texture.
     * Ambient texture usually refers to the texture used to give a certain
     * tonality to an object, as if it was lit by some source of light.
     *
     * @return ambient texture.
     */
    public Texture getAmbientTextureMap() {
        return ambientTextureMap;
    }

    /**
     * Sets ambient texture.
     * Ambient texture usually refers to the texture used to give a certain
     * tonality to anb object, as if it was lit by some source of light.
     *
     * @param ambientTextureMap ambient texture to be set.
     */
    public void setAmbientTextureMap(final Texture ambientTextureMap) {
        this.ambientTextureMap = ambientTextureMap;
    }

    /**
     * Indicates if ambient texture has been defined and is available.
     *
     * @return true if ambient texture has been defined and is available, false
     * otherwise.
     */
    public boolean isAmbientTextureMapAvailable() {
        return ambientTextureMap != null;
    }

    /**
     * Returns diffuse texture.
     * Diffuse texture usually refers to the texture applied on the surface of
     * an object as its color.
     *
     * @return diffuse texture.
     */
    public Texture getDiffuseTextureMap() {
        return diffuseTextureMap;
    }

    /**
     * Sets diffuse texture.
     * Diffuse texture usually refers to the texture applied on the surface of
     * an object as its color.
     *
     * @param diffuseTextureMap diffuse texture to be set.
     */
    public void setDiffuseTextureMap(final Texture diffuseTextureMap) {
        this.diffuseTextureMap = diffuseTextureMap;
    }

    /**
     * Indicates if diffuse texture has been defined and is available.
     *
     * @return true if diffuse texture has been defined and is available, false
     * otherwise.
     */
    public boolean isDiffuseTextureMapAvailable() {
        return diffuseTextureMap != null;
    }

    /**
     * Returns specular texture.
     * Specular texture usually refers to the highlights or sparkles applied
     * on the surface of an object.
     *
     * @return specular texture.
     */
    public Texture getSpecularTextureMap() {
        return specularTextureMap;
    }

    /**
     * Sets specular texture.
     * Specular texture usually refers to the highlights or sparkles applied
     * on the surface of an object.
     *
     * @param specularTextureMap specular texture to be set.
     */
    public void setSpecularTextureMap(final Texture specularTextureMap) {
        this.specularTextureMap = specularTextureMap;
    }

    /**
     * Indicates if specular texture has been defined and is available.
     *
     * @return true if specular texture has been defined and is available, false
     * otherwise.
     */
    public boolean isSpecularTextureMapAvailable() {
        return specularTextureMap != null;
    }

    /**
     * Returns alpha texture.
     * Alpha texture usually contains information related to transparency.
     *
     * @return alpha texture.
     */
    public Texture getAlphaTextureMap() {
        return alphaTextureMap;
    }

    /**
     * Sets alpha texture.
     * Alpha texture usually contains information related to transparency.
     *
     * @param alphaTextureMap alpha texture to be set.
     */
    public void setAlphaTextureMap(final Texture alphaTextureMap) {
        this.alphaTextureMap = alphaTextureMap;
    }

    /**
     * Indicates if alpha texture has been defined and is available.
     *
     * @return true if alpha texture has been defined and is available, false
     * otherwise.
     */
    public boolean isAlphaTextureMapAvailable() {
        return alphaTextureMap != null;
    }

    /**
     * Returns bump texture.
     * Bump textures are used to give the appearance of bumpiness or rugosity to
     * plain surfaces.
     *
     * @return bump texture.
     */
    public Texture getBumpTextureMap() {
        return bumpTextureMap;
    }

    /**
     * Sets bump texture.
     * Bump textures are used to give the appearance of bumpiness or rugosity to
     * plain surfaces.
     *
     * @param bumpTextureMap bump texture.
     */
    public void setBumpTextureMap(final Texture bumpTextureMap) {
        this.bumpTextureMap = bumpTextureMap;
    }

    /**
     * Indicates if bump texture has been defined and is available.
     *
     * @return true if bump texture has been defined and is available, false
     * otherwise.
     */
    public boolean isBumpTextureMapAvailable() {
        return bumpTextureMap != null;
    }

    /**
     * Returns transparency of this material. If defined, value must be between
     * 0 (no transparency) and 100 (totally transparent).
     *
     * @return transparency of this material.
     */
    public short getTransparency() {
        return transparency;
    }

    /**
     * Sets transparency of this material. If defined, value must be between
     * 0 (no transparency) and 100 (totally transparent).
     *
     * @param transparency transparency of this material to be set.
     */
    public void setTransparency(final short transparency) {
        this.transparency = transparency;
    }

    /**
     * Indicates if transparency has been defined and is available.
     *
     * @return true if transparency is not negative, false otherwise.
     */
    public boolean isTransparencyAvailable() {
        return transparency >= 0;
    }

    /**
     * Returns illumination method to be used for this material.
     *
     * @return illumination.
     */
    public Illumination getIllumination() {
        return illumination;
    }

    /**
     * Sets illumination method to be used for this material.
     *
     * @param illumination illumination method to be used.
     */
    public void setIllumination(final Illumination illumination) {
        this.illumination = illumination;
    }

    /**
     * Indicates if an illumination has been defined and is available.
     *
     * @return true if illumination has been defined, false otherwise.
     */
    public boolean isIlluminationAvailable() {
        return illumination != null;
    }

    /**
     * Returns base color red component value. Linear value between 0 and 1 (both included).
     *
     * @return base color red component value, or a negative value if not available.
     */
    public float getBaseColorRed() {
        return baseColorRed;
    }

    /**
     * Sets base color red component value. Linear value between 0 and 1 (both included).
     *
     * @param baseColorRed base color red component value to be set. A negative value means not
     *               available.
     */
    public void setBaseColorRed(final float baseColorRed) {
        this.baseColorRed = baseColorRed;
    }

    /**
     * Indicates if base color red component value is available.
     *
     * @return true if base color red component value is not negative, false otherwise.
     */
    public boolean isBaseColorRedAvailable() {
        return baseColorRed >= 0.0f;
    }

    /**
     * Returns base color green component value. Linear value between 0 and 1 (both included).
     *
     * @return base color green component value, or a negative value if not available.
     */
    public float getBaseColorGreen() {
        return baseColorGreen;
    }

    /**
     * Sets base color green component value. Linear value between 0 and 1 (both included).
     *
     * @param baseColorGreen base color green component value to be set. A negative value means not
     *               available.
     */
    public void setBaseColorGreen(final float baseColorGreen) {
        this.baseColorGreen = baseColorGreen;
    }

    /**
     * Indicates if base color green component value is available.
     *
     * @return true if base color green component value is not negative, false otherwise.
     */
    public boolean isBaseColorGreenAvailable() {
        return baseColorGreen >= 0.0f;
    }

    /**
     * Returns base color blue component value. Linear value between 0 and 1 (both included).
     *
     * @return base color blue component value, or a negative value if not available.
     */
    public float getBaseColorBlue() {
        return baseColorBlue;
    }

    /**
     * Sets base color blue component value. Linear value between 0 and 1 (both included).
     *
     * @param baseColorBlue base color blue component value to be set. A negative value means not
     *               available.
     */
    public void setBaseColorBlue(final float baseColorBlue) {
        this.baseColorBlue = baseColorBlue;
    }

    /**
     * Indicates if base color blue component value is available.
     *
     * @return true if base color blue component value is not negative, false otherwise.
     */
    public boolean isBaseColorBlueAvailable() {
        return baseColorBlue >= 0.0f;
    }

    /**
     * Returns base color alpha component value. Linear value between 0 and 1 (both included).
     *
     * @return base color alpha component value, or a negative value if not available.
     */
    public float getBaseColorAlpha() {
        return baseColorAlpha;
    }

    /**
     * Sets base color alpha component value. Linear value between 0 and 1 (both included).
     *
     * @param baseColorAlpha base color alpha component value to be set. A negative value means not
     *               available.
     */
    public void setBaseColorAlpha(final float baseColorAlpha) {
        this.baseColorAlpha = baseColorAlpha;
    }

    /**
     * Indicates if base color alpha component value is available.
     *
     * @return true if base color alpha component value is not negative, false otherwise.
     */
    public boolean isBaseColorAlphaAvailable() {
        return baseColorAlpha >= 0.0f;
    }

    /**
     * Sets all components of base color (glTF <code>baseColorFactor</code>).
     *
     * @param red   linear red component to be set. A negative value means not
     *              available.
     * @param green linear green component to be set. A negative value means
     *              not available.
     * @param blue  linear blue component to be set. A negative value means not
     *              available.
     * @param alpha linear alpha component to be set. A negative value means
     *              not available.
     */
    public void setBaseColor(final float red, final float green, final float blue, final float alpha) {
        baseColorRed = red;
        baseColorGreen = green;
        baseColorBlue = blue;
        baseColorAlpha = alpha;
    }

    /**
     * Indicates if base color has been defined.
     *
     * @return true if all components of base color are available (not
     * negative).
     */
    public boolean isBaseColorAvailable() {
        return baseColorRed >= 0.0f && baseColorGreen >= 0.0f && baseColorBlue >= 0.0f && baseColorAlpha >= 0.0f;
    }

    /**
     * Returns metallic factor value. Linear value between 0 (dielectric) and 1 (metal).
     *
     * @return metallic factor value, or a negative value if not available.
     */
    public float getMetallicFactor() {
        return metallicFactor;
    }

    /**
     * Sets metallic factor value. Linear value between 0 (dielectric) and 1 (metal).
     *
     * @param metallicFactor metallic factor value to be set. A negative value means not
     *               available.
     */
    public void setMetallicFactor(final float metallicFactor) {
        this.metallicFactor = metallicFactor;
    }

    /**
     * Indicates if metallic factor value is available.
     *
     * @return true if metallic factor value is not negative, false otherwise.
     */
    public boolean isMetallicFactorAvailable() {
        return metallicFactor >= 0.0f;
    }

    /**
     * Returns roughness factor value. Linear value between 0 (smooth) and 1 (rough).
     *
     * @return roughness factor value, or a negative value if not available.
     */
    public float getRoughnessFactor() {
        return roughnessFactor;
    }

    /**
     * Sets roughness factor value. Linear value between 0 (smooth) and 1 (rough).
     *
     * @param roughnessFactor roughness factor value to be set. A negative value means not
     *               available.
     */
    public void setRoughnessFactor(final float roughnessFactor) {
        this.roughnessFactor = roughnessFactor;
    }

    /**
     * Indicates if roughness factor value is available.
     *
     * @return true if roughness factor value is not negative, false otherwise.
     */
    public boolean isRoughnessFactorAvailable() {
        return roughnessFactor >= 0.0f;
    }

    /**
     * Returns alpha cutoff value. Linear value between 0 and 1, used when the alpha mode is mask.
     *
     * @return alpha cutoff value, or a negative value if not available.
     */
    public float getAlphaCutoff() {
        return alphaCutoff;
    }

    /**
     * Sets alpha cutoff value. Linear value between 0 and 1, used when the alpha mode is mask.
     *
     * @param alphaCutoff alpha cutoff value to be set. A negative value means not
     *               available.
     */
    public void setAlphaCutoff(final float alphaCutoff) {
        this.alphaCutoff = alphaCutoff;
    }

    /**
     * Indicates if alpha cutoff value is available.
     *
     * @return true if alpha cutoff value is not negative, false otherwise.
     */
    public boolean isAlphaCutoffAvailable() {
        return alphaCutoff >= 0.0f;
    }

    /**
     * Returns emissive color red component value. Linear value, which can be greater than 1.
     *
     * @return emissive color red component value, or a negative value if not available.
     */
    public float getEmissiveColorRed() {
        return emissiveColorRed;
    }

    /**
     * Sets emissive color red component value. Linear value, which can be greater than 1.
     *
     * @param emissiveColorRed emissive color red component value to be set. A negative value means not
     *               available.
     */
    public void setEmissiveColorRed(final float emissiveColorRed) {
        this.emissiveColorRed = emissiveColorRed;
    }

    /**
     * Indicates if emissive color red component value is available.
     *
     * @return true if emissive color red component value is not negative, false otherwise.
     */
    public boolean isEmissiveColorRedAvailable() {
        return emissiveColorRed >= 0.0f;
    }

    /**
     * Returns emissive color green component value. Linear value, which can be greater than 1.
     *
     * @return emissive color green component value, or a negative value if not available.
     */
    public float getEmissiveColorGreen() {
        return emissiveColorGreen;
    }

    /**
     * Sets emissive color green component value. Linear value, which can be greater than 1.
     *
     * @param emissiveColorGreen emissive color green component value to be set. A negative value means not
     *               available.
     */
    public void setEmissiveColorGreen(final float emissiveColorGreen) {
        this.emissiveColorGreen = emissiveColorGreen;
    }

    /**
     * Indicates if emissive color green component value is available.
     *
     * @return true if emissive color green component value is not negative, false otherwise.
     */
    public boolean isEmissiveColorGreenAvailable() {
        return emissiveColorGreen >= 0.0f;
    }

    /**
     * Returns emissive color blue component value. Linear value, which can be greater than 1.
     *
     * @return emissive color blue component value, or a negative value if not available.
     */
    public float getEmissiveColorBlue() {
        return emissiveColorBlue;
    }

    /**
     * Sets emissive color blue component value. Linear value, which can be greater than 1.
     *
     * @param emissiveColorBlue emissive color blue component value to be set. A negative value means not
     *               available.
     */
    public void setEmissiveColorBlue(final float emissiveColorBlue) {
        this.emissiveColorBlue = emissiveColorBlue;
    }

    /**
     * Indicates if emissive color blue component value is available.
     *
     * @return true if emissive color blue component value is not negative, false otherwise.
     */
    public boolean isEmissiveColorBlueAvailable() {
        return emissiveColorBlue >= 0.0f;
    }

    /**
     * Sets all components of emissive color (glTF <code>emissiveFactor</code>).
     *
     * @param red   linear red component to be set. Can be greater than 1. A
     *              negative value means not available.
     * @param green linear green component to be set. Can be greater than 1. A
     *              negative value means not available.
     * @param blue  linear blue component to be set. Can be greater than 1. A
     *              negative value means not available.
     */
    public void setEmissiveColor(final float red, final float green, final float blue) {
        emissiveColorRed = red;
        emissiveColorGreen = green;
        emissiveColorBlue = blue;
    }

    /**
     * Indicates if emissive color has been defined.
     *
     * @return true if all components of emissive color are available (not
     * negative).
     */
    public boolean isEmissiveColorAvailable() {
        return emissiveColorRed >= 0.0f && emissiveColorGreen >= 0.0f && emissiveColorBlue >= 0.0f;
    }

    /**
     * Returns alpha mode.
     *
     * @return alpha mode, or null if not available.
     */
    public AlphaMode getAlphaMode() {
        return alphaMode;
    }

    /**
     * Sets alpha mode.
     *
     * @param alphaMode alpha mode to be set, or null if not available.
     */
    public void setAlphaMode(final AlphaMode alphaMode) {
        this.alphaMode = alphaMode;
    }

    /**
     * Indicates if alpha mode has been defined and is available.
     *
     * @return true if alpha mode is not null, false otherwise.
     */
    public boolean isAlphaModeAvailable() {
        return alphaMode != null;
    }

    /**
     * Indicates if both faces of the surface must be rendered.
     *
     * @return true if material is double sided, false otherwise (default).
     */
    public boolean isDoubleSided() {
        return doubleSided;
    }

    /**
     * Sets whether both faces of the surface must be rendered.
     *
     * @param doubleSided true if material is double sided, false otherwise.
     */
    public void setDoubleSided(final boolean doubleSided) {
        this.doubleSided = doubleSided;
    }

    /**
     * Returns base color texture.
     * Base color texture, usually containing the surface color and alpha in linear PBR workflows (glTF <code>baseColorTexture</code>).
     *
     * @return base color texture, or null if not available.
     */
    public Texture getBaseColorTextureMap() {
        return baseColorTextureMap;
    }

    /**
     * Sets base color texture.
     * Base color texture, usually containing the surface color and alpha in linear PBR workflows (glTF <code>baseColorTexture</code>).
     *
     * @param baseColorTextureMap base color texture to be set.
     */
    public void setBaseColorTextureMap(final Texture baseColorTextureMap) {
        this.baseColorTextureMap = baseColorTextureMap;
    }

    /**
     * Indicates if base color texture has been defined and is available.
     *
     * @return true if base color texture has been defined and is available, false
     * otherwise.
     */
    public boolean isBaseColorTextureMapAvailable() {
        return baseColorTextureMap != null;
    }

    /**
     * Returns metallic texture.
     * Metallic texture. When the same texture id is used for both metallic and roughness maps, the texture packs them as in glTF: roughness is in the green channel and metallic in the blue one.
     *
     * @return metallic texture, or null if not available.
     */
    public Texture getMetallicTextureMap() {
        return metallicTextureMap;
    }

    /**
     * Sets metallic texture.
     * Metallic texture. When the same texture id is used for both metallic and roughness maps, the texture packs them as in glTF: roughness is in the green channel and metallic in the blue one.
     *
     * @param metallicTextureMap metallic texture to be set.
     */
    public void setMetallicTextureMap(final Texture metallicTextureMap) {
        this.metallicTextureMap = metallicTextureMap;
    }

    /**
     * Indicates if metallic texture has been defined and is available.
     *
     * @return true if metallic texture has been defined and is available, false
     * otherwise.
     */
    public boolean isMetallicTextureMapAvailable() {
        return metallicTextureMap != null;
    }

    /**
     * Returns roughness texture.
     * Roughness texture. When the same texture id is used for both metallic and roughness maps, the texture packs them as in glTF: roughness is in the green channel and metallic in the blue one.
     *
     * @return roughness texture, or null if not available.
     */
    public Texture getRoughnessTextureMap() {
        return roughnessTextureMap;
    }

    /**
     * Sets roughness texture.
     * Roughness texture. When the same texture id is used for both metallic and roughness maps, the texture packs them as in glTF: roughness is in the green channel and metallic in the blue one.
     *
     * @param roughnessTextureMap roughness texture to be set.
     */
    public void setRoughnessTextureMap(final Texture roughnessTextureMap) {
        this.roughnessTextureMap = roughnessTextureMap;
    }

    /**
     * Indicates if roughness texture has been defined and is available.
     *
     * @return true if roughness texture has been defined and is available, false
     * otherwise.
     */
    public boolean isRoughnessTextureMapAvailable() {
        return roughnessTextureMap != null;
    }

    /**
     * Returns emissive texture.
     * Emissive texture, containing the light emitted by the surface.
     *
     * @return emissive texture, or null if not available.
     */
    public Texture getEmissiveTextureMap() {
        return emissiveTextureMap;
    }

    /**
     * Sets emissive texture.
     * Emissive texture, containing the light emitted by the surface.
     *
     * @param emissiveTextureMap emissive texture to be set.
     */
    public void setEmissiveTextureMap(final Texture emissiveTextureMap) {
        this.emissiveTextureMap = emissiveTextureMap;
    }

    /**
     * Indicates if emissive texture has been defined and is available.
     *
     * @return true if emissive texture has been defined and is available, false
     * otherwise.
     */
    public boolean isEmissiveTextureMapAvailable() {
        return emissiveTextureMap != null;
    }

    /**
     * Returns normal texture.
     * Normal texture, containing tangent space normals.
     *
     * @return normal texture, or null if not available.
     */
    public Texture getNormalTextureMap() {
        return normalTextureMap;
    }

    /**
     * Sets normal texture.
     * Normal texture, containing tangent space normals.
     *
     * @param normalTextureMap normal texture to be set.
     */
    public void setNormalTextureMap(final Texture normalTextureMap) {
        this.normalTextureMap = normalTextureMap;
    }

    /**
     * Indicates if normal texture has been defined and is available.
     *
     * @return true if normal texture has been defined and is available, false
     * otherwise.
     */
    public boolean isNormalTextureMapAvailable() {
        return normalTextureMap != null;
    }

    /**
     * Returns occlusion texture.
     * Occlusion texture, containing ambient occlusion in its red channel.
     *
     * @return occlusion texture, or null if not available.
     */
    public Texture getOcclusionTextureMap() {
        return occlusionTextureMap;
    }

    /**
     * Sets occlusion texture.
     * Occlusion texture, containing ambient occlusion in its red channel.
     *
     * @param occlusionTextureMap occlusion texture to be set.
     */
    public void setOcclusionTextureMap(final Texture occlusionTextureMap) {
        this.occlusionTextureMap = occlusionTextureMap;
    }

    /**
     * Indicates if occlusion texture has been defined and is available.
     *
     * @return true if occlusion texture has been defined and is available, false
     * otherwise.
     */
    public boolean isOcclusionTextureMapAvailable() {
        return occlusionTextureMap != null;
    }

    /**
     * Indicates if any physically based rendering (PBR) property is available.
     *
     * @return true if any of base color, metallic factor, roughness factor,
     * alpha cutoff, emissive color, alpha mode or the base color, metallic,
     * roughness, emissive, normal or occlusion textures is available (any
     * component in the case of colors), false otherwise. The double sided flag
     * is not taken into account.
     */
    public boolean isPbrAvailable() {
        return baseColorRed >= 0.0f || baseColorGreen >= 0.0f || baseColorBlue >= 0.0f || baseColorAlpha >= 0.0f
                || metallicFactor >= 0.0f || roughnessFactor >= 0.0f || alphaCutoff >= 0.0f
                || emissiveColorRed >= 0.0f || emissiveColorGreen >= 0.0f || emissiveColorBlue >= 0.0f
                || alphaMode != null || baseColorTextureMap != null || metallicTextureMap != null
                || roughnessTextureMap != null || emissiveTextureMap != null || normalTextureMap != null
                || occlusionTextureMap != null;
    }
    /**
     * Returns the base color to be stored by writers, with the components that are not available replaced by their
     * default value (1, as in glTF), so that a partly defined base color is not lost.
     *
     * @return red, green, blue and alpha, or null if no component is available.
     */
    float[] getBaseColorToWrite() {
        if (!isBaseColorRedAvailable() && !isBaseColorGreenAvailable() && !isBaseColorBlueAvailable()
                && !isBaseColorAlphaAvailable()) {
            return null;
        }
        return new float[]{
                isBaseColorRedAvailable() ? baseColorRed : 1.0f,
                isBaseColorGreenAvailable() ? baseColorGreen : 1.0f,
                isBaseColorBlueAvailable() ? baseColorBlue : 1.0f,
                isBaseColorAlphaAvailable() ? baseColorAlpha : 1.0f
        };
    }

    /**
     * Returns the emissive color to be stored by writers, with the components that are not available replaced by
     * their default value (0, as in glTF), so that a partly defined emissive color is not lost.
     *
     * @return red, green and blue, or null if no component is available.
     */
    float[] getEmissiveColorToWrite() {
        if (!isEmissiveColorRedAvailable() && !isEmissiveColorGreenAvailable() && !isEmissiveColorBlueAvailable()) {
            return null;
        }
        return new float[]{
                isEmissiveColorRedAvailable() ? emissiveColorRed : 0.0f,
                isEmissiveColorGreenAvailable() ? emissiveColorGreen : 0.0f,
                isEmissiveColorBlueAvailable() ? emissiveColorBlue : 0.0f
        };
    }
}
