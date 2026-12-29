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
package com.irurueta.geometry.io.internal.collada;

import com.irurueta.geometry.io.Material;
import com.irurueta.geometry.io.Texture;
import com.irurueta.geometry.io.internal.collada.COLLADAModel.Effect;
import com.irurueta.geometry.io.internal.collada.COLLADAModel.Property;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * Builds the {@link Material} of the materials of a {@link COLLADAModel}, from the common profile of their effects
 * ({@code phong}, {@code blinn}, {@code lambert} and {@code constant}). Materials are built once and cached.
 * <ul>
 *     <li>Ambient, diffuse and specular colors (0 to 1) are stored as colors of 0 to 255, and the emission as the
 *     emissive color.</li>
 *     <li>The shininess is the specular coefficient.</li>
 *     <li>The transparency is stored as the percentage of transparency, as the 3DS reader does. With
 *     {@code opaque="A_ONE"} (the default) the opacity is the alpha of {@code transparent} times
 *     {@code transparency}; with {@code RGB_ZERO} it is one minus the luminance of {@code transparent} times
 *     {@code transparency}.</li>
 *     <li>Only the diffuse texture is read: {@code texture} refers to a sampler (or to an image), which refers to a
 *     surface (COLLADA 1.4) or to an image (1.5), whose {@code init_from} is percent-decoded. A relative path is kept,
 *     and only the file name of an absolute path or URI is used, because the image is searched next to the
 *     document.</li>
 * </ul>
 * This class is not thread safe.
 */
final class COLLADAMaterialBuilder {

    /**
     * Value of {@code opaque} that takes the transparency from the color of {@code transparent}.
     */
    static final String RGB_ZERO = "RGB_ZERO";

    /**
     * Maximum value of a color component of a material.
     */
    private static final float MAX_COLOR = 255.0f;

    /**
     * Number of components of a color without alpha.
     */
    private static final int RGB_COMPONENTS = 3;

    /**
     * Number of components of a color with alpha.
     */
    private static final int RGBA_COMPONENTS = 4;

    /**
     * Index of the alpha component.
     */
    private static final int ALPHA = 3;

    /**
     * Percentage of a whole.
     */
    private static final float PERCENT = 100.0f;

    /**
     * Weight of red in the luminance.
     */
    private static final float LUMA_RED = 0.212671f;

    /**
     * Weight of green in the luminance.
     */
    private static final float LUMA_GREEN = 0.715160f;

    /**
     * Weight of blue in the luminance.
     */
    private static final float LUMA_BLUE = 0.072169f;

    /**
     * Scheme of the URIs of files.
     */
    private static final String FILE_SCHEME = "file:";

    /**
     * Limit of the code points of ASCII.
     */
    private static final int ASCII_LIMIT = 128;

    /**
     * Radix of the digits of a percent escape.
     */
    private static final int HEX_RADIX = 16;

    /**
     * Length of a percent escape.
     */
    private static final int ESCAPE_LENGTH = 3;

    /**
     * Document whose materials are built.
     */
    private final COLLADAModel model;

    /**
     * Materials already built, by identifier of the material. A value is null if there is no material.
     */
    private final Map<String, Material> built = new HashMap<>();

    /**
     * Identifier of the next material.
     */
    private int nextId;

    /**
     * Constructor.
     *
     * @param model document whose materials are built.
     */
    COLLADAMaterialBuilder(final COLLADAModel model) {
        this.model = model;
    }

    /**
     * Gets the material of an identifier.
     *
     * @param materialId identifier of a material of the library of materials.
     * @return the material, which is the same instance every time; or null if the material or its effect do not
     * exist.
     */
    Material build(final String materialId) {
        if (built.containsKey(materialId)) {
            return built.get(materialId);
        }
        final var effectId = model.getMaterialEffects().get(materialId);
        final var effect = effectId != null ? model.getEffects().get(effectId) : null;
        Material material = null;
        if (effect != null) {
            material = create(effect);
        }
        built.put(materialId, material);
        return material;
    }

    /**
     * Gets the file name of an image reference.
     *
     * @param reference text of {@code init_from}.
     * @return percent-decoded relative path, or the file name of an absolute path or URI; null if there is none.
     */
    static String fileNameOf(final String reference) {
        if (reference == null) {
            return null;
        }
        final var decoded = decode(reference.trim());
        var name = decoded;
        if (isAbsolute(decoded)) {
            name = decoded.substring(Math.max(Math.max(decoded.lastIndexOf('/'), decoded.lastIndexOf('\\')),
                    decoded.lastIndexOf(':')) + 1);
        } else if (decoded.startsWith("./")) {
            name = decoded.substring(2);
        }
        return name.isEmpty() ? null : name;
    }

    /**
     * Gets the color of a property.
     *
     * @param effect effect.
     * @param name   name of the property.
     * @return 4 values (red, green, blue and alpha), or null if the property is not a color.
     */
    static float[] colorOf(final Effect effect, final String name) {
        final var value = valueOf(effect, effect.properties().get(name));
        if (value == null || value.length < RGB_COMPONENTS) {
            return null;
        }
        final var result = new float[RGBA_COMPONENTS];
        result[ALPHA] = 1.0f;
        System.arraycopy(value, 0, result, 0, Math.min(value.length, RGBA_COMPONENTS));
        return result;
    }

    /**
     * Gets the number of a property.
     *
     * @param effect effect.
     * @param name   name of the property.
     * @return value, or null if the property is not a number.
     */
    static Float floatOf(final Effect effect, final String name) {
        final var value = valueOf(effect, effect.properties().get(name));
        return value != null && value.length == 1 ? value[0] : null;
    }

    /**
     * Gets the luminance of a color, which with {@link #RGB_ZERO} gives its amount of transparency.
     *
     * @param color color with at least red, green and blue.
     * @return luminance.
     */
    static float luminance(final float[] color) {
        return LUMA_RED * color[0] + LUMA_GREEN * color[1] + LUMA_BLUE * color[2];
    }

    /**
     * Creates the material of an effect.
     *
     * @param effect effect.
     * @return material.
     */
    private Material create(final Effect effect) {
        final var id = nextId++;
        final var material = new Material();
        material.setId(id);

        final var ambient = colorOf(effect, COLLADAModel.AMBIENT);
        if (ambient != null) {
            material.setAmbientColor(toByte(ambient[0]), toByte(ambient[1]), toByte(ambient[2]));
        }
        final var diffuse = colorOf(effect, COLLADAModel.DIFFUSE);
        if (diffuse != null) {
            material.setDiffuseColor(toByte(diffuse[0]), toByte(diffuse[1]), toByte(diffuse[2]));
        }
        final var specular = colorOf(effect, COLLADAModel.SPECULAR);
        if (specular != null) {
            material.setSpecularColor(toByte(specular[0]), toByte(specular[1]), toByte(specular[2]));
        }
        final var emission = colorOf(effect, COLLADAModel.EMISSION);
        if (emission != null) {
            material.setEmissiveColor(emission[0], emission[1], emission[2]);
        }
        final var shininess = floatOf(effect, COLLADAModel.SHININESS);
        if (shininess != null) {
            material.setSpecularCoefficient(shininess);
        }
        final var percentage = transparencyOf(effect);
        if (percentage >= 0) {
            material.setTransparency((short) percentage);
        }
        final var name = textureNameOf(effect);
        if (name != null) {
            material.setDiffuseTextureMap(new Texture(name, id));
        }
        return material;
    }

    /**
     * Computes the percentage of transparency.
     *
     * @param effect effect.
     * @return percentage from 0 to 100, or -1 if the effect says nothing about transparency.
     */
    private static int transparencyOf(final Effect effect) {
        final var transparent = colorOf(effect, COLLADAModel.TRANSPARENT);
        final var transparency = floatOf(effect, COLLADAModel.TRANSPARENCY);
        if (transparent == null && transparency == null) {
            return -1;
        }
        final var amount = transparency != null ? transparency : 1.0f;
        final float opacity;
        if (RGB_ZERO.equals(effect.opaque())) {
            final var luminance = transparent == null ? 0.0f : luminance(transparent);
            opacity = 1.0f - luminance * amount;
        } else {
            final var alpha = transparent == null ? 1.0f : transparent[ALPHA];
            opacity = alpha * amount;
        }
        return Math.round(Math.max(0.0f, Math.min(1.0f, 1.0f - opacity)) * PERCENT);
    }

    /**
     * Gets the numbers of a property, following a reference to a parameter.
     *
     * @param effect   effect.
     * @param property property, or null.
     * @return numbers, or null if there are none.
     */
    private static float[] valueOf(final Effect effect, final Property property) {
        if (property == null) {
            return null;
        }
        if (property.value() != null) {
            return property.value();
        }
        if (property.param() != null) {
            final var param = effect.params().get(property.param());
            return param != null ? param.value() : null;
        }
        return null;
    }

    /**
     * Gets the name of the file of the diffuse texture.
     *
     * @param effect effect.
     * @return name of the file, or null if there is no diffuse texture or its image is not known.
     */
    private String textureNameOf(final Effect effect) {
        final var property = effect.properties().get(COLLADAModel.DIFFUSE);
        if (property == null || property.texture() == null) {
            return null;
        }
        final var image = imageOf(effect, property.texture());
        return image != null ? fileNameOf(model.getImages().get(image)) : null;
    }

    /**
     * Finds the identifier of the image of a texture. A name that is not a parameter is taken as the identifier of an
     * image, as many exporters write it.
     *
     * @param effect  effect.
     * @param texture value of {@code texture}.
     * @return identifier of the image.
     */
    private static String imageOf(final Effect effect, final String texture) {
        var param = effect.params().get(texture);
        if (param == null) {
            return texture;
        }
        if (param.samplerImage() != null) {
            return param.samplerImage();
        }
        if (param.samplerSource() != null) {
            param = effect.params().get(param.samplerSource());
        }
        return param != null ? param.surfaceImage() : null;
    }

    /**
     * Converts a color component to a byte.
     *
     * @param component value from 0 to 1.
     * @return value from 0 to 255.
     */
    private static short toByte(final float component) {
        return (short) Math.round(Math.max(0.0f, Math.min(1.0f, component)) * MAX_COLOR);
    }

    /**
     * Checks whether a reference is an absolute path or URI.
     *
     * @param reference decoded reference.
     * @return true if it has a scheme, or starts at the root of a drive or a network share.
     */
    private static boolean isAbsolute(final String reference) {
        return reference.startsWith("/") || reference.startsWith("\\") || reference.contains(":/")
                || reference.contains(":\\") || reference.regionMatches(true, 0, FILE_SCHEME, 0, FILE_SCHEME.length());
    }

    /**
     * Decodes the percent escapes of a text, which are bytes of UTF-8. Malformed escapes are kept.
     *
     * @param text text.
     * @return decoded text.
     */
    private static String decode(final String text) {
        if (text.indexOf('%') < 0) {
            return text;
        }
        final var out = new ByteArrayOutputStream(text.length());
        var i = 0;
        while (i < text.length()) {
            final var c = text.charAt(i);
            final var digits = c == '%' && i + ESCAPE_LENGTH <= text.length()
                    ? text.substring(i + 1, i + ESCAPE_LENGTH) : null;
            if (digits != null && isHex(digits.charAt(0)) && isHex(digits.charAt(1))) {
                out.write(Integer.parseInt(digits, HEX_RADIX));
                i += ESCAPE_LENGTH;
            } else {
                final var codePoint = text.codePointAt(i);
                final var bytes = new String(Character.toChars(codePoint)).getBytes(StandardCharsets.UTF_8);
                out.write(bytes, 0, bytes.length);
                i += Character.charCount(codePoint);
            }
        }
        return out.toString(StandardCharsets.UTF_8);
    }

    /**
     * Checks whether a character is a hexadecimal digit.
     *
     * @param c character.
     * @return true if it is one.
     */
    private static boolean isHex(final char c) {
        return Character.digit(c, HEX_RADIX) >= 0 && c < ASCII_LIMIT;
    }
}
