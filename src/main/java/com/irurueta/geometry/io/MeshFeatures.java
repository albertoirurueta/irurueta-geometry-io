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

import java.util.EnumSet;

/**
 * Finds which {@link MeshFeature} values are present in a chunk.
 */
final class MeshFeatures {

    /**
     * Value of a fully opaque alpha component of a short color.
     */
    private static final short OPAQUE_ALPHA = 255;

    /**
     * Number of color components of colors with alpha.
     */
    private static final int COLOR_COMPONENTS_WITH_ALPHA = 4;

    /**
     * Constructor. Utility class that cannot be instantiated.
     */
    private MeshFeatures() {
    }

    /**
     * Finds the features present in a chunk.
     *
     * @param chunk chunk to be inspected.
     * @return set of features present in the chunk, which is empty for a chunk without data.
     */
    static EnumSet<MeshFeature> of(final DataChunk chunk) {
        final var result = EnumSet.noneOf(MeshFeature.class);
        addIf(result, MeshFeature.NORMALS, chunk.isNormalsDataAvailable());
        addIf(result, MeshFeature.TEXTURE_COORDINATES, chunk.isTextureCoordinatesDataAvailable());
        addIf(result, MeshFeature.SECOND_TEXTURE_COORDINATES, chunk.isSecondTextureCoordinatesDataAvailable());
        addIf(result, MeshFeature.VERTEX_COLORS, chunk.isColorDataAvailable());
        addIf(result, MeshFeature.FLOAT_COLORS, chunk.isFloatColorDataAvailable());
        addIf(result, MeshFeature.COLOR_ALPHA, hasAlpha(chunk));

        if (chunk.isVerticesCoordinatesDataAvailable()) {
            switch (chunk.getPrimitiveType()) {
                case POINTS -> result.add(MeshFeature.POINTS);
                case LINES -> result.add(MeshFeature.LINES);
                default -> {
                    // triangles are held by every format
                }
            }
        }

        addIf(result, MeshFeature.NAMES, chunk.isNameAvailable());
        addIf(result, MeshFeature.EXTRA_ATTRIBUTES, chunk.areVertexAttributesAvailable());
        addIf(result, MeshFeature.TRANSFORMS, chunk.isTransformAvailable());

        if (chunk.isMaterialAvailable()) {
            addMaterialFeatures(result, chunk.getMaterial());
        }
        return result;
    }

    /**
     * Adds a feature to a set when a condition holds.
     *
     * @param set       set to be updated.
     * @param feature   feature to be added.
     * @param condition condition that must hold to add the feature.
     */
    private static void addIf(final EnumSet<MeshFeature> set, final MeshFeature feature, final boolean condition) {
        if (condition) {
            set.add(feature);
        }
    }

    /**
     * Indicates if the colors of a chunk have an alpha component that is not fully opaque.
     *
     * @param chunk chunk to be inspected.
     * @return true if there are 4 color components and any alpha is not 255.
     */
    private static boolean hasAlpha(final DataChunk chunk) {
        if (!chunk.isColorDataAvailable() || chunk.getColorComponents() != COLOR_COMPONENTS_WITH_ALPHA) {
            return false;
        }

        final var colors = chunk.getColorData();
        for (var i = COLOR_COMPONENTS_WITH_ALPHA - 1; i < colors.length; i += COLOR_COMPONENTS_WITH_ALPHA) {
            if (colors[i] != OPAQUE_ALPHA) {
                return true;
            }
        }
        return false;
    }

    /**
     * Adds the features present in a material.
     *
     * @param result   set to be updated.
     * @param material material to be inspected.
     */
    private static void addMaterialFeatures(final EnumSet<MeshFeature> result, final Material material) {
        addIf(result, MeshFeature.MATERIALS, hasPhongData(material));
        addIf(result, MeshFeature.MATERIAL_NAMES, hasName(material));
        addIf(result, MeshFeature.PBR_MATERIALS, material.isPbrAvailable() || material.isDoubleSided());

        var textures = false;
        var sampling = false;
        for (final var texture : new Texture[]{
                material.getAmbientTextureMap(), material.getDiffuseTextureMap(), material.getSpecularTextureMap(),
                material.getAlphaTextureMap(), material.getBumpTextureMap(), material.getBaseColorTextureMap(),
                material.getMetallicTextureMap(), material.getRoughnessTextureMap(),
                material.getEmissiveTextureMap(), material.getNormalTextureMap(), material.getOcclusionTextureMap()}) {
            if (texture != null) {
                textures = true;
                sampling |= !texture.isSamplingDefault();
            }
        }
        addIf(result, MeshFeature.TEXTURES, textures);
        addIf(result, MeshFeature.TEXTURE_SAMPLING, sampling);
    }

    /**
     * Indicates if a material has any Phong colour, specular coefficient, transparency or illumination.
     *
     * @param material material to be inspected.
     * @return true if any of them is available.
     */
    private static boolean hasPhongData(final Material material) {
        return material.isAmbientRedColorAvailable() || material.isAmbientGreenColorAvailable()
                || material.isAmbientBlueColorAvailable() || material.isDiffuseRedColorAvailable()
                || material.isDiffuseGreenColorAvailable() || material.isDiffuseBlueColorAvailable()
                || material.isSpecularRedColorAvailable() || material.isSpecularGreenColorAvailable()
                || material.isSpecularBlueColorAvailable() || material.isSpecularCoefficientAvailable()
                || material.isTransparencyAvailable() || material.isIlluminationAvailable();
    }

    /**
     * Indicates if a material is a named OBJ or 3DS material.
     *
     * @param material material to be inspected.
     * @return true if it has a name.
     */
    private static boolean hasName(final Material material) {
        return switch (material) {
            case final MaterialOBJ obj -> obj.getMaterialName() != null;
            case final Material3DS m3ds -> m3ds.getMaterialName() != null;
            default -> false;
        };
    }
}
