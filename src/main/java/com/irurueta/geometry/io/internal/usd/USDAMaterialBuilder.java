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
package com.irurueta.geometry.io.internal.usd;

import com.irurueta.geometry.io.AlphaMode;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.Material;
import com.irurueta.geometry.io.Texture;
import com.irurueta.geometry.io.TextureWrapMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Builds a {@link Material} from the shader network of a {@code Material} prim, with the inverse of the mapping of
 * {@link USDMaterialWriter}: it follows {@code outputs:surface} to a {@code UsdPreviewSurface} and from each of its
 * inputs to the {@code UsdUVTexture} that it reads (fed by a {@code UsdPrimvarReader_float2}, through a
 * {@code UsdTransform2d} when the texture has scale or offset).
 * <p>
 * The factor of a texture is what the writer put in the {@code scale} of its shader: the base color for the base color
 * map, the green channel for roughness, the blue channel for metallic and the color for the emissive map. A factor that
 * is the default (1) is not set, so a material that had none reads back without it.
 * <p>
 * A material whose only input is a {@code diffuseColor} that reads the {@code displayColor} primvar is the one that
 * the writer creates for chunks with vertex colors and no material: it is not a material, and the result is
 * {@code null}.
 * <p>
 * An input without default value has the value of its earliest time sample. The colours that a network animates are
 * given apart, by {@link #animationOf(USDAModel.Network)}.
 * <p>
 * The images are numbered in the order they are found: the identifier of the {@link Texture} of an image is its
 * position in {@link #getImages()}. Instances are not thread safe.
 */
final class USDAMaterialBuilder {

    /**
     * Number of values of a scale of 2D texture coordinates.
     */
    private static final int UV = 2;

    /**
     * Number of values of a color.
     */
    private static final int RGB = 3;

    /**
     * Number of values of a color with alpha.
     */
    private static final int RGBA = 4;

    /**
     * Position of the green component.
     */
    private static final int GREEN = 1;

    /**
     * Position of the blue component.
     */
    private static final int BLUE = 2;

    /**
     * Position of the alpha component.
     */
    private static final int ALPHA = 3;

    /**
     * Separator between a prim and an attribute in a path.
     */
    private static final char ATTRIBUTE_SEPARATOR = '.';

    /**
     * Description of the material prim in messages.
     */
    private static final String MATERIAL_PREFIX = "Material ";

    /**
     * Image numbers by asset path, in the order they are found.
     */
    private final Map<String, Integer> imageIds = new LinkedHashMap<>();

    /**
     * Gets the asset paths of the images found so far.
     *
     * @return asset paths, each one once, in the order they were found.
     */
    List<String> getImages() {
        return new ArrayList<>(imageIds.keySet());
    }

    /**
     * Builds the material of a network.
     *
     * @param network network of a {@code Material} prim.
     * @return the material, or null if it is the one of the chunks with vertex colors and no material.
     * @throws GeometryDataException if a texture reads a set of texture coordinates that is not supported.
     */
    Material build(final USDAModel.Network network) throws GeometryDataException {
        final var material = new Material();
        final var surface = surfaceOf(network);
        if (surface == null) {
            return material;
        }
        final var scope = new Scope(network);
        readBaseColor(surface, scope, material);
        readMetallicAndRoughness(surface, scope, material);
        readTextureOnly(surface, USDFormat.INPUT_NORMAL, scope, material::setNormalTextureMap);
        readTextureOnly(surface, USDFormat.INPUT_OCCLUSION, scope, material::setOcclusionTextureMap);
        readEmissive(surface, scope, material);
        if (scope.readsColors && !material.isPbrAvailable()) {
            return null;
        }
        if (scope.readsOpacity && !material.isAlphaModeAvailable()) {
            material.setAlphaMode(AlphaMode.BLEND);
        }
        return material;
    }

    /**
     * Gets the colours that a network animates: the base colour, the opacity, which is the alpha of the base colour,
     * and the emissive colour. An input that reads a texture or a primvar is not animated.
     *
     * @param network network of a {@code Material} prim.
     * @return the samples of the animated inputs, or null if none is animated.
     * @throws GeometryDataException if a sample has a wrong number of values.
     */
    ColorAnimation animationOf(final USDAModel.Network network) throws GeometryDataException {
        final var surface = surfaceOf(network);
        if (surface == null) {
            return null;
        }
        final var scope = new Scope(network);
        final var baseColor = animatedInput(surface, USDFormat.INPUT_DIFFUSE_COLOR, RGB, scope);
        final var opacity = animatedInput(surface, USDFormat.INPUT_OPACITY, 1, scope);
        final var emissive = animatedInput(surface, USDFormat.INPUT_EMISSIVE_COLOR, RGB, scope);
        return baseColor == null && opacity == null && emissive == null ? null
                : new ColorAnimation(baseColor, opacity, emissive);
    }

    /**
     * Finds the shader of the surface.
     *
     * @param network network of the material.
     * @return the {@code UsdPreviewSurface} that {@code outputs:surface} reads (or the first one of the material), or
     * null if there is none.
     */
    private static USDAModel.Shader surfaceOf(final USDAModel.Network network) {
        final var connected = network.surface() != null ? network.shaders().get(network.surface()) : null;
        if (connected != null) {
            return USDFormat.SHADER_PREVIEW_SURFACE.equals(connected.id()) ? connected : null;
        }
        return network.shaders().values().stream()
                .filter(shader -> USDFormat.SHADER_PREVIEW_SURFACE.equals(shader.id()))
                .min(Comparator.comparing(USDAModel.Shader::path))
                .orElse(null);
    }

    /**
     * Reads the base color, the opacity and the alpha mode.
     *
     * @param surface surface shader.
     * @param scope   scope of the material.
     * @param target  material that is filled.
     * @throws GeometryDataException if a texture is not supported.
     */
    private void readBaseColor(final USDAModel.Shader surface, final Scope scope, final Material target)
            throws GeometryDataException {
        final var source = scope.shaderRead(surface, USDFormat.INPUT_DIFFUSE_COLOR);
        if (source != null && USDFormat.SHADER_UV_TEXTURE.equals(source.id())) {
            target.setBaseColorTextureMap(textureOf(source, scope));
            final var factor = floats(source.value(USDFormat.INPUT_SCALE), RGBA);
            if (factor != null && !isAll(factor, 1.0f, RGBA)) {
                target.setBaseColor(factor[0], factor[GREEN], factor[BLUE], factor[ALPHA]);
            }
        } else if (source != null && USDFormat.SHADER_PRIMVAR_READER_FLOAT3.equals(source.id())) {
            scope.readsColors = true;
        } else if (source == null) {
            final var color = floats(surface.value(USDFormat.INPUT_DIFFUSE_COLOR), RGB);
            if (color != null) {
                target.setBaseColorRed(color[0]);
                target.setBaseColorGreen(color[GREEN]);
                target.setBaseColorBlue(color[BLUE]);
            }
        }

        final var opacitySource = scope.shaderRead(surface, USDFormat.INPUT_OPACITY);
        scope.readsOpacity = opacitySource != null
                && USDFormat.SHADER_PRIMVAR_READER_FLOAT.equals(opacitySource.id());
        final var opacity = floats(surface.value(USDFormat.INPUT_OPACITY), 1);
        if (opacity != null) {
            target.setBaseColorAlpha(opacity[0]);
        }
        final var threshold = floats(surface.value(USDFormat.INPUT_OPACITY_THRESHOLD), 1);
        if (threshold != null) {
            target.setAlphaMode(AlphaMode.MASK);
            target.setAlphaCutoff(threshold[0]);
        } else if (opacity != null
                || !scope.readsOpacity && surface.connections().containsKey(USDFormat.INPUT_OPACITY)) {
            target.setAlphaMode(AlphaMode.BLEND);
        }
    }

    /**
     * Reads metallic and roughness, as values and as channels of textures.
     *
     * @param surface surface shader.
     * @param scope   scope of the material.
     * @param target  material that is filled.
     * @throws GeometryDataException if a texture is not supported.
     */
    private void readMetallicAndRoughness(final USDAModel.Shader surface, final Scope scope, final Material target)
            throws GeometryDataException {
        final var metallic = scope.shaderRead(surface, USDFormat.INPUT_METALLIC);
        if (metallic != null && USDFormat.SHADER_UV_TEXTURE.equals(metallic.id())) {
            target.setMetallicTextureMap(textureOf(metallic, scope));
            final var factor = floats(metallic.value(USDFormat.INPUT_SCALE), RGBA);
            if (factor != null && factor[BLUE] != 1.0f) {
                target.setMetallicFactor(factor[BLUE]);
            }
        } else if (metallic == null) {
            final var value = floats(surface.value(USDFormat.INPUT_METALLIC), 1);
            if (value != null) {
                target.setMetallicFactor(value[0]);
            }
        }

        final var roughness = scope.shaderRead(surface, USDFormat.INPUT_ROUGHNESS);
        if (roughness != null && USDFormat.SHADER_UV_TEXTURE.equals(roughness.id())) {
            target.setRoughnessTextureMap(textureOf(roughness, scope));
            final var factor = floats(roughness.value(USDFormat.INPUT_SCALE), RGBA);
            if (factor != null && factor[GREEN] != 1.0f) {
                target.setRoughnessFactor(factor[GREEN]);
            }
        } else if (roughness == null) {
            final var value = floats(surface.value(USDFormat.INPUT_ROUGHNESS), 1);
            if (value != null) {
                target.setRoughnessFactor(value[0]);
            }
        }
    }

    /**
     * Reads an input that only holds a texture (normal and occlusion maps).
     *
     * @param surface surface shader.
     * @param input   name of the input.
     * @param scope   scope of the material.
     * @param setter  receives the texture, if there is one.
     * @throws GeometryDataException if the texture is not supported.
     */
    private void readTextureOnly(final USDAModel.Shader surface, final String input, final Scope scope,
                                 final Consumer<Texture> setter) throws GeometryDataException {
        final var source = scope.shaderRead(surface, input);
        if (source != null && USDFormat.SHADER_UV_TEXTURE.equals(source.id())) {
            final var texture = textureOf(source, scope);
            if (texture != null) {
                setter.accept(texture);
            }
        }
    }

    /**
     * Reads the emissive color, as a value or as the factor of a texture.
     *
     * @param surface surface shader.
     * @param scope   scope of the material.
     * @param target  material that is filled.
     * @throws GeometryDataException if a texture is not supported.
     */
    private void readEmissive(final USDAModel.Shader surface, final Scope scope, final Material target)
            throws GeometryDataException {
        final var source = scope.shaderRead(surface, USDFormat.INPUT_EMISSIVE_COLOR);
        if (source != null && USDFormat.SHADER_UV_TEXTURE.equals(source.id())) {
            target.setEmissiveTextureMap(textureOf(source, scope));
            final var factor = floats(source.value(USDFormat.INPUT_SCALE), RGB);
            if (factor != null && !isAll(factor, 1.0f, RGB)) {
                target.setEmissiveColor(factor[0], factor[GREEN], factor[BLUE]);
            }
        } else if (source == null) {
            final var color = floats(surface.value(USDFormat.INPUT_EMISSIVE_COLOR), RGB);
            if (color != null) {
                target.setEmissiveColor(color[0], color[GREEN], color[BLUE]);
            }
        }
    }

    /**
     * Gets the samples of an input that animates the material.
     *
     * @param surface surface shader.
     * @param input   name of the input.
     * @param width   number of values of each sample.
     * @param scope   scope of the material.
     * @return the samples, or null if the input has none or reads another shader.
     * @throws GeometryDataException if a sample has another number of values.
     */
    private static USDASamples animatedInput(final USDAModel.Shader surface, final String input, final int width,
                                             final Scope scope) throws GeometryDataException {
        final var samples = surface.samples().get(input);
        if (samples == null || samples.isEmpty() || scope.shaderRead(surface, input) != null) {
            return null;
        }
        if (samples.width() != 0 && samples.width() != width) {
            throw new GeometryDataException(MATERIAL_PREFIX + scope.network.path() + ": the samples of the input '"
                    + input + "' must have " + width + " numbers");
        }
        return samples;
    }

    /**
     * Builds the texture of a {@code UsdUVTexture} shader.
     *
     * @param shader texture shader.
     * @param scope  scope of the material.
     * @return the texture, or null if the shader has no image.
     * @throws GeometryDataException if it reads a set of texture coordinates that is not {@code st} or {@code st1}.
     */
    private Texture textureOf(final USDAModel.Shader shader, final Scope scope) throws GeometryDataException {
        final var file = assetOf(shader.value(USDFormat.INPUT_FILE));
        if (file == null) {
            return null;
        }
        final var id = imageIds.computeIfAbsent(file, key -> imageIds.size());
        final var texture = new Texture(file, id);
        texture.setWrapModeU(wrapOf(shader.value(USDFormat.INPUT_WRAP_S)));
        texture.setWrapModeV(wrapOf(shader.value(USDFormat.INPUT_WRAP_T)));

        var coordinates = scope.shaderRead(shader, USDFormat.INPUT_ST);
        if (coordinates != null && USDFormat.SHADER_TRANSFORM_2D.equals(coordinates.id())) {
            final var scale = floats(coordinates.value(USDFormat.INPUT_SCALE), UV);
            if (scale != null) {
                texture.setScaleU(scale[0]);
                texture.setScaleV(scale[1]);
            }
            final var translation = floats(coordinates.value(USDFormat.INPUT_TRANSLATION), UV);
            if (translation != null) {
                texture.setOffsetU(translation[0]);
                texture.setOffsetV(translation[1]);
            }
            coordinates = scope.shaderRead(coordinates, USDFormat.INPUT_IN);
        }
        if (coordinates != null && USDFormat.SHADER_PRIMVAR_READER_FLOAT2.equals(coordinates.id())) {
            texture.setTextureCoordinatesSet(setOf(coordinates, scope));
        }
        return texture;
    }

    /**
     * Gets the number of the set of texture coordinates that a reader reads.
     *
     * @param reader {@code UsdPrimvarReader_float2} shader.
     * @param scope  scope of the material.
     * @return 0 for {@code st} (or when the name is not known because it is connected) and 1 for {@code st1}.
     * @throws GeometryDataException if it reads any other primvar.
     */
    private static int setOf(final USDAModel.Shader reader, final Scope scope) throws GeometryDataException {
        final var name = reader.value(USDFormat.INPUT_VARNAME);
        if (name == null || USDFormat.ST.equals(name)) {
            return 0;
        }
        if (USDFormat.ST1.equals(name)) {
            return 1;
        }
        throw new GeometryDataException(MATERIAL_PREFIX + scope.network.path()
                + " reads texture coordinates from the primvar '" + name + "', and only '" + USDFormat.ST + "' and '"
                + USDFormat.ST1 + "' are supported");
    }

    /**
     * Gets the wrap mode of a token.
     *
     * @param value token of {@code wrapS} or {@code wrapT}.
     * @return the mode; repeat for the tokens that have no equivalent.
     */
    private static TextureWrapMode wrapOf(final Object value) {
        if (USDFormat.WRAP_CLAMP.equals(value)) {
            return TextureWrapMode.CLAMP_TO_EDGE;
        }
        if (USDFormat.WRAP_MIRROR.equals(value)) {
            return TextureWrapMode.MIRRORED_REPEAT;
        }
        return TextureWrapMode.REPEAT;
    }

    /**
     * Gets the text of an asset path.
     *
     * @param value value of an input of type asset.
     * @return the path, or null if it is not one or is empty.
     */
    private static String assetOf(final Object value) {
        final var text = switch (value) {
            case USDAParser.AssetPath asset -> asset.path();
            case String string -> string;
            case null, default -> null;
        };
        return text == null || text.isEmpty() ? null : text;
    }

    /**
     * Converts a tuple to floats.
     *
     * @param value tuple or number, as given by the parser.
     * @param count minimum number of values.
     * @return the first {@code count} values, or null if it is not a tuple of numbers of that size or more (a number
     * is a tuple of one).
     */
    private static float[] floats(final Object value, final int count) {
        final var numbers = value instanceof List<?> list ? list : value instanceof Number ? List.of(value) : null;
        if (numbers == null || numbers.size() < count) {
            return null;
        }
        final var result = new float[count];
        for (var i = 0; i < count; i++) {
            if (!(numbers.get(i) instanceof Number number)) {
                return null;
            }
            result[i] = number.floatValue();
        }
        return result;
    }

    /**
     * Checks whether the first values of an array are all equal to one.
     *
     * @param values values.
     * @param value  expected value.
     * @param count  number of values to check.
     * @return true if they are.
     */
    private static boolean isAll(final float[] values, final float value, final int count) {
        for (var i = 0; i < count; i++) {
            if (values[i] != value) {
                return false;
            }
        }
        return true;
    }

    /**
     * Gets the path of the prim that an output path refers to.
     *
     * @param output path of an output, such as {@code /Root/Mat/Tex.outputs:rgb}.
     * @return the path of the prim.
     */
    private static String primOf(final String output) {
        final var dot = output.lastIndexOf(ATTRIBUTE_SEPARATOR);
        return dot < 0 ? output : output.substring(0, dot);
    }

    /**
     * Time samples of the inputs of a surface that animate its material. Any of them can be null. A sample can be
     * blocked.
     *
     * @param baseColor     samples of {@code diffuseColor}, of 3 values.
     * @param opacity       samples of {@code opacity}, of 1 value.
     * @param emissiveColor samples of {@code emissiveColor}, of 3 values.
     */
    record ColorAnimation(USDASamples baseColor, USDASamples opacity, USDASamples emissiveColor) {
    }

    /**
     * State of the material that is being built.
     */
    private static final class Scope {

        /**
         * Network of the material.
         */
        private final USDAModel.Network network;

        /**
         * True if the base color reads the vertex colors.
         */
        private boolean readsColors;

        /**
         * True if the opacity of the surface is the one of the vertices.
         */
        private boolean readsOpacity;

        /**
         * Constructor.
         *
         * @param network network of the material.
         */
        Scope(final USDAModel.Network network) {
            this.network = network;
        }

        /**
         * Gets the shader that an input reads.
         *
         * @param shader shader that has the input.
         * @param input  name of the input without namespace.
         * @return the shader that the input is connected to, or null if it is not connected or the shader is not in
         * the material.
         */
        USDAModel.Shader shaderRead(final USDAModel.Shader shader, final String input) {
            final var target = shader.connections().get(input);
            return target == null ? null : network.shaders().get(primOf(target));
        }
    }
}
