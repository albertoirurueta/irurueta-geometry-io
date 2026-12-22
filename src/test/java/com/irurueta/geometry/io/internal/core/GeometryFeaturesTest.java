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
package com.irurueta.geometry.io.internal.core;

import com.irurueta.geometry.ProjectiveTransformation3D;
import com.irurueta.geometry.io.AlphaMode;
import com.irurueta.geometry.io.DataChunk;
import com.irurueta.geometry.io.GeometryFeature;
import com.irurueta.geometry.io.Illumination;
import com.irurueta.geometry.io.Material;
import com.irurueta.geometry.io.OBJMaterial;
import com.irurueta.geometry.io.PrimitiveType;
import com.irurueta.geometry.io.Texture;
import com.irurueta.geometry.io.ThreeDSMaterial;
import com.irurueta.geometry.io.VertexAttribute;
import java.util.EnumSet;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;


import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for {@link GeometryFeatures}.
 */
class GeometryFeaturesTest {

    /**
     * Name used for chunks and materials.
     */
    private static final String NAME = "name";

    /**
     * Value of a colour component.
     */
    private static final short COLOR = 100;

    /**
     * Value of an opaque alpha.
     */
    private static final short OPAQUE = 255;

    /**
     * Value of a transparent alpha.
     */
    private static final short TRANSLUCENT = 128;

    /**
     * Number of colour components with alpha.
     */
    private static final int RGBA = 4;

    /**
     * Value of a scale different from the default.
     */
    private static final float SCALE = 2.0f;

    /**
     * Length of the coordinates of one vertex.
     */
    private static final int ONE_VERTEX = 3;

    /**
     * Length of the coordinates of two vertices.
     */
    private static final int TWO_VERTICES = 6;

    /**
     * Length of the coordinates of three vertices.
     */
    private static final int THREE_VERTICES = 9;

    /**
     * Identifier of textures.
     */
    private static final int TEXTURE_ID = 1;

    /**
     * Value of a float parameter.
     */
    private static final float FACTOR = 0.5f;

    /**
     * Checks that a chunk without data has no features.
     */
    @Test
    void of_whenEmptyChunk_returnsEmptySet() {
        assertTrue(GeometryFeatures.of(new DataChunk()).isEmpty());
    }

    /**
     * Checks normals.
     */
    @Test
    void of_whenNormals_returnsNormals() {
        assertOnly(GeometryFeature.NORMALS, chunk -> chunk.setNormalsData(new float[ONE_VERTEX]));
    }

    /**
     * Checks texture coordinates.
     */
    @Test
    void of_whenTextureCoordinates_returnsTextureCoordinates() {
        assertOnly(GeometryFeature.TEXTURE_COORDINATES, chunk -> chunk.setTextureCoordinatesData(new float[2]));
    }

    /**
     * Checks second texture coordinates.
     */
    @Test
    void of_whenSecondTextureCoordinates_returnsSecondTextureCoordinates() {
        assertOnly(GeometryFeature.SECOND_TEXTURE_COORDINATES,
                chunk -> chunk.setSecondTextureCoordinatesData(new float[2]));
    }

    /**
     * Checks vertex colours without alpha.
     */
    @Test
    void of_whenOpaqueColors_returnsVertexColors() {
        assertOnly(GeometryFeature.VERTEX_COLORS, chunk -> chunk.setColorData(new short[]{COLOR, COLOR, COLOR}));
    }

    /**
     * Checks float colours.
     */
    @Test
    void of_whenFloatColors_returnsFloatColors() {
        assertOnly(GeometryFeature.FLOAT_COLORS, chunk -> chunk.setFloatColorData(new float[ONE_VERTEX]));
    }

    /**
     * Checks that alpha is present when any value is not 255.
     */
    @Test
    void of_whenTranslucentAlpha_returnsColorAlpha() {
        final var chunk = new DataChunk();
        chunk.setColorComponents(RGBA);
        chunk.setColorData(new short[]{COLOR, COLOR, COLOR, OPAQUE, COLOR, COLOR, COLOR, TRANSLUCENT});

        assertEquals(EnumSet.of(GeometryFeature.VERTEX_COLORS, GeometryFeature.COLOR_ALPHA),
                GeometryFeatures.of(chunk));
    }

    /**
     * Checks that alpha is absent when every value is 255.
     */
    @Test
    void of_whenOpaqueAlpha_doesNotReturnColorAlpha() {
        final var chunk = new DataChunk();
        chunk.setColorComponents(RGBA);
        chunk.setColorData(new short[]{COLOR, COLOR, COLOR, OPAQUE});

        assertEquals(EnumSet.of(GeometryFeature.VERTEX_COLORS), GeometryFeatures.of(chunk));
    }

    /**
     * Checks points.
     */
    @Test
    void of_whenPoints_returnsPoints() {
        assertOnly(GeometryFeature.POINTS, chunk -> chunk.setVerticesCoordinatesData(new float[ONE_VERTEX]));
    }

    /**
     * Checks lines.
     */
    @Test
    void of_whenLines_returnsLines() {
        assertOnly(GeometryFeature.LINES, chunk -> {
            chunk.setVerticesCoordinatesData(new float[TWO_VERTICES]);
            chunk.setIndicesData(new int[]{0, 1});
            chunk.setPrimitiveType(PrimitiveType.LINES);
        });
    }

    /**
     * Checks triangles.
     */
    @Test
    void of_whenTriangles_returnsTriangles() {
        assertOnly(GeometryFeature.TRIANGLES, chunk -> {
            chunk.setVerticesCoordinatesData(new float[THREE_VERTICES]);
            chunk.setIndicesData(new int[]{0, 1, 2});
        });
    }

    /**
     * Checks that triangles without vertices are not a feature.
     */
    @Test
    void of_whenTrianglesWithoutVertices_returnsEmptySet() {
        final var chunk = new DataChunk();
        chunk.setIndicesData(new int[]{0, 1, 2});

        assertTrue(GeometryFeatures.of(chunk).isEmpty());
    }

    /**
     * Checks that lines without vertices are not a feature.
     */
    @Test
    void of_whenLinesWithoutVertices_returnsEmptySet() {
        final var chunk = new DataChunk();
        chunk.setPrimitiveType(PrimitiveType.LINES);

        assertTrue(GeometryFeatures.of(chunk).isEmpty());
    }

    /**
     * Checks names.
     */
    @Test
    void of_whenName_returnsNames() {
        assertOnly(GeometryFeature.NAMES, chunk -> chunk.setName(NAME));
    }

    /**
     * Checks extra attributes.
     */
    @Test
    void of_whenAttributes_returnsExtraAttributes() {
        assertOnly(GeometryFeature.EXTRA_ATTRIBUTES,
                chunk -> chunk.addVertexAttribute(new VertexAttribute(NAME, 1, new float[1])));
    }

    /**
     * Checks transforms.
     */
    @Test
    void of_whenTransform_returnsTransforms() {
        assertOnly(GeometryFeature.TRANSFORMS, chunk -> chunk.setTransform(new ProjectiveTransformation3D()));
    }

    /**
     * Checks Phong materials.
     */
    @Test
    void of_whenPhongMaterial_returnsMaterials() {
        assertOnly(GeometryFeature.MATERIALS, chunk -> {
            final var material = new Material();
            material.setTransparency((short) 1);
            chunk.setMaterial(material);
        });
    }

    /**
     * Checks that each individual Phong property is reported as a material.
     */
    @Test
    void of_whenEachPhongProperty_returnsMaterials() {
        final var setups = java.util.List.<Consumer<Material>>of(
                m -> m.setAmbientRedColor(COLOR),
                m -> m.setAmbientGreenColor(COLOR),
                m -> m.setAmbientBlueColor(COLOR),
                m -> m.setDiffuseRedColor(COLOR),
                m -> m.setDiffuseGreenColor(COLOR),
                m -> m.setDiffuseBlueColor(COLOR),
                m -> m.setSpecularRedColor(COLOR),
                m -> m.setSpecularGreenColor(COLOR),
                m -> m.setSpecularBlueColor(COLOR),
                m -> m.setSpecularCoefficient(1.0f),
                m -> m.setIllumination(Illumination.forValue(0)));
        for (final var setup : setups) {
            assertOnly(GeometryFeature.MATERIALS, chunk -> {
                final var material = new Material();
                setup.accept(material);
                chunk.setMaterial(material);
            });
        }
    }

    /**
     * Checks that an OBJ material without name has no features.
     */
    @Test
    void of_whenOBJMaterialWithoutName_returnsEmptySet() {
        final var chunk = new DataChunk();
        chunk.setMaterial(new OBJMaterial(null));

        assertTrue(GeometryFeatures.of(chunk).isEmpty());
    }

    /**
     * Checks that a material without data has no features.
     */
    @Test
    void of_whenEmptyMaterial_returnsEmptySet() {
        final var chunk = new DataChunk();
        chunk.setMaterial(new Material());

        assertTrue(GeometryFeatures.of(chunk).isEmpty());
    }

    /**
     * Checks the name of an OBJ material.
     */
    @Test
    void of_whenOBJMaterialWithName_returnsMaterialNames() {
        assertOnly(GeometryFeature.MATERIAL_NAMES, chunk -> chunk.setMaterial(new OBJMaterial(NAME)));
    }

    /**
     * Checks the name of a 3DS material.
     */
    @Test
    void of_whenThreeDSMaterialWithName_returnsMaterialNames() {
        assertOnly(GeometryFeature.MATERIAL_NAMES, chunk -> chunk.setMaterial(new ThreeDSMaterial(NAME)));
    }

    /**
     * Checks that a 3DS material without name has no names.
     */
    @Test
    void of_whenThreeDSMaterialWithoutName_returnsEmptySet() {
        final var chunk = new DataChunk();
        chunk.setMaterial(new ThreeDSMaterial());

        assertTrue(GeometryFeatures.of(chunk).isEmpty());
    }

    /**
     * Checks PBR properties.
     */
    @Test
    void of_whenPbr_returnsPbrMaterials() {
        assertOnly(GeometryFeature.PBR_MATERIALS, chunk -> {
            final var material = new Material();
            material.setMetallicFactor(FACTOR);
            chunk.setMaterial(material);
        });
    }

    /**
     * Checks the alpha mode.
     */
    @Test
    void of_whenAlphaMode_returnsPbrMaterials() {
        assertOnly(GeometryFeature.PBR_MATERIALS, chunk -> {
            final var material = new Material();
            material.setAlphaMode(AlphaMode.BLEND);
            chunk.setMaterial(material);
        });
    }

    /**
     * Checks the double sided flag.
     */
    @Test
    void of_whenDoubleSided_returnsPbrMaterials() {
        assertOnly(GeometryFeature.PBR_MATERIALS, chunk -> {
            final var material = new Material();
            material.setDoubleSided(true);
            chunk.setMaterial(material);
        });
    }

    /**
     * Checks textures.
     */
    @Test
    void of_whenTexture_returnsTextures() {
        assertOnly(GeometryFeature.TEXTURES, chunk -> {
            final var material = new Material();
            material.setDiffuseTextureMap(new Texture(TEXTURE_ID));
            chunk.setMaterial(material);
        });
    }

    /**
     * Checks texture sampling.
     */
    @Test
    void of_whenNonDefaultSampling_returnsTexturesAndSampling() {
        final var chunk = new DataChunk();
        final var material = new Material();
        final var texture = new Texture(TEXTURE_ID);
        texture.setScaleU(SCALE);
        material.setAmbientTextureMap(texture);
        chunk.setMaterial(material);

        assertEquals(EnumSet.of(GeometryFeature.TEXTURES, GeometryFeature.TEXTURE_SAMPLING),
                GeometryFeatures.of(chunk));
    }

    /**
     * Applies a setup to a chunk and checks that only one feature is found.
     *
     * @param expected feature that must be the only one.
     * @param setup    modification of the chunk.
     */
    private static void assertOnly(final GeometryFeature expected, final Consumer<DataChunk> setup) {
        final var chunk = new DataChunk();
        setup.accept(chunk);

        assertEquals(EnumSet.of(expected), GeometryFeatures.of(chunk));
    }
}
