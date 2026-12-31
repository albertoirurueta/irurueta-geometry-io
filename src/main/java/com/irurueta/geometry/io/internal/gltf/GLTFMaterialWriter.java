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
import java.util.HashSet;
import java.util.IdentityHashMap;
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
 * <p>
 * The materials of a scene (see {@link #setSceneMaterials}) are not merged: they keep the first positions and their
 * order, because animations refer to them by index.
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
     * JSON of the materials. The position of a scene material that no chunk has used yet holds null.
     */
    private final List<String> materials = new ArrayList<>();

    /**
     * Index of the materials that are not in the scene, stored once by content.
     */
    private final Map<String, Integer> materialIndices = new HashMap<>();

    /**
     * Materials of the scene, in order.
     */
    private final List<SceneMaterial> sceneEntries = new ArrayList<>();

    /**
     * Index in the scene of each instance of a material that chunks can use.
     */
    private final Map<Material, Integer> sceneIndices = new IdentityHashMap<>();

    /**
     * Scene materials whose base color factor is written even if it has the default value.
     */
    private final Set<Integer> animatedBaseColors = new HashSet<>();

    /**
     * Scene materials whose emissive factor is written even if it has the default value.
     */
    private final Set<Integer> animatedEmissiveColors = new HashSet<>();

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
     * Sets the materials of the scene, which take the first positions of {@link #getMaterials()} in their order, even
     * when some of them are equal. The entry of each one is built when a chunk first uses it, because its textures
     * depend on the texture coordinates of the chunk, and {@link #finishSceneMaterials()} builds those that no chunk
     * used.
     *
     * @param sceneMaterials  materials of the scene, whose values are written. They are never modified.
     * @param sharedMaterials instance that chunks use for each scene material, in the same order. Only the texture maps
     *                        that it has are written.
     * @param emissivePeaks   largest animated emissive component of the scene materials whose emissive color is
     *                        animated, by index.
     * @param translucent     indices of the scene materials whose animated opacity goes below 1.
     * @throws IllegalArgumentException if both lists do not have the same size.
     * @throws IllegalStateException    if a material has already been registered or set.
     */
    public void setSceneMaterials(final List<Material> sceneMaterials, final List<Material> sharedMaterials,
                                  final Map<Integer, Float> emissivePeaks, final Set<Integer> translucent) {
        if (sceneMaterials.size() != sharedMaterials.size()) {
            throw new IllegalArgumentException("sharedMaterials must have one material for each scene material");
        }
        if (!materials.isEmpty()) {
            throw new IllegalStateException("The scene materials must be set once, before registering any material");
        }
        for (var i = 0; i < sceneMaterials.size(); i++) {
            final var material = sceneMaterials.get(i);
            final var shared = sharedMaterials.get(i);
            final var peak = emissivePeaks.getOrDefault(i, 0.0f);
            var strength = Math.max(1.0f, emissiveStrength(material));
            if (Float.isFinite(peak)) {
                strength = Math.max(strength, peak);
            }
            sceneEntries.add(new SceneMaterial(material, shared, strength, translucent.contains(i),
                    new LinkedHashMap<>()));
            materials.add(null);
            sceneIndices.put(shared, i);
        }
        // chunks can also use the materials of the scene that was set
        for (var i = 0; i < sceneMaterials.size(); i++) {
            sceneIndices.putIfAbsent(sceneMaterials.get(i), i);
        }
    }

    /**
     * Builds the entries of the scene materials that no chunk has used. It must be called, when there are scene
     * materials, after the last chunk and before {@link #getMaterials()}.
     *
     * @return features of those materials that the document cannot hold.
     */
    public Set<GeometryFeature> finishSceneMaterials() {
        final var lost = EnumSet.noneOf(GeometryFeature.class);
        for (var i = 0; i < sceneEntries.size(); i++) {
            if (materials.get(i) == null) {
                lost.addAll(registerScene(i, true, true).lostFeatures());
            }
        }
        return lost;
    }

    /**
     * Gets the entries of a scene material: its own position, followed by the variants that have been written for
     * chunks with other texture coordinates. An animation of the material has to animate all of them.
     *
     * @param sceneMaterial index of the material in the scene.
     * @return indices of the entries, which is empty if the material has not been used nor finished yet.
     * @throws IndexOutOfBoundsException if there is no such scene material.
     */
    public List<Integer> indicesOf(final int sceneMaterial) {
        return List.copyOf(sceneEntries.get(sceneMaterial).indices().values());
    }

    /**
     * Gets the emissive strength of the entries of a scene material, by which animated emissive colors have to be
     * divided.
     *
     * @param sceneMaterial index of the material in the scene.
     * @return emissive strength, which is 1 when the extension is not written.
     * @throws IndexOutOfBoundsException if there is no such scene material.
     */
    public float emissiveStrengthOf(final int sceneMaterial) {
        return sceneEntries.get(sceneMaterial).strength();
    }

    /**
     * Registers the material of the chunks that have none: white, not metallic and rough. It has to be written because
     * the default material of glTF is fully metallic, which viewers without an environment map draw almost black.
     *
     * @return index of the material.
     */
    public int registerDefault() {
        return materialIndexOf(DEFAULT_MATERIAL);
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
        final var sceneMaterial = sceneIndices.get(material);
        if (sceneMaterial != null) {
            return registerScene(sceneMaterial, hasUv0, hasUv1);
        }
        final var lost = EnumSet.noneOf(GeometryFeature.class);
        final var strength = Math.max(1.0f, emissiveStrength(material));
        final var json = build(material, material, new boolean[]{hasUv0, hasUv1},
                new Animated(strength, false, false, false), lost);
        return new Registration(materialIndexOf(json), lost);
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
        return List.copyOf(materials);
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
     * Sets which scene materials have their factors animated, so that those are written even when they have the
     * default value, because a pointer of an animation must refer to a property of the document. It must be called
     * before registering any material.
     *
     * @param baseColors     indices of the materials whose base color factor is animated.
     * @param emissiveColors indices of the materials whose emissive factor is animated.
     */
    void setAnimatedFactors(final Set<Integer> baseColors, final Set<Integer> emissiveColors) {
        animatedBaseColors.addAll(baseColors);
        animatedEmissiveColors.addAll(emissiveColors);
    }

    /**
     * Registers the use of a scene material, adding a variant if its JSON differs from the entries that it has.
     *
     * @param sceneMaterial index of the material in the scene.
     * @param hasUv0        true if there is a first set of texture coordinates.
     * @param hasUv1        true if there is a second set of texture coordinates.
     * @return index of the entry and the features that have been lost.
     */
    private Registration registerScene(final int sceneMaterial, final boolean hasUv0, final boolean hasUv1) {
        final var entry = sceneEntries.get(sceneMaterial);
        final var lost = EnumSet.noneOf(GeometryFeature.class);
        final var animated = new Animated(entry.strength(), entry.translucent(),
                animatedBaseColors.contains(sceneMaterial), animatedEmissiveColors.contains(sceneMaterial));
        final var json = build(entry.material(), entry.shared(), new boolean[]{hasUv0, hasUv1}, animated, lost);
        var index = entry.indices().get(json);
        if (index == null) {
            if (entry.indices().isEmpty()) {
                index = sceneMaterial;
                materials.set(index, json);
            } else {
                index = materials.size();
                materials.add(json);
            }
            entry.indices().put(json, index);
        }
        return new Registration(index, lost);
    }

    /**
     * Builds the JSON of a material, registering the textures that it uses.
     *
     * @param material    material to be written. It is never modified.
     * @param shared      material whose texture maps limit those that are written.
     * @param uvs         availability of the sets of texture coordinates.
     * @param animated    what the animations of the material need.
     * @param lost        set where lost features are added.
     * @return JSON of the material.
     */
    private String build(final Material material, final Material shared, final boolean[] uvs, final Animated animated,
                         final Set<GeometryFeature> lost) {
        final var strength = animated.strength();
        final var phong = hasPhongProperty(material);
        if (phong) {
            // the conversion from Phong is an approximation
            lost.add(GeometryFeature.MATERIALS);
        }
        final var source = withDerivedPbr(material);
        final var maps = shared == material ? source : withDerivedPbr(shared);
        final var written = new ArrayList<String>();

        final var json = new StringBuilder(OPEN_BRACE);
        var first = true;
        final var name = nameOf(material);
        if (name != null) {
            json.append("\"name\":").append(quote(name));
            first = false;
        }

        var pbr = buildPbr(source, maps, uvs, lost, written);
        if (animated.baseColor()) {
            pbr = withBaseColorFactor(pbr, source);
        }
        if (pbr != null) {
            first = append(json, first, "\"pbrMetallicRoughness\":" + pbr);
        }
        final var normal = textureInfo(kept(source.getNormalTextureMap(), maps.getNormalTextureMap()),
                uvs, lost, written);
        if (normal != null) {
            first = append(json, first, "\"normalTexture\":" + normal);
        }
        final var occlusion = textureInfo(kept(source.getOcclusionTextureMap(), maps.getOcclusionTextureMap()),
                uvs, lost, written);
        if (occlusion != null) {
            first = append(json, first, "\"occlusionTexture\":" + occlusion);
        }
        final var emissiveMap = textureInfo(kept(source.getEmissiveTextureMap(), maps.getEmissiveTextureMap()),
                uvs, lost, written);
        if (emissiveMap != null) {
            first = append(json, first, "\"emissiveTexture\":" + emissiveMap);
        }
        var emissive = buildEmissive(source, emissiveMap != null, strength);
        if (emissive == null && animated.emissiveColor()) {
            emissive = "[0.0,0.0,0.0]";
        }
        if (emissive != null) {
            first = append(json, first, "\"emissiveFactor\":" + emissive);
        }
        // an animated opacity is only seen if the material is blended
        final var alphaMode = animated.translucent() && !material.isAlphaModeAvailable() ? AlphaMode.BLEND
                : source.getAlphaMode();
        if (alphaMode != null && alphaMode != AlphaMode.OPAQUE) {
            first = append(json, first, "\"alphaMode\":" + quote(alphaMode.name()));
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
        if (strength > 1.0f) {
            written.add(GLTFFormat.EXT_EMISSIVE_STRENGTH);
            first = append(json, first, "\"extensions\":{\"" + GLTFFormat.EXT_EMISSIVE_STRENGTH
                    + "\":{\"emissiveStrength\":" + number(strength) + "}}");
        }
        checkUnsupportedMaps(source, lost);
        json.append('}');

        extensionsUsed.addAll(written);
        return json.toString();
    }

    /**
     * Builds the JSON of the metallic-roughness section.
     *
     * @param source  material with PBR fields.
     * @param maps    material whose texture maps limit those that are written.
     * @param uvs     availability of the sets of texture coordinates.
     * @param lost    set where lost features are added.
     * @param written list where the used extensions are added.
     * @return JSON object, or null if the section is empty.
     */
    private String buildPbr(final Material source, final Material maps, final boolean[] uvs,
                            final Set<GeometryFeature> lost, final List<String> written) {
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
        final var baseMap = textureInfo(
                kept(source.getBaseColorTextureMap(), maps.getBaseColorTextureMap()), uvs, lost, written);
        if (baseMap != null) {
            first = append(json, first, "\"baseColorTexture\":" + baseMap);
        }
        if (source.isMetallicFactorAvailable()) {
            first = append(json, first, "\"metallicFactor\":" + number(clamp(source.getMetallicFactor())));
        }
        if (source.isRoughnessFactorAvailable()) {
            first = append(json, first, "\"roughnessFactor\":" + number(clamp(source.getRoughnessFactor())));
        }
        final var metallicRoughness = metallicRoughnessInfo(source, maps, uvs, lost, written);
        if (metallicRoughness != null) {
            first = append(json, first, "\"metallicRoughnessTexture\":" + metallicRoughness);
        }
        if (first) {
            return null;
        }
        return json.append('}').toString();
    }

    /**
     * Adds a white base color factor, which is the default one, to a metallic-roughness section without one.
     *
     * @param pbr    JSON of the section, or null.
     * @param source material with PBR fields.
     * @return JSON of the section.
     */
    private static String withBaseColorFactor(final String pbr, final Material source) {
        if (MaterialColors.baseColorToWrite(source) != null) {
            return pbr;
        }
        final var factor = "{\"baseColorFactor\":[1.0,1.0,1.0,1.0]";
        return pbr == null ? factor + '}' : factor + COMMA + pbr.substring(1);
    }

    /**
     * Builds the JSON of the metallic-roughness texture. glTF needs both maps in one image, so maps with different
     * images, or only one of them, are lost.
     *
     * @param source  material with PBR fields.
     * @param maps    material whose texture maps limit those that are written.
     * @param uvs     availability of the sets of texture coordinates.
     * @param lost    set where lost features are added.
     * @param written list where the used extensions are added.
     * @return JSON object, or null if there is nothing to write.
     */
    private String metallicRoughnessInfo(final Material source, final Material maps, final boolean[] uvs,
                                         final Set<GeometryFeature> lost, final List<String> written) {
        final var metallic = kept(source.getMetallicTextureMap(), maps.getMetallicTextureMap());
        final var roughness = kept(source.getRoughnessTextureMap(), maps.getRoughnessTextureMap());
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
     * @param source   material with PBR fields.
     * @param hasMap   true if the emissive map has been written.
     * @param strength emissive strength, by which the color is divided.
     * @return JSON array, or null if there is nothing to write.
     */
    private static String buildEmissive(final Material source, final boolean hasMap, final float strength) {
        var color = MaterialColors.emissiveColorToWrite(source);
        if (color == null) {
            if (!hasMap) {
                return null;
            }
            // the map is emitted as it is at rest
            color = new float[]{1.0f, 1.0f, 1.0f};
        }
        return OPEN_BRACKET + number(clamp(color[0] / strength)) + COMMA + number(clamp(color[1] / strength)) + COMMA
                + number(clamp(color[2] / strength)) + CLOSE_BRACKET;
    }

    /**
     * Gets a material with its PBR fields derived from the Phong ones, if it has any.
     *
     * @param material material, which is not modified.
     * @return temporary material, or the same one if it has no Phong property.
     */
    private static Material withDerivedPbr(final Material material) {
        return hasPhongProperty(material) ? withPbr(material) : material;
    }

    /**
     * Gets a texture map only if the material that limits the maps has it too.
     *
     * @param texture texture map of the material being written.
     * @param limit   texture map of the limiting material.
     * @return texture, or null if there is no limiting one.
     */
    private static Texture kept(final Texture texture, final Texture limit) {
        return limit != null ? texture : null;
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
     * Gets the index of a material that is not in the scene, adding it if it is new.
     *
     * @param json JSON of the material.
     * @return index of the material.
     */
    private int materialIndexOf(final String json) {
        return materialIndices.computeIfAbsent(json, k -> {
            materials.add(k);
            return materials.size() - 1;
        });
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

    /**
     * What the animations of a material need in its JSON.
     *
     * @param strength      emissive strength, not below 1.
     * @param translucent   true if an animated opacity goes below 1.
     * @param baseColor     true if the base color factor is animated.
     * @param emissiveColor true if the emissive factor is animated.
     */
    private record Animated(float strength, boolean translucent, boolean baseColor, boolean emissiveColor) {
    }

    /**
     * A material of the scene and the entries that it has in the document.
     *
     * @param material    material whose values are written.
     * @param shared      material that chunks use.
     * @param strength    emissive strength, not below 1.
     * @param translucent true if an animated opacity goes below 1.
     * @param indices     index of each entry by its JSON, in order of addition.
     */
    private record SceneMaterial(Material material, Material shared, float strength, boolean translucent,
                                 Map<String, Integer> indices) {
    }
}
