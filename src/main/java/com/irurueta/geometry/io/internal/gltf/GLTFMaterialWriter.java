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
package com.irurueta.geometry.io.internal.gltf;

import com.irurueta.geometry.io.AlphaMode;
import com.irurueta.geometry.io.GeometryFeature;
import com.irurueta.geometry.io.Material;
import com.irurueta.geometry.io.MaterialConverter;
import com.irurueta.geometry.io.OBJMaterial;
import com.irurueta.geometry.io.Texture;
import com.irurueta.geometry.io.TextureWrapMode;
import com.irurueta.geometry.io.ThreeDSMaterial;
import com.irurueta.geometry.io.internal.core.MaterialColors;
import com.irurueta.geometry.io.internal.core.TextureOutput;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Keeps the JSON of the images, samplers, textures and materials of a glTF document. Each element is stored once by
 * content, so equal materials, textures and samplers share their index. The JSON is built with plain strings, because
 * no JSON library is used.
 * <p>
 * Images must be registered before the materials that use them (see {@link #registerImage}), because where an image
 * is stored (a URI or a buffer view) depends on the storage mode, which this class does not know. A map whose image
 * has not been registered is not written and is reported as a lost {@link GeometryFeature#TEXTURES}.
 */
public class GLTFMaterialWriter {

    /**
     * Opening brace of a JSON object.
     */
    private static final String OPEN_BRACE = "{";

    /**
     * Quote of a JSON string.
     */
    private static final String QUOTE = "\"";

    /**
     * Opening bracket of a JSON array.
     */
    private static final String OPEN_BRACKET = "[";

    /**
     * Closing bracket of a JSON array.
     */
    private static final String CLOSE_BRACKET = "]";

    /**
     * Separator of JSON elements.
     */
    private static final String COMMA = ",";

    /**
     * Prefix of the key of a texture that has no file name. It is the same prefix that {@link TextureOutput} uses.
     */
    private static final String ID_KEY_PREFIX = "#";

    /**
     * Number of the second texture coordinates set.
     */
    private static final int SECOND_SET = 1;

    /**
     * Number of color components of a base color (red, green, blue and alpha).
     */
    private static final int BASE_COLOR_LENGTH = 4;

    /**
     * Number of hexadecimal digits of a unicode escape.
     */
    private static final int UNICODE_DIGITS = 4;

    /**
     * Material of the chunks that have none.
     */
    private static final String DEFAULT_MATERIAL =
            "{\"pbrMetallicRoughness\":{\"metallicFactor\":0.0,\"roughnessFactor\":1.0}}";

    /**
     * Index of the image of each key.
     */
    private final Map<String, Integer> imageIndices = new HashMap<>();

    /**
     * JSON of the images, in order of registration.
     */
    private final List<String> images = new ArrayList<>();

    /**
     * JSON of the samplers, stored once by content.
     */
    private final Map<String, Integer> samplers = new LinkedHashMap<>();

    /**
     * JSON of the textures, stored once by content.
     */
    private final Map<String, Integer> textures = new LinkedHashMap<>();

    /**
     * JSON of the materials, stored once by content.
     */
    private final Map<String, Integer> materials = new LinkedHashMap<>();

    /**
     * Extensions that have been written.
     */
    private final Set<String> extensionsUsed = new TreeSet<>();

    /**
     * Gets the key that identifies the image of a texture. It is the file name, or the id when there is none, as in
     * {@link TextureOutput}.
     *
     * @param texture texture.
     * @return key of its image.
     */
    public static String imageKeyOf(final Texture texture) {
        return texture.isFileNameAvailable() ? texture.getFileName() : ID_KEY_PREFIX + texture.getId();
    }

    /**
     * Registers an image, so that the textures that use it can be written. An image that is already registered with
     * the same key is not added again.
     *
     * @param key        key of the image (see {@link #imageKeyOf(Texture)}).
     * @param uri        URI of the image, already encoded, or null if the image is stored in a buffer view.
     * @param bufferView index of the buffer view that holds the image, used when the URI is null.
     * @param mimeType   media type of the image, either "image/png" or "image/jpeg".
     * @return index of the image.
     */
    public int registerImage(final String key, final String uri, final int bufferView, final String mimeType) {
        final var existing = imageIndices.get(key);
        if (existing != null) {
            return existing;
        }
        final var json = new StringBuilder(OPEN_BRACE);
        if (uri != null) {
            json.append("\"uri\":").append(quote(uri));
        } else {
            json.append("\"bufferView\":").append(bufferView);
        }
        json.append(",\"mimeType\":").append(quote(mimeType)).append('}');
        final var index = images.size();
        images.add(json.toString());
        imageIndices.put(key, index);
        return index;
    }

    /**
     * Registers the material of the chunks that have none: white, not metallic and rough. It has to be written because
     * the default material of glTF is fully metallic, which viewers without an environment map draw almost black.
     *
     * @return index of the material.
     */
    public int registerDefault() {
        return indexOf(materials, DEFAULT_MATERIAL);
    }

    /**
     * Registers a material.
     *
     * @param material material to be written. It is never modified.
     * @param hasUv0   true if the chunk using the material has the first set of texture coordinates.
     * @param hasUv1   true if the chunk using the material has the second set of texture coordinates.
     * @return index of the material and the features that have been lost.
     */
    public Registration register(final Material material, final boolean hasUv0, final boolean hasUv1) {
        final var lost = EnumSet.noneOf(GeometryFeature.class);
        final var phong = hasPhongProperty(material);
        if (phong) {
            // the conversion from Phong is an approximation
            lost.add(GeometryFeature.MATERIALS);
        }
        final var source = phong ? withPbr(material) : material;
        final var uvs = new boolean[]{hasUv0, hasUv1};
        final var written = new ArrayList<String>();

        final var json = new StringBuilder(OPEN_BRACE);
        var first = true;
        final var name = nameOf(material);
        if (name != null) {
            json.append("\"name\":").append(quote(name));
            first = false;
        }

        final var pbr = buildPbr(source, uvs, lost, written);
        if (pbr != null) {
            first = append(json, first, "\"pbrMetallicRoughness\":" + pbr);
        }
        final var normal = textureInfo(source.getNormalTextureMap(), uvs, lost, written);
        if (normal != null) {
            first = append(json, first, "\"normalTexture\":" + normal);
        }
        final var occlusion = textureInfo(source.getOcclusionTextureMap(), uvs, lost, written);
        if (occlusion != null) {
            first = append(json, first, "\"occlusionTexture\":" + occlusion);
        }
        final var emissiveMap = textureInfo(source.getEmissiveTextureMap(), uvs, lost, written);
        if (emissiveMap != null) {
            first = append(json, first, "\"emissiveTexture\":" + emissiveMap);
        }
        final var emissive = buildEmissive(source, emissiveMap != null);
        if (emissive != null) {
            first = append(json, first, "\"emissiveFactor\":" + emissive);
        }
        if (source.isAlphaModeAvailable() && source.getAlphaMode() != AlphaMode.OPAQUE) {
            first = append(json, first, "\"alphaMode\":" + quote(source.getAlphaMode().name()));
        }
        // the validator warns (MATERIAL_ALPHA_CUTOFF_INVALID_MODE) when a cutoff accompanies another mode, and the
        // reader always gives the default cutoff of 0.5
        if (source.isAlphaCutoffAvailable() && source.isAlphaModeAvailable()
                && source.getAlphaMode() == AlphaMode.MASK) {
            first = append(json, first, "\"alphaCutoff\":" + number(Math.max(source.getAlphaCutoff(), 0.0f)));
        }
        if (source.isDoubleSided()) {
            first = append(json, first, "\"doubleSided\":true");
        }
        final var strength = emissiveStrength(source);
        if (strength > 1.0f) {
            written.add(GLTFFormat.EXT_EMISSIVE_STRENGTH);
            first = append(json, first, "\"extensions\":{\"" + GLTFFormat.EXT_EMISSIVE_STRENGTH
                    + "\":{\"emissiveStrength\":" + number(strength) + "}}");
        }
        checkUnsupportedMaps(source, lost);
        json.append('}');

        extensionsUsed.addAll(written);
        return new Registration(indexOf(materials, json.toString()), lost);
    }

    /**
     * Gets the JSON of the images.
     *
     * @return one JSON object for each image.
     */
    public List<String> getImages() {
        return Collections.unmodifiableList(images);
    }

    /**
     * Gets the JSON of the samplers.
     *
     * @return one JSON object for each sampler.
     */
    public List<String> getSamplers() {
        return List.copyOf(samplers.keySet());
    }

    /**
     * Gets the JSON of the textures.
     *
     * @return one JSON object for each texture.
     */
    public List<String> getTextures() {
        return List.copyOf(textures.keySet());
    }

    /**
     * Gets the JSON of the materials.
     *
     * @return one JSON object for each material.
     */
    public List<String> getMaterials() {
        return List.copyOf(materials.keySet());
    }

    /**
     * Gets the names of the extensions that have been written, so that they can be listed in
     * {@code extensionsUsed}.
     *
     * @return sorted names of the extensions.
     */
    public List<String> getExtensionsUsed() {
        return List.copyOf(extensionsUsed);
    }

    /**
     * Indicates whether a material has any Phong property or diffuse map, and so its PBR fields must be derived.
     *
     * @param material material.
     * @return true if it has any.
     */
    public static boolean hasPhongProperty(final Material material) {
        return material.isAmbientRedColorAvailable() || material.isAmbientGreenColorAvailable()
                || material.isAmbientBlueColorAvailable() || material.isDiffuseRedColorAvailable()
                || material.isDiffuseGreenColorAvailable() || material.isDiffuseBlueColorAvailable()
                || material.isSpecularRedColorAvailable() || material.isSpecularGreenColorAvailable()
                || material.isSpecularBlueColorAvailable() || material.isSpecularCoefficientAvailable()
                || material.isTransparencyAvailable() || material.isIlluminationAvailable()
                || material.isAmbientTextureMapAvailable() || material.isDiffuseTextureMapAvailable()
                || material.isSpecularTextureMapAvailable() || material.isAlphaTextureMapAvailable()
                || material.isBumpTextureMapAvailable();
    }

    /**
     * Creates a temporary copy of a material whose missing PBR fields are derived from its Phong fields.
     *
     * @param material source material, which is not modified.
     * @return temporary material.
     */
    public static Material withPbr(final Material material) {
        final var copy = new Material();
        copy.setId(material.getId());
        copy.setDiffuseRedColor(material.getDiffuseRedColor());
        copy.setDiffuseGreenColor(material.getDiffuseGreenColor());
        copy.setDiffuseBlueColor(material.getDiffuseBlueColor());
        if (material.isSpecularCoefficientAvailable()) {
            copy.setSpecularCoefficient(material.getSpecularCoefficient());
        }
        copy.setTransparency(material.getTransparency());
        copy.setDiffuseTextureMap(material.getDiffuseTextureMap());
        copy.setAlphaTextureMap(material.getAlphaTextureMap());
        copy.setAmbientTextureMap(material.getAmbientTextureMap());
        copy.setSpecularTextureMap(material.getSpecularTextureMap());
        copy.setBumpTextureMap(material.getBumpTextureMap());
        copy.setBaseColorRed(material.getBaseColorRed());
        copy.setBaseColorGreen(material.getBaseColorGreen());
        copy.setBaseColorBlue(material.getBaseColorBlue());
        copy.setBaseColorAlpha(material.getBaseColorAlpha());
        copy.setMetallicFactor(material.getMetallicFactor());
        copy.setRoughnessFactor(material.getRoughnessFactor());
        copy.setAlphaCutoff(material.getAlphaCutoff());
        copy.setEmissiveColorRed(material.getEmissiveColorRed());
        copy.setEmissiveColorGreen(material.getEmissiveColorGreen());
        copy.setEmissiveColorBlue(material.getEmissiveColorBlue());
        copy.setAlphaMode(material.getAlphaMode());
        copy.setDoubleSided(material.isDoubleSided());
        copy.setBaseColorTextureMap(material.getBaseColorTextureMap());
        copy.setMetallicTextureMap(material.getMetallicTextureMap());
        copy.setRoughnessTextureMap(material.getRoughnessTextureMap());
        copy.setEmissiveTextureMap(material.getEmissiveTextureMap());
        copy.setNormalTextureMap(material.getNormalTextureMap());
        copy.setOcclusionTextureMap(material.getOcclusionTextureMap());
        MaterialConverter.fillPbr(copy);
        return copy;
    }

    /**
     * Gets the name of a material.
     *
     * @param material material.
     * @return its name, or null if it has none.
     */
    public static String nameOf(final Material material) {
        if (material instanceof OBJMaterial obj && obj.isMaterialNameAvailable()) {
            return obj.getMaterialName();
        }
        if (material instanceof ThreeDSMaterial threeDS && threeDS.isMaterialNameAvailable()) {
            return threeDS.getMaterialName();
        }
        return null;
    }

    /**
     * Formats a number as JSON.
     *
     * @param value value.
     * @return text of the value, 0 if it is not finite.
     */
    public static String number(final float value) {
        return Float.isFinite(value) ? Float.toString(value) : "0.0";
    }

    /**
     * Quotes and escapes a text as a JSON string.
     *
     * @param text text.
     * @return JSON string.
     */
    public static String quote(final String text) {
        final var result = new StringBuilder(QUOTE);
        for (var i = 0; i < text.length(); i++) {
            final var c = text.charAt(i);
            switch (c) {
                case '"' -> result.append("\\\"");
                case '\\' -> result.append("\\\\");
                case '\n' -> result.append("\\n");
                case '\r' -> result.append("\\r");
                case '\t' -> result.append("\\t");
                default -> {
                    if (c < ' ') {
                        final var hex = Integer.toHexString(c);
                        result.append("\\u").append("0".repeat(UNICODE_DIGITS - hex.length())).append(hex);
                    } else {
                        result.append(c);
                    }
                }
            }
        }
        return result.append(QUOTE).toString();
    }

    /**
     * Builds the JSON of the metallic-roughness section.
     *
     * @param source  material with PBR fields.
     * @param uvs     availability of the sets of texture coordinates.
     * @param lost    set where lost features are added.
     * @param written list where the used extensions are added.
     * @return JSON object, or null if the section is empty.
     */
    private String buildPbr(final Material source, final boolean[] uvs, final Set<GeometryFeature> lost,
                            final List<String> written) {
        final var json = new StringBuilder(OPEN_BRACE);
        var first = true;
        final var color = MaterialColors.baseColorToWrite(source);
        if (color != null) {
            final var factor = new StringBuilder(OPEN_BRACKET);
            for (var i = 0; i < BASE_COLOR_LENGTH; i++) {
                factor.append(i > 0 ? COMMA : "").append(number(clamp(color[i])));
            }
            first = append(json, first, "\"baseColorFactor\":" + factor + CLOSE_BRACKET);
        }
        final var baseMap = textureInfo(source.getBaseColorTextureMap(), uvs, lost, written);
        if (baseMap != null) {
            first = append(json, first, "\"baseColorTexture\":" + baseMap);
        }
        if (source.isMetallicFactorAvailable()) {
            first = append(json, first, "\"metallicFactor\":" + number(clamp(source.getMetallicFactor())));
        }
        if (source.isRoughnessFactorAvailable()) {
            first = append(json, first, "\"roughnessFactor\":" + number(clamp(source.getRoughnessFactor())));
        }
        final var metallicRoughness = metallicRoughnessInfo(source, uvs, lost, written);
        if (metallicRoughness != null) {
            first = append(json, first, "\"metallicRoughnessTexture\":" + metallicRoughness);
        }
        if (first) {
            return null;
        }
        return json.append('}').toString();
    }

    /**
     * Builds the JSON of the metallic-roughness texture. glTF needs both maps in one image, so maps with different
     * images, or only one of them, are lost.
     *
     * @param source  material with PBR fields.
     * @param uvs     availability of the sets of texture coordinates.
     * @param lost    set where lost features are added.
     * @param written list where the used extensions are added.
     * @return JSON object, or null if there is nothing to write.
     */
    private String metallicRoughnessInfo(final Material source, final boolean[] uvs,
                                         final Set<GeometryFeature> lost, final List<String> written) {
        final var metallic = source.getMetallicTextureMap();
        final var roughness = source.getRoughnessTextureMap();
        if (metallic == null && roughness == null) {
            return null;
        }
        if (metallic == null || roughness == null || !imageKeyOf(metallic).equals(imageKeyOf(roughness))) {
            lost.add(GeometryFeature.TEXTURES);
            return null;
        }
        return textureInfo(metallic, uvs, lost, written);
    }

    /**
     * Builds the JSON of the emissive factor.
     *
     * @param source material with PBR fields.
     * @param hasMap true if the emissive map has been written.
     * @return JSON array, or null if there is nothing to write.
     */
    private static String buildEmissive(final Material source, final boolean hasMap) {
        final var color = MaterialColors.emissiveColorToWrite(source);
        if (color == null) {
            return hasMap ? "[1.0,1.0,1.0]" : null;
        }
        final var strength = Math.max(1.0f, emissiveStrength(source));
        return OPEN_BRACKET + number(clamp(color[0] / strength)) + COMMA + number(clamp(color[1] / strength)) + COMMA
                + number(clamp(color[2] / strength)) + CLOSE_BRACKET;
    }

    /**
     * Gets the largest component of the emissive color.
     *
     * @param source material.
     * @return largest component, or 0 if the emissive color is not available.
     */
    private static float emissiveStrength(final Material source) {
        final var color = MaterialColors.emissiveColorToWrite(source);
        if (color == null) {
            return 0.0f;
        }
        final var max = Math.max(color[0], Math.max(color[1], color[2]));
        return Float.isFinite(max) ? max : 0.0f;
    }

    /**
     * Reports as lost the maps that glTF cannot hold: ambient, specular, bump and alpha maps that are not the image
     * of the base color.
     *
     * @param source material with PBR fields.
     * @param lost   set where lost features are added.
     */
    private void checkUnsupportedMaps(final Material source, final Set<GeometryFeature> lost) {
        if (source.isAmbientTextureMapAvailable() || source.isSpecularTextureMapAvailable()
                || source.isBumpTextureMapAvailable()) {
            lost.add(GeometryFeature.TEXTURES);
        }
        final var alpha = source.getAlphaTextureMap();
        if (alpha != null) {
            final var base = source.getBaseColorTextureMap();
            if (base == null || !imageKeyOf(alpha).equals(imageKeyOf(base))
                    || !imageIndices.containsKey(imageKeyOf(alpha))) {
                lost.add(GeometryFeature.TEXTURES);
            }
        }
    }

    /**
     * Builds the JSON of a texture reference, registering the sampler and the texture.
     *
     * @param texture texture, which can be null.
     * @param uvs     availability of the sets of texture coordinates.
     * @param lost    set where lost features are added.
     * @param written list where the used extensions are added.
     * @return JSON object, or null if there is no texture or it cannot be written.
     */
    private String textureInfo(final Texture texture, final boolean[] uvs, final Set<GeometryFeature> lost,
                               final List<String> written) {
        if (texture == null) {
            return null;
        }
        final var set = texture.getTextureCoordinatesSet();
        final var image = imageIndices.get(imageKeyOf(texture));
        if (image == null || set < 0 || set >= uvs.length || !uvs[set]) {
            lost.add(GeometryFeature.TEXTURES);
            return null;
        }
        final var textureJson = new StringBuilder("{\"source\":").append(image);
        final var wrapS = texture.getWrapModeU();
        final var wrapT = texture.getWrapModeV();
        if (wrapS != TextureWrapMode.REPEAT || wrapT != TextureWrapMode.REPEAT) {
            final var sampler = "{\"wrapS\":" + wrapValue(wrapS) + ",\"wrapT\":" + wrapValue(wrapT) + "}";
            textureJson.append(",\"sampler\":").append(indexOf(samplers, sampler));
        }
        final var index = indexOf(textures, textureJson.append('}').toString());

        final var info = new StringBuilder("{\"index\":").append(index);
        if (set == SECOND_SET) {
            info.append(",\"texCoord\":").append(set);
        }
        if (texture.getScaleU() != 1.0f || texture.getScaleV() != 1.0f || texture.getOffsetU() != 0.0f
                || texture.getOffsetV() != 0.0f) {
            written.add(GLTFFormat.EXT_TEXTURE_TRANSFORM);
            info.append(",\"extensions\":{\"").append(GLTFFormat.EXT_TEXTURE_TRANSFORM).append("\":{\"offset\":[")
                    .append(number(texture.getOffsetU())).append(',')
                    .append(number(1.0f - texture.getScaleV() - texture.getOffsetV())).append("],\"scale\":[")
                    .append(number(texture.getScaleU())).append(',').append(number(texture.getScaleV()))
                    .append("]}}");
        }
        return info.append('}').toString();
    }

    /**
     * Gets the glTF value of a wrap mode.
     *
     * @param mode wrap mode.
     * @return glTF value.
     */
    private static int wrapValue(final TextureWrapMode mode) {
        return switch (mode) {
            case CLAMP_TO_EDGE -> GLTFFormat.WRAP_CLAMP_TO_EDGE;
            case MIRRORED_REPEAT -> GLTFFormat.WRAP_MIRRORED_REPEAT;
            default -> GLTFFormat.WRAP_REPEAT;
        };
    }

    /**
     * Gets the index of a JSON element, adding it if it is new.
     *
     * @param map  elements and their indices.
     * @param json JSON of the element.
     * @return index of the element.
     */
    private static int indexOf(final Map<String, Integer> map, final String json) {
        return map.computeIfAbsent(json, k -> map.size());
    }

    /**
     * Appends a member to a JSON object.
     *
     * @param json   object being built.
     * @param first  true if no member has been added yet.
     * @param member text of the member.
     * @return always false.
     */
    private static boolean append(final StringBuilder json, final boolean first, final String member) {
        if (!first) {
            json.append(',');
        }
        json.append(member);
        return false;
    }

    /**
     * Clamps a factor to the range 0 to 1.
     *
     * @param value value.
     * @return value in the range, 0 if it is not a number.
     */
    private static float clamp(final float value) {
        if (Float.isNaN(value)) {
            return 0.0f;
        }
        return Math.min(Math.max(value, 0.0f), 1.0f);
    }

    /**
     * Result of the registration of a material.
     *
     * @param index        index of the material in the glTF document.
     * @param lostFeatures features of the material that the document cannot hold.
     */
    public record Registration(int index, Set<GeometryFeature> lostFeatures) {

        /**
         * Constructor that copies the set of lost features.
         */
        public Registration {
            lostFeatures = Set.copyOf(lostFeatures);
        }
    }
}
