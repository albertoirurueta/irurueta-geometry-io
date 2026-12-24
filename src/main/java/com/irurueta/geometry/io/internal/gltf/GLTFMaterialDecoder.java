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
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.Illumination;
import com.irurueta.geometry.io.Material;
import com.irurueta.geometry.io.MaterialConverter;
import com.irurueta.geometry.io.Texture;
import com.irurueta.geometry.io.TextureWrapMode;
import com.irurueta.geometry.io.internal.core.SRGBColors;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Converts the materials of a glTF document into {@link Material} instances. It reads what {@link GLTFMaterialWriter}
 * writes, and also the materials written by other tools.
 * <p>
 * The decoder does not parse JSON: it takes the already parsed elements of the document as the records of this class
 * ({@link MaterialData}, {@link TextureInfo}, {@link Image}, {@link Sampler} and {@link TextureData}), so it does not
 * depend on how the document is parsed. Indices that are -1 mean that the property is not present.
 * <p>
 * Rules:
 * <ul>
 *     <li>The defaults of glTF are set explicitly: base color (1, 1, 1, 1), metallic and roughness 1, emissive
 *     (0, 0, 0), alpha mode {@code OPAQUE}, alpha cutoff 0.5 and single sided.</li>
 *     <li>Each map gets its own {@link Texture}, because its sampling can differ. Its id is the index of the image,
 *     and its file name the percent-decoded URI of an external image. An image stored in a buffer view or in a data
 *     URI has no file name. A remote URI is kept as the name. The metallic and roughness maps are two textures with
 *     the same id, because glTF holds both in one image (roughness in green and metallic in blue).</li>
 *     <li>Scale and offset come from {@code KHR_texture_transform}. As the library keeps V with its origin at the
 *     bottom and glTF at the top, the offset of V is converted back ({@code 1 - scaleV - offsetV}). A rotation cannot
 *     be held by {@link Texture}, so it is ignored. The {@code texCoord} of the transform overrides that of the
 *     reference.</li>
 *     <li>A map that uses a set of texture coordinates other than 0 or 1, or whose texture has no image, cannot be
 *     held and is ignored.</li>
 *     <li>{@code KHR_materials_emissive_strength}: the emissive factor is multiplied by the strength.</li>
 *     <li>{@code KHR_materials_unlit}: the illumination is {@link Illumination#COLOR_AND_AMBIENT_OFF}, which is the
 *     constant color of the material.</li>
 *     <li>{@code KHR_materials_pbrSpecularGlossiness}: it replaces the base color (diffuse factor and texture), and
 *     sets the metallic factor to 0 and the roughness to {@code 1 - glossiness}. It also fills the Phong fields:
 *     diffuse color and map, specular color and map (its image has the glossiness in alpha) and the specular
 *     coefficient {@code 2 / roughness^4 - 2}, as {@link MaterialConverter} does.</li>
 *     <li>The scale of the normal map, the strength of the occlusion map, and the other {@code KHR_materials_*}
 *     extensions are ignored, because {@link Material} cannot hold them.</li>
 * </ul>
 * This class is kept apart from {@link MaterialConverter} because it reads the structures of glTF, which are only
 * meaningful here.
 */
public class GLTFMaterialDecoder {

    /**
     * Default alpha cutoff of glTF.
     */
    private static final float DEFAULT_ALPHA_CUTOFF = 0.5f;

    /**
     * Number of components of a color.
     */
    private static final int RGB = 3;

    /**
     * Largest roughness, which is 1 (a glossiness of 0).
     */
    private static final float MAX_ROUGHNESS = 1.0f;

    /**
     * Exponent of the roughness in the conversion to a specular coefficient.
     */
    private static final int ROUGHNESS_POWER = 4;

    /**
     * Offset of the specular coefficient in the conversion from roughness.
     */
    private static final float COEFFICIENT_OFFSET = 2.0f;

    /**
     * Largest specular coefficient, as in {@link MaterialConverter}.
     */
    private static final float MAX_SPECULAR_COEFFICIENT = 1000.0f;

    /**
     * Radix of the percent encoding.
     */
    private static final int HEX_RADIX = 16;

    /**
     * Length of a percent escape (the percent sign and two digits).
     */
    private static final int ESCAPE_LENGTH = 3;

    /**
     * Images of the document.
     */
    private final List<Image> images;

    /**
     * Samplers of the document.
     */
    private final List<Sampler> samplers;

    /**
     * Textures of the document.
     */
    private final List<TextureData> textures;

    /**
     * Constructor.
     *
     * @param images   images of the document.
     * @param samplers samplers of the document.
     * @param textures textures of the document.
     * @throws IllegalArgumentException if any list is null.
     */
    public GLTFMaterialDecoder(final List<Image> images, final List<Sampler> samplers,
            final List<TextureData> textures) {
        if (images == null || samplers == null || textures == null) {
            throw new IllegalArgumentException("lists must not be null");
        }
        this.images = List.copyOf(images);
        this.samplers = List.copyOf(samplers);
        this.textures = List.copyOf(textures);
    }

    /**
     * Converts a glTF material.
     *
     * @param data parsed material.
     * @return material, with the defaults of glTF set explicitly.
     * @throws GeometryDataException if an index of a texture, sampler or image is out of range, or a URI is badly
     *                               encoded.
     */
    public Material read(final MaterialData data) throws GeometryDataException {
        final var material = new Material();
        applyDefaults(material);

        final var base = data.baseColorFactor();
        if (base != null) {
            material.setBaseColor(base.get(0), base.get(1), base.get(2), base.get(RGB));
        }
        if (data.metallicFactor() != null) {
            material.setMetallicFactor(data.metallicFactor());
        }
        if (data.roughnessFactor() != null) {
            material.setRoughnessFactor(data.roughnessFactor());
        }
        if (data.alphaCutoff() != null) {
            material.setAlphaCutoff(data.alphaCutoff());
        }
        if (data.alphaMode() != null) {
            material.setAlphaMode(alphaModeOf(data.alphaMode()));
        }
        material.setDoubleSided(data.doubleSided());

        final var emissive = data.emissiveFactor();
        if (emissive != null) {
            final var strength = data.emissiveStrength() != null ? data.emissiveStrength() : 1.0f;
            material.setEmissiveColor(emissive.get(0) * strength, emissive.get(1) * strength,
                    emissive.get(2) * strength);
        }

        material.setBaseColorTextureMap(textureOf(data.baseColorTexture()));
        final var metallicRoughness = data.metallicRoughnessTexture();
        material.setMetallicTextureMap(textureOf(metallicRoughness));
        material.setRoughnessTextureMap(textureOf(metallicRoughness));
        material.setNormalTextureMap(textureOf(data.normalTexture()));
        material.setOcclusionTextureMap(textureOf(data.occlusionTexture()));
        material.setEmissiveTextureMap(textureOf(data.emissiveTexture()));

        if (data.unlit()) {
            material.setIllumination(Illumination.COLOR_AND_AMBIENT_OFF);
        }
        if (data.specularGlossiness() != null) {
            applySpecularGlossiness(material, data.specularGlossiness());
        }
        return material;
    }

    /**
     * Gets the file name that the textures of an image have. The same name identifies the image when it is delivered,
     * so that a writer can relate both.
     *
     * @param uri URI of the image as written in the file, or null.
     * @return decoded URI, or null if the image is stored in the file (in a buffer view or in a data URI).
     * @throws GeometryDataException if the URI has a malformed escape.
     */
    public static String fileNameOf(final String uri) throws GeometryDataException {
        return uri == null || uri.startsWith(GLTFFormat.DATA_URI_PREFIX) ? null : decode(uri);
    }

    /**
     * Decodes a percent-encoded URI. Unlike a form decoder, a plus sign is kept.
     *
     * @param uri encoded URI.
     * @return decoded text, from UTF-8.
     * @throws GeometryDataException if an escape is incomplete or is not hexadecimal.
     */
    static String decode(final String uri) throws GeometryDataException {
        if (uri.indexOf('%') < 0) {
            return uri;
        }
        final var bytes = uri.getBytes(StandardCharsets.UTF_8);
        final var out = new ByteArrayOutputStream(bytes.length);
        var i = 0;
        while (i < bytes.length) {
            if (bytes[i] != '%') {
                out.write(bytes[i]);
                i++;
                continue;
            }
            if (i + ESCAPE_LENGTH > bytes.length) {
                throw new GeometryDataException("incomplete percent escape in URI: " + uri);
            }
            final var high = Character.digit(bytes[i + 1], HEX_RADIX);
            final var low = Character.digit(bytes[i + 2], HEX_RADIX);
            if (high < 0 || low < 0) {
                throw new GeometryDataException("invalid percent escape in URI: " + uri);
            }
            out.write(high * HEX_RADIX + low);
            i += ESCAPE_LENGTH;
        }
        return out.toString(StandardCharsets.UTF_8);
    }

    /**
     * Sets the defaults of glTF in a material.
     *
     * @param material material to be updated.
     */
    private static void applyDefaults(final Material material) {
        material.setBaseColor(1.0f, 1.0f, 1.0f, 1.0f);
        material.setMetallicFactor(1.0f);
        material.setRoughnessFactor(1.0f);
        material.setEmissiveColor(0.0f, 0.0f, 0.0f);
        material.setAlphaMode(AlphaMode.OPAQUE);
        material.setAlphaCutoff(DEFAULT_ALPHA_CUTOFF);
        material.setDoubleSided(false);
    }

    /**
     * Applies the specular-glossiness extension, which replaces the metallic-roughness workflow.
     *
     * @param material material to be updated.
     * @param extension parsed extension.
     * @throws GeometryDataException if a texture cannot be resolved.
     */
    private void applySpecularGlossiness(final Material material, final SpecularGlossiness extension)
            throws GeometryDataException {
        final var diffuse = extension.diffuseFactor();
        final var red = diffuse != null ? diffuse.get(0) : 1.0f;
        final var green = diffuse != null ? diffuse.get(1) : 1.0f;
        final var blue = diffuse != null ? diffuse.get(2) : 1.0f;
        final var alpha = diffuse != null ? diffuse.get(RGB) : 1.0f;
        final var glossiness = extension.glossinessFactor() != null ? extension.glossinessFactor() : 1.0f;
        final var roughness = Math.min(Math.max(MAX_ROUGHNESS - glossiness, 0.0f), MAX_ROUGHNESS);

        material.setBaseColor(red, green, blue, alpha);
        material.setMetallicFactor(0.0f);
        material.setRoughnessFactor(roughness);
        material.setMetallicTextureMap(null);
        material.setRoughnessTextureMap(null);
        final var diffuseMap = textureOf(extension.diffuseTexture());
        material.setBaseColorTextureMap(diffuseMap);

        material.setDiffuseColor(SRGBColors.toSrgb(red), SRGBColors.toSrgb(green),
                SRGBColors.toSrgb(blue));
        material.setDiffuseTextureMap(textureOf(extension.diffuseTexture()));

        final var specular = extension.specularFactor();
        material.setSpecularColor(SRGBColors.toSrgb(specular != null ? specular.get(0) : 1.0f),
                SRGBColors.toSrgb(specular != null ? specular.get(1) : 1.0f),
                SRGBColors.toSrgb(specular != null ? specular.get(2) : 1.0f));
        material.setSpecularTextureMap(textureOf(extension.specularGlossinessTexture()));
        final var coefficient = roughness <= 0.0f ? MAX_SPECULAR_COEFFICIENT
                : COEFFICIENT_OFFSET / (float) Math.pow(roughness, ROUGHNESS_POWER) - COEFFICIENT_OFFSET;
        material.setSpecularCoefficient(Math.min(Math.max(coefficient, 0.0f), MAX_SPECULAR_COEFFICIENT));
    }

    /**
     * Converts a texture reference into a texture.
     *
     * @param info reference, which can be null.
     * @return texture, or null if there is no reference or the map cannot be held.
     * @throws GeometryDataException if an index is out of range or the URI is badly encoded.
     */
    private Texture textureOf(final TextureInfo info) throws GeometryDataException {
        if (info == null) {
            return null;
        }
        if (info.index() < 0 || info.index() >= textures.size()) {
            throw new GeometryDataException("texture index out of range: " + info.index());
        }
        final var data = textures.get(info.index());
        if (data.source() < 0) {
            return null;
        }
        if (data.source() >= images.size()) {
            throw new GeometryDataException("image index out of range: " + data.source());
        }
        final var transform = info.transform();
        final var set = transform != null && transform.texCoord() >= 0 ? transform.texCoord() : info.texCoord();
        if (set < 0 || set > 1) {
            return null;
        }

        final var fileName = fileNameOf(images.get(data.source()).uri());
        final var texture = fileName == null ? new Texture(data.source()) : new Texture(fileName, data.source());
        texture.setTextureCoordinatesSet(set);
        if (transform != null) {
            texture.setScaleU(transform.scaleU());
            texture.setScaleV(transform.scaleV());
            texture.setOffsetU(transform.offsetU());
            texture.setOffsetV(1.0f - transform.scaleV() - transform.offsetV());
        }
        if (data.sampler() >= 0) {
            if (data.sampler() >= samplers.size()) {
                throw new GeometryDataException("sampler index out of range: " + data.sampler());
            }
            final var sampler = samplers.get(data.sampler());
            texture.setWrapModeU(wrapModeOf(sampler.wrapS()));
            texture.setWrapModeV(wrapModeOf(sampler.wrapT()));
        }
        return texture;
    }

    /**
     * Gets the wrap mode of a glTF value.
     *
     * @param value glTF value. Any unknown one is the default, repeat.
     * @return wrap mode.
     */
    private static TextureWrapMode wrapModeOf(final int value) {
        return switch (value) {
            case GLTFFormat.WRAP_CLAMP_TO_EDGE -> TextureWrapMode.CLAMP_TO_EDGE;
            case GLTFFormat.WRAP_MIRRORED_REPEAT -> TextureWrapMode.MIRRORED_REPEAT;
            default -> TextureWrapMode.REPEAT;
        };
    }

    /**
     * Gets the alpha mode of its glTF name.
     *
     * @param name name of the mode. Any unknown one is {@code OPAQUE}.
     * @return alpha mode.
     */
    private static AlphaMode alphaModeOf(final String name) {
        return switch (name) {
            case GLTFFormat.ALPHA_MASK -> AlphaMode.MASK;
            case GLTFFormat.ALPHA_BLEND -> AlphaMode.BLEND;
            default -> AlphaMode.OPAQUE;
        };
    }

    /**
     * Image of the document.
     *
     * @param uri URI of the image, still encoded, or null if the image is stored in a buffer view.
     */
    public record Image(String uri) {
    }

    /**
     * Sampler of the document.
     *
     * @param wrapS glTF wrap mode of U.
     * @param wrapT glTF wrap mode of V.
     */
    public record Sampler(int wrapS, int wrapT) {
    }

    /**
     * Texture of the document.
     *
     * @param source  index of the image, or -1 if it has none.
     * @param sampler index of the sampler, or -1 if it has none (repeat in both directions).
     */
    public record TextureData(int source, int sampler) {
    }

    /**
     * Values of {@code KHR_texture_transform}. The rotation is not included, because it is ignored.
     *
     * @param offsetU offset of U.
     * @param offsetV offset of V, with the origin at the top.
     * @param scaleU  scale of U.
     * @param scaleV  scale of V.
     * @param texCoord set of texture coordinates that overrides that of the reference, or -1 to keep it.
     */
    public record TextureTransform(float offsetU, float offsetV, float scaleU, float scaleV, int texCoord) {
    }

    /**
     * Reference to a texture made by a material.
     *
     * @param index     index of the texture.
     * @param texCoord  set of texture coordinates.
     * @param transform texture transform, or null if the reference has none.
     */
    public record TextureInfo(int index, int texCoord, TextureTransform transform) {
    }

    /**
     * Values of {@code KHR_materials_pbrSpecularGlossiness}.
     *
     * @param diffuseFactor             red, green, blue and alpha, or null for the default (1, 1, 1, 1).
     * @param diffuseTexture            diffuse map, or null.
     * @param specularFactor            red, green and blue, or null for the default (1, 1, 1).
     * @param glossinessFactor          glossiness, or null for the default (1).
     * @param specularGlossinessTexture specular and glossiness map, or null.
     */
    public record SpecularGlossiness(List<Float> diffuseFactor, TextureInfo diffuseTexture, List<Float> specularFactor,
                              Float glossinessFactor, TextureInfo specularGlossinessTexture) {

        /**
         * Constructor that copies the lists.
         */
        public SpecularGlossiness {
            diffuseFactor = diffuseFactor != null ? List.copyOf(diffuseFactor) : null;
            specularFactor = specularFactor != null ? List.copyOf(specularFactor) : null;
        }
    }

    /**
     * Parsed material. Null values mean that the property is not present, and the default is used.
     *
     * @param baseColorFactor            red, green, blue and alpha, or null.
     * @param baseColorTexture           base color map, or null.
     * @param metallicFactor             metallic factor, or null.
     * @param roughnessFactor            roughness factor, or null.
     * @param metallicRoughnessTexture   map of metallic and roughness, or null.
     * @param normalTexture              normal map, or null.
     * @param occlusionTexture           occlusion map, or null.
     * @param emissiveTexture            emissive map, or null.
     * @param emissiveFactor             red, green and blue, or null.
     * @param alphaMode                  name of the alpha mode, or null.
     * @param alphaCutoff                alpha cutoff, or null.
     * @param doubleSided                true if the material is double sided.
     * @param emissiveStrength           value of {@code KHR_materials_emissive_strength}, or null.
     * @param unlit                      true if {@code KHR_materials_unlit} is present.
     * @param specularGlossiness         {@code KHR_materials_pbrSpecularGlossiness}, or null.
     */
    public record MaterialData(List<Float> baseColorFactor, TextureInfo baseColorTexture, Float metallicFactor,
                        Float roughnessFactor, TextureInfo metallicRoughnessTexture, TextureInfo normalTexture,
                        TextureInfo occlusionTexture, TextureInfo emissiveTexture, List<Float> emissiveFactor,
                        String alphaMode, Float alphaCutoff, boolean doubleSided, Float emissiveStrength,
                        boolean unlit, SpecularGlossiness specularGlossiness) {

        /**
         * Constructor that copies the lists.
         */
        public MaterialData {
            baseColorFactor = baseColorFactor != null ? List.copyOf(baseColorFactor) : null;
            emissiveFactor = emissiveFactor != null ? List.copyOf(emissiveFactor) : null;
        }
    }
}
