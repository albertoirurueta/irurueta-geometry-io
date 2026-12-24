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
import com.irurueta.geometry.io.DataChunk;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.GeometryFeature;
import com.irurueta.geometry.io.Material;
import com.irurueta.geometry.io.Texture;
import com.irurueta.geometry.io.TextureWrapMode;
import com.irurueta.geometry.io.internal.core.MaterialColors;
import com.irurueta.geometry.io.internal.gltf.GLTFMaterialWriter;
import java.io.IOException;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Writes the materials of a USD layer through a {@link USDLayerWriter}, as {@code Material} prims with a
 * {@code UsdPreviewSurface} shader, so the text and the crate encodings always hold the same prims. It mirrors
 * {@link GLTFMaterialWriter}.
 * <p>
 * Each material is written once for each instance (and each combination of the sets of texture coordinates and
 * colours of the chunk that uses it) as a child of the prim that is open in the layer (the root prim), so the layer can
 * be streamed. Images must be registered before the materials that use them (see
 * {@link #registerImage(Texture, String)}), because where an image is stored depends on the output, which this class
 * does not know. A map whose image has not been registered is not written and is reported as a lost
 * {@link GeometryFeature#TEXTURES}.
 * <p>
 * Metallic and roughness maps can be different images. Following the convention of {@link Material}, roughness is
 * read from the green channel and metallic from the blue one, and occlusion from the red channel. Emissive colors are
 * not limited to 1, because {@code UsdPreviewSurface} has no emissive strength.
 * <p>
 * Chunks with vertex colors and no base color texture use a material whose {@code diffuseColor} reads the
 * {@code displayColor} primvar. A constant base color of the material multiplies nothing in that case: the colors
 * win. A black base color with a base color texture (Phong {@code Kd 0 0 0} next to {@code map_Kd}) is not
 * applied as a factor, because it would hide the texture.
 * <p>
 * Texture coordinates are not flipped, because USD and {@link DataChunk} both have the origin of V at the bottom.
 */
public class USDMaterialWriter {

    /**
     * Name of the shader that holds the {@code UsdPreviewSurface}.
     */
    private static final String SURFACE = "Surface";

    /**
     * Name of the shader that reads the vertex colors.
     */
    private static final String COLOR_READER = "DisplayColorReader";

    /**
     * Name of the shader that reads the opacity of the vertices.
     */
    private static final String OPACITY_READER = "DisplayOpacityReader";

    /**
     * Suffix of the name of the shader that transforms the texture coordinates of a texture.
     */
    private static final String TRANSFORM_SUFFIX = "Transform";

    /**
     * Suffix of the name of the shader that reads the texture coordinates of a set.
     */
    private static final String READER_SUFFIX = "Reader";

    /**
     * Fallback name of a material.
     */
    private static final String MATERIAL_FALLBACK = "Material";

    /**
     * Name of the shader of the base color texture.
     */
    private static final String BASE_COLOR_TEXTURE = "BaseColorTexture";

    /**
     * Name of the shader of the metallic and roughness texture, when both maps are the same image.
     */
    private static final String METALLIC_ROUGHNESS_TEXTURE = "MetallicRoughnessTexture";

    /**
     * Name of the shader of the metallic texture.
     */
    private static final String METALLIC_TEXTURE = "MetallicTexture";

    /**
     * Name of the shader of the roughness texture.
     */
    private static final String ROUGHNESS_TEXTURE = "RoughnessTexture";

    /**
     * Name of the shader of the normal texture.
     */
    private static final String NORMAL_TEXTURE = "NormalTexture";

    /**
     * Name of the shader of the occlusion texture.
     */
    private static final String OCCLUSION_TEXTURE = "OcclusionTexture";

    /**
     * Name of the shader of the emissive texture.
     */
    private static final String EMISSIVE_TEXTURE = "EmissiveTexture";

    /**
     * USD type of a string.
     */
    private static final String TYPE_STRING = "string";

    /**
     * USD type of a vector of four floats.
     */
    private static final String TYPE_FLOAT4 = "float4";

    /**
     * USD type of a normal.
     */
    private static final String TYPE_NORMAL3F = "normal3f";

    /**
     * Separator between a prim and an attribute in a path.
     */
    private static final char ATTRIBUTE_SEPARATOR = '.';

    /**
     * Separator between prims in a path.
     */
    private static final char PATH_SEPARATOR = '/';

    /**
     * Number of the second set of texture coordinates.
     */
    private static final int SECOND_SET = 1;

    /**
     * Number of sets of texture coordinates.
     */
    private static final int SETS = 2;

    /**
     * Number of combinations of the flags of a chunk (two sets of texture coordinates, colors and opacity).
     */
    private static final int COMBINATIONS = 16;

    /**
     * Bit of the flag of the first set of texture coordinates.
     */
    private static final int FIRST_SET_BIT = 1;

    /**
     * Bit of the flag of the second set of texture coordinates.
     */
    private static final int SECOND_SET_BIT = 2;

    /**
     * Bit of the flag of vertex colors.
     */
    private static final int COLORS_BIT = 4;

    /**
     * Bit of the combination for vertex colors that are not opaque.
     */
    private static final int OPACITY_BIT = 8;

    /**
     * Position of the blue component.
     */
    private static final int BLUE = 2;

    /**
     * Position of the alpha component.
     */
    private static final int ALPHA = 3;

    /**
     * Scale of a normal map, which maps 0..1 to -1..1 together with {@link #NORMAL_BIAS}.
     */
    private static final float NORMAL_SCALE = 2.0f;

    /**
     * Bias of a normal map.
     */
    private static final float NORMAL_BIAS = -1.0f;

    /**
     * Alpha cutoff used when a material in mask mode has none (the default of glTF).
     */
    private static final float DEFAULT_ALPHA_CUTOFF = 0.5f;

    /**
     * Layer where the materials are written.
     */
    private final USDLayerWriter layer;

    /**
     * Names of the prims that are siblings of the materials.
     */
    private final USDNames.Unique names;

    /**
     * Asset path of the image of each key.
     */
    private final Map<String, String> images = new HashMap<>();

    /**
     * Written materials by instance, and by combination of flags of the chunk.
     */
    private final Map<Material, Binding[]> written = new IdentityHashMap<>();

    /**
     * Material of the chunks with opaque colors and no material, or null if it has not been written.
     */
    private Binding colorsOnly;

    /**
     * Material of the chunks with translucent colors and no material, or null if it has not been written.
     */
    private Binding translucentColorsOnly;

    /**
     * Constructor.
     *
     * @param layer layer where the materials are written. The prim that is open when {@link #write} is called is the
     *              parent of the materials.
     * @param names names used by the siblings of the materials, shared with the writer of chunks so that no name
     *              repeats.
     */
    public USDMaterialWriter(final USDLayerWriter layer, final USDNames.Unique names) {
        this.layer = layer;
        this.names = names;
    }

    /**
     * Registers an image, so that the textures that use it can be written. An image that is already registered is
     * not replaced.
     *
     * @param texture   texture that uses the image.
     * @param assetPath path of the image as it is written in the layer (relative to it).
     */
    public void registerImage(final Texture texture, final String assetPath) {
        images.putIfAbsent(GLTFMaterialWriter.imageKeyOf(texture), assetPath);
    }

    /**
     * Writes a material once, and returns the path of its prim and the features that it loses. A material that has
     * already been written for the same combination of flags is not written again.
     * <p>
     * The material is written in the prim that is open in the layer, which must have no open child.
     * <p>
     * {@code UsdPreviewSurface} cannot multiply the vertex colors by the base color, so the binding has the factor by
     * which the colors of the chunk must be multiplied when they are written.
     *
     * @param material   material to be written. It is never modified. It can be null for the chunks that have none.
     * @param hasSt      true if the chunk using the material has the first set of texture coordinates.
     * @param hasSt1     true if the chunk using the material has the second set of texture coordinates.
     * @param hasColors  true if the chunk using the material has vertex colors.
     * @param hasOpacity true if the vertex colors of the chunk using the material are not all opaque.
     * @return the path and the lost features, or null if there is no material and the chunk has no colors (it needs
     * no binding).
     * @throws IOException           if the data cannot be written.
     * @throws GeometryDataException if a value of the material is not valid.
     */
    public Binding write(final Material material, final boolean hasSt, final boolean hasSt1, final boolean hasColors,
                  final boolean hasOpacity) throws IOException, GeometryDataException {
        if (material == null) {
            if (!hasColors) {
                return null;
            }
            if (hasOpacity) {
                if (translucentColorsOnly == null) {
                    final var translucent = new Material();
                    translucent.setAlphaMode(AlphaMode.BLEND);
                    translucentColorsOnly = writeMaterial(translucent, new Flags(false, false, true, true, true));
                }
                return translucentColorsOnly;
            }
            if (colorsOnly == null) {
                colorsOnly = writeMaterial(new Material(), new Flags(false, false, true, false, true));
            }
            return colorsOnly;
        }
        final var slot = (hasSt ? FIRST_SET_BIT : 0) | (hasSt1 ? SECOND_SET_BIT : 0) | (hasColors ? COLORS_BIT : 0)
                | (hasOpacity ? OPACITY_BIT : 0);
        final var bindings = written.computeIfAbsent(material, k -> new Binding[COMBINATIONS]);
        if (bindings[slot] == null) {
            bindings[slot] = writeMaterial(material, new Flags(hasSt, hasSt1, hasColors, hasOpacity, false));
        }
        return bindings[slot];
    }

    /**
     * Writes the prim of a material.
     *
     * @param material material.
     * @param flags    data of the chunk using the material.
     * @return the path and the lost features.
     * @throws IOException           if the data cannot be written.
     * @throws GeometryDataException if a value is not valid.
     */
    private Binding writeMaterial(final Material material, final Flags flags)
            throws IOException, GeometryDataException {
        final var lost = EnumSet.noneOf(GeometryFeature.class);
        final var phong = GLTFMaterialWriter.hasPhongProperty(material);
        if (phong) {
            // the conversion from Phong is an approximation
            lost.add(GeometryFeature.MATERIALS);
        }
        final var source = phong ? GLTFMaterialWriter.withPbr(material) : material;
        final var originalName = GLTFMaterialWriter.nameOf(material);
        final var id = names.next(originalName, MATERIAL_FALLBACK);
        final var options = originalName != null && !originalName.equals(id)
                ? new USDLayerWriter.PrimOptions(null, originalName, null) : USDLayerWriter.PrimOptions.NONE;

        layer.beginPrim(USDFormat.TYPE_MATERIAL, id, options);
        final var path = layer.getCurrentPath();
        layer.connection(USDFormat.TYPE_TOKEN, USDFormat.OUT_SURFACE,
                path + PATH_SEPARATOR + SURFACE + ATTRIBUTE_SEPARATOR + USDFormat.OUT_SURFACE);
        final var scope = new Scope(new boolean[]{flags.hasSt(), flags.hasSt1()}, lost);
        final var inputs = new ArrayList<Input>();
        final var colorFactor = addBaseColor(source, scope, flags, phong, inputs);
        addMetallicRoughness(source, scope, !flags.generated() && source.isPbrAvailable(), inputs);
        addNormal(source, scope, inputs);
        addOcclusion(source, scope, inputs);
        addEmissive(source, scope, inputs);
        checkUnsupportedMaps(source, lost);

        layer.beginPrim(USDFormat.TYPE_SHADER, SURFACE, USDLayerWriter.PrimOptions.NONE);
        layer.attribute(USDFormat.TYPE_TOKEN, USDFormat.INFO_ID, true, USDFormat.SHADER_PREVIEW_SURFACE);
        layer.declaration(USDFormat.TYPE_TOKEN, USDFormat.OUT_SURFACE);
        for (final var input : inputs) {
            if (input.target() != null) {
                layer.connection(input.type(), USDFormat.INPUTS_PREFIX + input.name(), input.target());
            } else {
                layer.attribute(input.type(), USDFormat.INPUTS_PREFIX + input.name(), false, input.value());
            }
        }
        layer.endPrim();
        layer.endPrim();
        return new Binding(path, lost, colorFactor);
    }

    /**
     * Adds the inputs of the base color and the opacity. The surface reads either the texture, the vertex colors or the
     * constant base color.
     *
     * @param source material with PBR fields.
     * @param scope  scope of the material.
     * @param flags  data of the chunk using the material.
     * @param phong  true if the base color comes from a Phong material.
     * @param inputs list where the inputs are added.
     * @return red, green, blue and alpha factors to be applied to the vertex colors, or null if there are none.
     * @throws IOException           if the data cannot be written.
     * @throws GeometryDataException if a value is not valid.
     */
    private float[] addBaseColor(final Material source, final Scope scope, final Flags flags, final boolean phong,
                                 final List<Input> inputs) throws IOException, GeometryDataException {
        final var color = MaterialColors.baseColorToWrite(source);
        final var map = source.getBaseColorTextureMap();
        final var visible = color != null && (color[0] > 0.0f || color[1] > 0.0f || color[2] > 0.0f);
        String shader = null;
        float[] colorFactor = null;
        if (map != null) {
            // a black factor would hide the texture (an OBJ with "Kd 0 0 0" and "map_Kd" is common): the map wins
            final var scale = visible
                    ? new float[]{clamp(color[0]), clamp(color[1]), clamp(color[2]), clamp(color[ALPHA])}
                    : new float[]{1.0f, 1.0f, 1.0f, color != null ? clamp(color[ALPHA]) : 1.0f};
            shader = writeTexture(scope, BASE_COLOR_TEXTURE, map, USDFormat.COLOR_SPACE_SRGB, scale, null);
        }
        if (shader != null) {
            inputs.add(connect(USDFormat.TYPE_COLOR3F, USDFormat.INPUT_DIFFUSE_COLOR, shader, USDFormat.OUT_RGB));
        } else if (flags.hasColors()) {
            inputs.add(connect(USDFormat.TYPE_COLOR3F, USDFormat.INPUT_DIFFUSE_COLOR,
                    writePrimvarReader(COLOR_READER, USDFormat.SHADER_PRIMVAR_READER_FLOAT3, USDFormat.TYPE_FLOAT3,
                            USDFormat.DISPLAY_COLOR), USDFormat.OUT_RESULT));
            if (visible || color != null && !phong) {
                // a black Phong diffuse color next to vertex colors means that it is not used, as with a texture
                colorFactor = new float[]{clamp(color[0]), clamp(color[1]), clamp(color[2]), 1.0f};
            }
        } else if (color != null) {
            inputs.add(value(USDFormat.TYPE_COLOR3F, USDFormat.INPUT_DIFFUSE_COLOR,
                    new float[]{clamp(color[0]), clamp(color[1]), clamp(color[2])}));
        }

        final var mode = source.isAlphaModeAvailable() ? source.getAlphaMode() : AlphaMode.OPAQUE;
        if (mode != AlphaMode.OPAQUE) {
            if (shader != null) {
                inputs.add(connect(USDFormat.TYPE_FLOAT, USDFormat.INPUT_OPACITY, shader, USDFormat.OUT_A));
            } else if (flags.hasColors() && flags.hasOpacity()) {
                inputs.add(connect(USDFormat.TYPE_FLOAT, USDFormat.INPUT_OPACITY,
                        writePrimvarReader(OPACITY_READER, USDFormat.SHADER_PRIMVAR_READER_FLOAT, USDFormat.TYPE_FLOAT,
                                USDFormat.DISPLAY_OPACITY), USDFormat.OUT_RESULT));
                if (color != null) {
                    colorFactor = colorFactor != null ? colorFactor : new float[]{1.0f, 1.0f, 1.0f, 1.0f};
                    colorFactor[ALPHA] = clamp(color[ALPHA]);
                }
            } else if (color != null) {
                inputs.add(value(USDFormat.TYPE_FLOAT, USDFormat.INPUT_OPACITY, clamp(color[ALPHA])));
            }
            if (mode == AlphaMode.MASK) {
                final var cutoff = source.isAlphaCutoffAvailable() ? source.getAlphaCutoff() : DEFAULT_ALPHA_CUTOFF;
                inputs.add(value(USDFormat.TYPE_FLOAT, USDFormat.INPUT_OPACITY_THRESHOLD, clamp(cutoff)));
            }
        }
        checkAlphaMap(source, scope.lost);
        return colorFactor;
    }

    /**
     * Reports as lost an alpha map that is not the image of the base color, or that has no registered image.
     *
     * @param source material with PBR fields.
     * @param lost   set where lost features are added.
     */
    private void checkAlphaMap(final Material source, final Set<GeometryFeature> lost) {
        final var alpha = source.getAlphaTextureMap();
        if (alpha != null) {
            final var base = source.getBaseColorTextureMap();
            if (base == null || !GLTFMaterialWriter.imageKeyOf(alpha).equals(GLTFMaterialWriter.imageKeyOf(base))
                    || !images.containsKey(GLTFMaterialWriter.imageKeyOf(alpha))) {
                lost.add(GeometryFeature.TEXTURES);
            }
        }
    }

    /**
     * Adds the inputs of metallic and roughness, as values and as channels of textures.
     *
     * @param source        material with PBR fields.
     * @param scope         scope of the material.
     * @param writesMissing true to write 1 for a factor that the material lacks, which is what it means in this
     *                      library and in glTF, as the fallbacks of USD are different (0 and 0.5).
     * @param inputs        list where the inputs are added.
     * @throws IOException           if the data cannot be written.
     * @throws GeometryDataException if a value is not valid.
     */
    private void addMetallicRoughness(final Material source, final Scope scope, final boolean writesMissing,
                                      final List<Input> inputs) throws IOException, GeometryDataException {
        final var metallicFactor = source.isMetallicFactorAvailable() ? clamp(source.getMetallicFactor()) : 1.0f;
        final var roughnessFactor = source.isRoughnessFactorAvailable() ? clamp(source.getRoughnessFactor()) : 1.0f;
        final var metallicMap = source.getMetallicTextureMap();
        final var roughnessMap = source.getRoughnessTextureMap();
        String metallicShader = null;
        String roughnessShader = null;
        if (metallicMap != null && roughnessMap != null && sameSampling(metallicMap, roughnessMap)) {
            metallicShader = writeTexture(scope, METALLIC_ROUGHNESS_TEXTURE, metallicMap,
                    USDFormat.COLOR_SPACE_RAW, new float[]{1.0f, roughnessFactor, metallicFactor, 1.0f}, null);
            roughnessShader = metallicShader;
        } else {
            if (metallicMap != null) {
                metallicShader = writeTexture(scope, METALLIC_TEXTURE, metallicMap, USDFormat.COLOR_SPACE_RAW,
                        new float[]{1.0f, 1.0f, metallicFactor, 1.0f}, null);
            }
            if (roughnessMap != null) {
                roughnessShader = writeTexture(scope, ROUGHNESS_TEXTURE, roughnessMap, USDFormat.COLOR_SPACE_RAW,
                        new float[]{1.0f, roughnessFactor, 1.0f, 1.0f}, null);
            }
        }
        if (metallicShader != null) {
            inputs.add(connect(USDFormat.TYPE_FLOAT, USDFormat.INPUT_METALLIC, metallicShader, USDFormat.OUT_B));
        } else if (writesMissing || source.isMetallicFactorAvailable()) {
            inputs.add(value(USDFormat.TYPE_FLOAT, USDFormat.INPUT_METALLIC, metallicFactor));
        }
        if (roughnessShader != null) {
            inputs.add(connect(USDFormat.TYPE_FLOAT, USDFormat.INPUT_ROUGHNESS, roughnessShader, USDFormat.OUT_G));
        } else if (writesMissing || source.isRoughnessFactorAvailable()) {
            inputs.add(value(USDFormat.TYPE_FLOAT, USDFormat.INPUT_ROUGHNESS, roughnessFactor));
        }
    }

    /**
     * Adds the input of the normal map.
     *
     * @param source material with PBR fields.
     * @param scope  scope of the material.
     * @param inputs list where the inputs are added.
     * @throws IOException           if the data cannot be written.
     * @throws GeometryDataException if a value is not valid.
     */
    private void addNormal(final Material source, final Scope scope, final List<Input> inputs)
            throws IOException, GeometryDataException {
        final var map = source.getNormalTextureMap();
        if (map == null) {
            return;
        }
        final var shader = writeTexture(scope, NORMAL_TEXTURE, map, USDFormat.COLOR_SPACE_RAW,
                new float[]{NORMAL_SCALE, NORMAL_SCALE, NORMAL_SCALE, 1.0f},
                new float[]{NORMAL_BIAS, NORMAL_BIAS, NORMAL_BIAS, 0.0f});
        if (shader != null) {
            inputs.add(connect(TYPE_NORMAL3F, USDFormat.INPUT_NORMAL, shader, USDFormat.OUT_RGB));
        }
    }

    /**
     * Adds the input of the occlusion map, read from its red channel.
     *
     * @param source material with PBR fields.
     * @param scope  scope of the material.
     * @param inputs list where the inputs are added.
     * @throws IOException           if the data cannot be written.
     * @throws GeometryDataException if a value is not valid.
     */
    private void addOcclusion(final Material source, final Scope scope, final List<Input> inputs)
            throws IOException, GeometryDataException {
        final var map = source.getOcclusionTextureMap();
        if (map == null) {
            return;
        }
        final var shader = writeTexture(scope, OCCLUSION_TEXTURE, map, USDFormat.COLOR_SPACE_RAW, null, null);
        if (shader != null) {
            inputs.add(connect(USDFormat.TYPE_FLOAT, USDFormat.INPUT_OCCLUSION, shader, USDFormat.OUT_R));
        }
    }

    /**
     * Adds the input of the emissive color, as a value or as a texture that it multiplies.
     *
     * @param source material with PBR fields.
     * @param scope  scope of the material.
     * @param inputs list where the inputs are added.
     * @throws IOException           if the data cannot be written.
     * @throws GeometryDataException if a value is not valid.
     */
    private void addEmissive(final Material source, final Scope scope, final List<Input> inputs)
            throws IOException, GeometryDataException {
        final var color = MaterialColors.emissiveColorToWrite(source);
        final var factor = color != null
                ? new float[]{positive(color[0]), positive(color[1]), positive(color[2])}
                : new float[]{1.0f, 1.0f, 1.0f};
        final var map = source.getEmissiveTextureMap();
        String shader = null;
        if (map != null) {
            shader = writeTexture(scope, EMISSIVE_TEXTURE, map, USDFormat.COLOR_SPACE_SRGB,
                    new float[]{factor[0], factor[1], factor[BLUE], 1.0f}, null);
        }
        if (shader != null) {
            inputs.add(connect(USDFormat.TYPE_COLOR3F, USDFormat.INPUT_EMISSIVE_COLOR, shader, USDFormat.OUT_RGB));
        } else if (color != null) {
            inputs.add(value(USDFormat.TYPE_COLOR3F, USDFormat.INPUT_EMISSIVE_COLOR, factor));
        }
    }

    /**
     * Reports as lost the maps that this writer does not write: ambient, specular and bump maps.
     *
     * @param source material with PBR fields.
     * @param lost   set where lost features are added.
     */
    private static void checkUnsupportedMaps(final Material source, final Set<GeometryFeature> lost) {
        if (source.isAmbientTextureMapAvailable() || source.isSpecularTextureMapAvailable()
                || source.isBumpTextureMapAvailable()) {
            lost.add(GeometryFeature.TEXTURES);
        }
    }

    /**
     * Writes the shaders of a texture: the reader of the texture coordinates (once for each set), the transformation
     * of the coordinates when the texture has scale or offset, and the texture.
     *
     * @param scope      scope of the material.
     * @param name       name of the shader of the texture.
     * @param texture    texture.
     * @param colorSpace color space of the image.
     * @param scale      scale of the values read, or null for none.
     * @param bias       bias of the values read, or null for none.
     * @return path of the shader of the texture, or null if the texture cannot be written (and it is reported as lost).
     * @throws IOException           if the data cannot be written.
     * @throws GeometryDataException if a value is not valid.
     */
    private String writeTexture(final Scope scope, final String name, final Texture texture,
                                final String colorSpace, final float[] scale, final float[] bias)
            throws IOException, GeometryDataException {
        final var set = texture.getTextureCoordinatesSet();
        final var asset = images.get(GLTFMaterialWriter.imageKeyOf(texture));
        if (asset == null || set < 0 || set >= SETS || !scope.sets[set]) {
            scope.lost.add(GeometryFeature.TEXTURES);
            return null;
        }
        var coordinates = writeReader(scope, set) + ATTRIBUTE_SEPARATOR + USDFormat.OUT_RESULT;
        if (texture.getScaleU() != 1.0f || texture.getScaleV() != 1.0f || texture.getOffsetU() != 0.0f
                || texture.getOffsetV() != 0.0f) {
            coordinates = writeTransform(name + TRANSFORM_SUFFIX, texture, coordinates);
        }

        layer.beginPrim(USDFormat.TYPE_SHADER, name, USDLayerWriter.PrimOptions.NONE);
        final var path = layer.getCurrentPath();
        layer.attribute(USDFormat.TYPE_TOKEN, USDFormat.INFO_ID, true, USDFormat.SHADER_UV_TEXTURE);
        layer.declaration(USDFormat.TYPE_FLOAT3, USDFormat.OUT_RGB);
        layer.declaration(USDFormat.TYPE_FLOAT, USDFormat.OUT_R);
        layer.declaration(USDFormat.TYPE_FLOAT, USDFormat.OUT_G);
        layer.declaration(USDFormat.TYPE_FLOAT, USDFormat.OUT_B);
        layer.declaration(USDFormat.TYPE_FLOAT, USDFormat.OUT_A);
        layer.attribute(USDFormat.TYPE_ASSET, USDFormat.INPUTS_PREFIX + USDFormat.INPUT_FILE, false, asset);
        layer.connection(USDFormat.TYPE_FLOAT2, USDFormat.INPUTS_PREFIX + USDFormat.INPUT_ST, coordinates);
        layer.attribute(USDFormat.TYPE_TOKEN, USDFormat.INPUTS_PREFIX + USDFormat.INPUT_WRAP_S, false,
                wrapOf(texture.getWrapModeU()));
        layer.attribute(USDFormat.TYPE_TOKEN, USDFormat.INPUTS_PREFIX + USDFormat.INPUT_WRAP_T, false,
                wrapOf(texture.getWrapModeV()));
        if (scale != null) {
            layer.attribute(TYPE_FLOAT4, USDFormat.INPUTS_PREFIX + USDFormat.INPUT_SCALE, false, scale);
        }
        if (bias != null) {
            layer.attribute(TYPE_FLOAT4, USDFormat.INPUTS_PREFIX + USDFormat.INPUT_BIAS, false, bias);
        }
        layer.attribute(USDFormat.TYPE_TOKEN, USDFormat.INPUTS_PREFIX + USDFormat.INPUT_SOURCE_COLOR_SPACE, false,
                colorSpace);
        layer.endPrim();
        return path;
    }

    /**
     * Writes the shader that reads the texture coordinates of a set, if it has not been written in the material.
     *
     * @param scope scope of the material.
     * @param set   number of the set.
     * @return path of the shader.
     * @throws IOException           if the data cannot be written.
     * @throws GeometryDataException if a value is not valid.
     */
    private String writeReader(final Scope scope, final int set) throws IOException, GeometryDataException {
        if (scope.readers[set] == null) {
            final var varName = set == SECOND_SET ? USDFormat.ST1 : USDFormat.ST;
            layer.beginPrim(USDFormat.TYPE_SHADER, varName + READER_SUFFIX, USDLayerWriter.PrimOptions.NONE);
            scope.readers[set] = layer.getCurrentPath();
            layer.attribute(USDFormat.TYPE_TOKEN, USDFormat.INFO_ID, true, USDFormat.SHADER_PRIMVAR_READER_FLOAT2);
            layer.declaration(USDFormat.TYPE_FLOAT2, USDFormat.OUT_RESULT);
            layer.attribute(TYPE_STRING, USDFormat.INPUTS_PREFIX + USDFormat.INPUT_VARNAME, false, varName);
            layer.endPrim();
        }
        return scope.readers[set];
    }

    /**
     * Writes a shader that reads the color or the opacity of the vertices.
     *
     * @param name    name of the shader.
     * @param id      identifier of the shader.
     * @param type    USD type of its output.
     * @param primvar primvar that it reads, without namespace.
     * @return path of the shader.
     * @throws IOException           if the data cannot be written.
     * @throws GeometryDataException if a value is not valid.
     */
    private String writePrimvarReader(final String name, final String id, final String type, final String primvar)
            throws IOException, GeometryDataException {
        layer.beginPrim(USDFormat.TYPE_SHADER, name, USDLayerWriter.PrimOptions.NONE);
        final var path = layer.getCurrentPath();
        layer.attribute(USDFormat.TYPE_TOKEN, USDFormat.INFO_ID, true, id);
        layer.declaration(type, USDFormat.OUT_RESULT);
        layer.attribute(TYPE_STRING, USDFormat.INPUTS_PREFIX + USDFormat.INPUT_VARNAME, false, primvar);
        layer.endPrim();
        return path;
    }

    /**
     * Writes the shader that scales and moves the texture coordinates of a texture.
     *
     * @param name        name of the shader.
     * @param texture     texture with the scale and the offset.
     * @param coordinates path of the output with the original coordinates.
     * @return path of the output with the transformed coordinates.
     * @throws IOException           if the data cannot be written.
     * @throws GeometryDataException if a value is not valid.
     */
    private String writeTransform(final String name, final Texture texture, final String coordinates)
            throws IOException, GeometryDataException {
        layer.beginPrim(USDFormat.TYPE_SHADER, name, USDLayerWriter.PrimOptions.NONE);
        final var path = layer.getCurrentPath();
        layer.attribute(USDFormat.TYPE_TOKEN, USDFormat.INFO_ID, true, USDFormat.SHADER_TRANSFORM_2D);
        layer.declaration(USDFormat.TYPE_FLOAT2, USDFormat.OUT_RESULT);
        layer.connection(USDFormat.TYPE_FLOAT2, USDFormat.INPUTS_PREFIX + USDFormat.INPUT_IN, coordinates);
        layer.attribute(USDFormat.TYPE_FLOAT, USDFormat.INPUTS_PREFIX + USDFormat.INPUT_ROTATION, false, 0.0f);
        layer.attribute(USDFormat.TYPE_FLOAT2, USDFormat.INPUTS_PREFIX + USDFormat.INPUT_SCALE, false,
                new float[]{finite(texture.getScaleU()), finite(texture.getScaleV())});
        layer.attribute(USDFormat.TYPE_FLOAT2, USDFormat.INPUTS_PREFIX + USDFormat.INPUT_TRANSLATION, false,
                new float[]{finite(texture.getOffsetU()), finite(texture.getOffsetV())});
        layer.endPrim();
        return path + ATTRIBUTE_SEPARATOR + USDFormat.OUT_RESULT;
    }

    /**
     * Indicates if two textures read the same image in the same way.
     *
     * @param a first texture.
     * @param b second texture.
     * @return true if they have the same image, set of coordinates, wrap modes, scale and offset.
     */
    private static boolean sameSampling(final Texture a, final Texture b) {
        return GLTFMaterialWriter.imageKeyOf(a).equals(GLTFMaterialWriter.imageKeyOf(b))
                && a.getTextureCoordinatesSet() == b.getTextureCoordinatesSet()
                && a.getWrapModeU() == b.getWrapModeU() && a.getWrapModeV() == b.getWrapModeV()
                && a.getScaleU() == b.getScaleU() && a.getScaleV() == b.getScaleV()
                && a.getOffsetU() == b.getOffsetU() && a.getOffsetV() == b.getOffsetV();
    }

    /**
     * Gets the token of a wrap mode.
     *
     * @param mode wrap mode.
     * @return token of USD.
     */
    private static String wrapOf(final TextureWrapMode mode) {
        return switch (mode) {
            case CLAMP_TO_EDGE -> USDFormat.WRAP_CLAMP;
            case MIRRORED_REPEAT -> USDFormat.WRAP_MIRROR;
            default -> USDFormat.WRAP_REPEAT;
        };
    }

    /**
     * Creates an input connected to an output of a shader.
     *
     * @param type   USD type of the input.
     * @param name   name of the input, without namespace.
     * @param shader path of the shader.
     * @param output name of the output, with its namespace (e.g. {@code outputs:rgb}).
     * @return input.
     */
    private static Input connect(final String type, final String name, final String shader, final String output) {
        return new Input(type, name, null, shader + ATTRIBUTE_SEPARATOR + output);
    }

    /**
     * Creates an input with a value.
     *
     * @param type  USD type of the input.
     * @param name  name of the input, without namespace.
     * @param value value.
     * @return input.
     */
    private static Input value(final String type, final String name, final Object value) {
        return new Input(type, name, value, null);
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
     * Gets a value that is finite and not negative.
     *
     * @param value value.
     * @return the value, or 0 if it is negative or not finite.
     */
    private static float positive(final float value) {
        return Float.isFinite(value) ? Math.max(value, 0.0f) : 0.0f;
    }

    /**
     * Gets a value that is finite.
     *
     * @param value value.
     * @return the value, or 0 if it is not finite.
     */
    private static float finite(final float value) {
        return Float.isFinite(value) ? value : 0.0f;
    }

    /**
     * Result of writing a material.
     *
     * @param path         path of the prim of the material, to be used as target of {@code material:binding}.
     * @param lostFeatures features of the material that the layer cannot hold.
     * @param colorFactor  red, green, blue and alpha factors to be applied to the vertex colors of the chunk, or null
     *                     if they are written as they are.
     */
    public record Binding(String path, Set<GeometryFeature> lostFeatures, float[] colorFactor) {

        /**
         * Constructor that copies the set of lost features.
         */
        public Binding {
            lostFeatures = Set.copyOf(lostFeatures);
        }
    }

    /**
     * Data of the chunk that uses a material.
     *
     * @param hasSt      availability of the first set of texture coordinates.
     * @param hasSt1     availability of the second set of texture coordinates.
     * @param hasColors  availability of vertex colors.
     * @param hasOpacity true if the vertex colors are not all opaque.
     * @param generated  true if the chunk has no material, and the one written only shows its colors.
     */
    private record Flags(boolean hasSt, boolean hasSt1, boolean hasColors, boolean hasOpacity, boolean generated) {
    }

    /**
     * Input of the surface shader: a value, or a connection to an output of another shader.
     *
     * @param type   USD type of the input.
     * @param name   name of the input, without namespace.
     * @param value  value, or null when it is connected.
     * @param target path of the output that it reads, or null when it has a value.
     */
    private record Input(String type, String name, Object value, String target) {
    }

    /**
     * State of the material that is being written.
     */
    private static final class Scope {

        /**
         * Availability of each set of texture coordinates.
         */
        private final boolean[] sets;

        /**
         * Features lost by the material.
         */
        private final Set<GeometryFeature> lost;

        /**
         * Paths of the readers of texture coordinates written, by set.
         */
        private final String[] readers = new String[SETS];

        /**
         * Constructor.
         *
         * @param sets availability of each set of texture coordinates.
         * @param lost set where lost features are added.
         */
        Scope(final boolean[] sets, final Set<GeometryFeature> lost) {
            this.sets = sets;
            this.lost = lost;
        }
    }
}
