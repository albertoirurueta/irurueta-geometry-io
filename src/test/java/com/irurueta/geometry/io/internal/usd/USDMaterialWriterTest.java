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
import com.irurueta.geometry.io.GeometryFeature;
import com.irurueta.geometry.io.Material;
import com.irurueta.geometry.io.OBJMaterial;
import com.irurueta.geometry.io.Texture;
import com.irurueta.geometry.io.TextureWrapMode;
import com.irurueta.geometry.io.ThreeDSMaterial;
import com.irurueta.geometry.io.USDUpAxis;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;


import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link USDMaterialWriter}, checked on the text written by {@link USDALayerWriter}.
 */
class USDMaterialWriterTest {

    /**
     * Name of the first image.
     */
    private static final String IMAGE_A = "a.png";

    /**
     * Name of the second image.
     */
    private static final String IMAGE_B = "b.png";

    /**
     * Name of the third image.
     */
    private static final String IMAGE_C = "c.png";

    /**
     * Identifier of the first texture.
     */
    private static final int ID_A = 1;

    /**
     * Identifier of the second texture.
     */
    private static final int ID_B = 2;

    /**
     * Identifier of the third texture.
     */
    private static final int ID_C = 3;

    /**
     * Folder of the images in the layer.
     */
    private static final String FOLDER = "textures/";

    /**
     * Path of the first material written in the root prim.
     */
    private static final String MATERIAL_PATH = "/Root/Material";

    /**
     * Path of the second material written with the same name.
     */
    private static final String SECOND_MATERIAL_PATH = "/Root/Material_1";

    /**
     * Property of the surface shader that connects the base color to the output of a texture.
     */
    private static final String DIFFUSE_CONNECTION =
            "color3f inputs:diffuseColor.connect = </Root/Material/BaseColorTexture.outputs:rgb>";

    /**
     * Property of the surface shader that connects the opacity to the one of the vertices.
     */
    private static final String OPACITY_CONNECTION =
            "float inputs:opacity.connect = </Root/Material/DisplayOpacityReader.outputs:result>";

    /**
     * Red component of the base color.
     */
    private static final float RED = 0.5f;

    /**
     * Green component of the base color.
     */
    private static final float GREEN = 0.25f;

    /**
     * Blue component of the base color.
     */
    private static final float BLUE = 1.0f;

    /**
     * Alpha component of the base color.
     */
    private static final float ALPHA = 0.5f;

    /**
     * Metallic factor.
     */
    private static final float METALLIC = 0.75f;

    /**
     * Roughness factor.
     */
    private static final float ROUGHNESS = 0.125f;

    /**
     * Alpha cutoff.
     */
    private static final float CUTOFF = 0.4f;

    /**
     * Value of a factor that is above the valid range.
     */
    private static final float TOO_BIG = 7.0f;

    /**
     * Horizontal scale of a texture.
     */
    private static final float SCALE_U = 2.0f;

    /**
     * Vertical offset of a texture.
     */
    private static final float OFFSET_V = 0.5f;

    /**
     * Emissive red component that is greater than 1.
     */
    private static final float EMISSIVE_RED = 4.0f;

    /**
     * Phong diffuse component.
     */
    private static final short DIFFUSE = 255;

    /**
     * Number of materials written in the test of repeated instances.
     */
    private static final int REPEATS = 5;

    /**
     * Output of the layer.
     */
    private ByteArrayOutputStream out;

    /**
     * Layer where the materials are written, with the root prim open.
     */
    private USDALayerWriter layer;

    /**
     * Writer under test.
     */
    private USDMaterialWriter writer;

    /**
     * Creates a layer with the root prim open and a writer of materials.
     *
     * @throws IOException           if the layer cannot be written.
     * @throws GeometryDataException if the layer cannot be started.
     */
    @BeforeEach
    void setUp() throws IOException, GeometryDataException {
        out = new ByteArrayOutputStream();
        layer = new USDALayerWriter(out);
        layer.begin(USDFormat.ROOT_PRIM, USDFormat.DEFAULT_METERS_PER_UNIT, USDUpAxis.Y);
        layer.beginPrim(USDFormat.TYPE_XFORM, USDFormat.ROOT_PRIM, USDLayerWriter.PrimOptions.NONE);
        writer = new USDMaterialWriter(layer, new USDNames.Unique());
    }

    /**
     * Checks that a chunk without material and without colors needs no binding.
     *
     * @throws IOException           never.
     * @throws GeometryDataException never.
     */
    @Test
    void write_whenNoMaterialAndNoColors_returnsNullAndWritesNothing() throws IOException, GeometryDataException {
        assertNull(writer.write(null, true, true, false, false));

        assertFalse(text().contains("Material"));
    }

    /**
     * Checks that chunks with colors and no material share one material that reads {@code displayColor}.
     *
     * @throws IOException           never.
     * @throws GeometryDataException never.
     */
    @Test
    void write_whenNoMaterialAndColors_writesOneColorMaterial() throws IOException, GeometryDataException {
        final var first = writer.write(null, false, false, true, false);
        final var second = writer.write(null, true, false, true, false);

        assertSame(first, second);
        assertEquals(MATERIAL_PATH, first.path());
        assertTrue(first.lostFeatures().isEmpty());
        assertEquals("""
                #usda 1.0
                (
                    defaultPrim = "Root"
                    metersPerUnit = 1
                    upAxis = "Y"
                )

                def Xform "Root"
                {

                    def Material "Material"
                    {
                        token outputs:surface.connect = </Root/Material/Surface.outputs:surface>

                        def Shader "DisplayColorReader"
                        {
                            uniform token info:id = "UsdPrimvarReader_float3"
                            float3 outputs:result
                            string inputs:varname = "displayColor"
                        }

                        def Shader "Surface"
                        {
                            uniform token info:id = "UsdPreviewSurface"
                            token outputs:surface
                            color3f inputs:diffuseColor.connect = </Root/Material/DisplayColorReader.outputs:result>
                        }
                    }
                }
                """, text());
    }

    /**
     * Checks that the material reads the colors, and that the constant base color is given as their factor.
     *
     * @throws IOException           never.
     * @throws GeometryDataException never.
     */
    @Test
    void write_whenColorsAndConstantBaseColor_returnsColorFactor() throws IOException, GeometryDataException {
        final var material = new Material();
        material.setBaseColor(RED, GREEN, BLUE, ALPHA);
        material.setAlphaMode(AlphaMode.BLEND);

        final var binding = writer.write(material, false, false, true, false);

        final var text = text();
        assertTrue(text.contains("color3f inputs:diffuseColor.connect = "
                + "</Root/Material/DisplayColorReader.outputs:result>"));
        assertFalse(text.contains("inputs:diffuseColor = "));
        assertTrue(text.contains("float inputs:opacity = 0.5"));
        assertArrayEquals(new float[]{RED, GREEN, BLUE, 1.0f}, binding.colorFactor());
        assertTrue(binding.lostFeatures().isEmpty());
    }

    /**
     * Checks that the opacity reads the one of the vertices when they are translucent, and that the alpha of the base
     * color is part of the factor.
     *
     * @throws IOException           never.
     * @throws GeometryDataException never.
     */
    @Test
    void write_whenTranslucentColorsAndBlend_readsDisplayOpacity() throws IOException, GeometryDataException {
        final var material = new Material();
        material.setBaseColor(RED, GREEN, BLUE, ALPHA);
        material.setAlphaMode(AlphaMode.BLEND);

        final var binding = writer.write(material, false, false, true, true);

        final var text = text();
        assertTrue(text.contains("uniform token info:id = \"UsdPrimvarReader_float\""));
        assertTrue(text.contains("string inputs:varname = \"displayOpacity\""));
        assertTrue(text.contains(OPACITY_CONNECTION));
        assertFalse(text.contains("inputs:opacity = "));
        assertArrayEquals(new float[]{RED, GREEN, BLUE, ALPHA}, binding.colorFactor());
    }

    /**
     * Checks that a mask also reads the opacity of the vertices, without factors when there is no base color.
     *
     * @throws IOException           never.
     * @throws GeometryDataException never.
     */
    @Test
    void write_whenTranslucentColorsAndMask_readsDisplayOpacityWithThreshold()
            throws IOException, GeometryDataException {
        final var material = new Material();
        material.setAlphaMode(AlphaMode.MASK);
        material.setAlphaCutoff(CUTOFF);

        final var binding = writer.write(material, false, false, true, true);

        assertTrue(text().contains(OPACITY_CONNECTION));
        assertTrue(text().contains("float inputs:opacityThreshold = 0.4"));
        assertNull(binding.colorFactor());
    }

    /**
     * Checks that the opacity of the vertices is not used by an opaque material, as in glTF.
     *
     * @throws IOException           never.
     * @throws GeometryDataException never.
     */
    @Test
    void write_whenTranslucentColorsAndOpaque_hasNoOpacity() throws IOException, GeometryDataException {
        final var material = new Material();
        material.setAlphaMode(AlphaMode.OPAQUE);

        writer.write(material, false, false, true, true);

        assertFalse(text().contains("inputs:opacity"));
    }

    /**
     * Checks that translucent chunks without a material share one that reads their opacity, different from the one of
     * the opaque chunks.
     *
     * @throws IOException           never.
     * @throws GeometryDataException never.
     */
    @Test
    void write_whenNoMaterialAndTranslucentColors_writesOneMaterialWithOpacity()
            throws IOException, GeometryDataException {
        final var first = writer.write(null, false, false, true, true);
        final var second = writer.write(null, false, false, true, true);
        final var opaque = writer.write(null, false, false, true, false);

        assertSame(first, second);
        assertEquals(SECOND_MATERIAL_PATH, opaque.path());
        assertNull(first.colorFactor());
        assertTrue(text().contains(OPACITY_CONNECTION));
        assertFalse(text().contains("inputs:metallic"));
    }

    /**
     * Checks that a black base color is a factor of the colors when it is physically based, but not when it comes
     * from a Phong material.
     *
     * @throws IOException           never.
     * @throws GeometryDataException never.
     */
    @Test
    void write_whenColorsAndBlackColor_onlyPhongIsIgnored() throws IOException, GeometryDataException {
        final var pbr = new Material();
        pbr.setBaseColor(0.0f, 0.0f, 0.0f, 1.0f);
        final var phong = new Material();
        phong.setDiffuseColor((short) 0, (short) 0, (short) 0);

        assertArrayEquals(new float[]{0.0f, 0.0f, 0.0f, 1.0f},
                writer.write(pbr, false, false, true, false).colorFactor());
        assertNull(writer.write(phong, false, false, true, false).colorFactor());
    }

    /**
     * Checks that the factors that a physically based material lacks are written as 1, because the fallbacks of USD
     * are different.
     *
     * @throws IOException           never.
     * @throws GeometryDataException never.
     */
    @Test
    void write_whenMetallicAndRoughnessAreMissing_writesOnes() throws IOException, GeometryDataException {
        final var material = new Material();
        material.setBaseColor(RED, GREEN, BLUE, 1.0f);

        writer.write(material, false, false, false, false);

        assertTrue(text().contains("float inputs:metallic = 1\n"));
        assertTrue(text().contains("float inputs:roughness = 1\n"));
    }

    /**
     * Checks that a base color texture wins over the colors of the chunk.
     *
     * @throws IOException           never.
     * @throws GeometryDataException never.
     */
    @Test
    void write_whenColorsAndBaseColorTexture_textureWins() throws IOException, GeometryDataException {
        final var material = new Material();
        material.setBaseColorTextureMap(register(new Texture(IMAGE_A, ID_A)));

        writer.write(material, true, false, true, false);

        final var text = text();
        assertTrue(text.contains(DIFFUSE_CONNECTION));
        assertFalse(text.contains("DisplayColorReader"));
    }

    /**
     * Checks that a black base color does not hide the base color texture, and that the opacity is kept.
     *
     * @throws IOException           never.
     * @throws GeometryDataException never.
     */
    @Test
    void write_whenBlackBaseColorAndTexture_textureIsNotHidden() throws IOException, GeometryDataException {
        final var material = new Material();
        material.setBaseColor(0.0f, 0.0f, 0.0f, ALPHA);
        material.setBaseColorTextureMap(register(new Texture(IMAGE_A, ID_A)));

        writer.write(material, true, false, false, false);

        assertTrue(text().contains("float4 inputs:scale = (1, 1, 1, 0.5)"));
    }

    /**
     * Checks that colors are used when the base color texture is lost.
     *
     * @throws IOException           never.
     * @throws GeometryDataException never.
     */
    @Test
    void write_whenColorsAndLostBaseColorTexture_colorsAreUsed() throws IOException, GeometryDataException {
        final var material = new Material();
        material.setBaseColorTextureMap(new Texture(IMAGE_A, ID_A));

        final var binding = writer.write(material, true, false, true, false);

        assertEquals(Set.of(GeometryFeature.TEXTURES), binding.lostFeatures());
        assertTrue(text().contains("DisplayColorReader.outputs:result>"));
    }

    /**
     * Checks the constant values of a material, including the clamping of the factors.
     *
     * @throws IOException           never.
     * @throws GeometryDataException never.
     */
    @Test
    void write_whenConstantValues_writesValues() throws IOException, GeometryDataException {
        final var material = new Material();
        material.setBaseColor(RED, GREEN, BLUE, ALPHA);
        material.setMetallicFactor(METALLIC);
        material.setRoughnessFactor(ROUGHNESS);
        material.setEmissiveColor(EMISSIVE_RED, 0.0f, GREEN);

        final var binding = writer.write(material, false, false, false, false);

        assertEquals(MATERIAL_PATH, binding.path());
        assertTrue(binding.lostFeatures().isEmpty());
        assertTrue(text().contains("""
                        def Shader "Surface"
                        {
                            uniform token info:id = "UsdPreviewSurface"
                            token outputs:surface
                            color3f inputs:diffuseColor = (0.5, 0.25, 1)
                            float inputs:metallic = 0.75
                            float inputs:roughness = 0.125
                            color3f inputs:emissiveColor = (4, 0, 0.25)
                        }
                """));
    }

    /**
     * Checks that factors out of range are clamped, and the emissive color is not limited to 1.
     *
     * @throws IOException           never.
     * @throws GeometryDataException never.
     */
    @Test
    void write_whenFactorsOutOfRange_clampsThem() throws IOException, GeometryDataException {
        final var material = new Material();
        material.setMetallicFactor(TOO_BIG);
        material.setRoughnessFactor(0.0f);
        material.setBaseColor(0.0f, TOO_BIG, GREEN, 1.0f);

        writer.write(material, false, false, false, false);

        final var text = text();
        assertTrue(text.contains("float inputs:metallic = 1"));
        assertTrue(text.contains("float inputs:roughness = 0"));
        assertTrue(text.contains("color3f inputs:diffuseColor = (0, 1, 0.25)"));
    }

    /**
     * Checks that a material without any property writes a surface without inputs.
     *
     * @throws IOException           never.
     * @throws GeometryDataException never.
     */
    @Test
    void write_whenMaterialIsEmpty_writesSurfaceWithoutInputs() throws IOException, GeometryDataException {
        writer.write(new Material(), false, false, false, false);

        assertTrue(text().contains("""
                        def Shader "Surface"
                        {
                            uniform token info:id = "UsdPreviewSurface"
                            token outputs:surface
                        }
                """));
    }

    /**
     * Checks that a material is written once for each instance.
     *
     * @throws IOException           never.
     * @throws GeometryDataException never.
     */
    @Test
    void write_whenSameInstanceRepeated_writesOnce() throws IOException, GeometryDataException {
        final var material = new Material();
        material.setMetallicFactor(METALLIC);

        final var first = writer.write(material, false, false, false, false);
        for (var i = 0; i < REPEATS; i++) {
            assertSame(first, writer.write(material, false, false, false, false));
        }

        assertEquals(1, count(text(), "def Material "));
    }

    /**
     * Checks that equal materials that are different instances are written separately, with unique names.
     *
     * @throws IOException           never.
     * @throws GeometryDataException never.
     */
    @Test
    void write_whenEqualMaterialsAreDifferentInstances_writesEachWithUniqueName()
            throws IOException, GeometryDataException {
        final var first = writer.write(new Material(), false, false, false, false);
        final var second = writer.write(new Material(), false, false, false, false);

        assertEquals(MATERIAL_PATH, first.path());
        assertEquals(SECOND_MATERIAL_PATH, second.path());
        assertEquals(2, count(text(), "def Material "));
    }

    /**
     * Checks that the same material is written again when the chunk has different sets of coordinates.
     *
     * @throws IOException           never.
     * @throws GeometryDataException never.
     */
    @Test
    void write_whenSameInstanceWithDifferentSets_writesAgain() throws IOException, GeometryDataException {
        final var material = new Material();
        material.setBaseColorTextureMap(register(new Texture(IMAGE_A, ID_A)));

        final var withSet = writer.write(material, true, false, false, false);
        final var withoutSet = writer.write(material, false, false, false, false);

        assertNotSame(withSet, withoutSet);
        assertTrue(withSet.lostFeatures().isEmpty());
        assertEquals(Set.of(GeometryFeature.TEXTURES), withoutSet.lostFeatures());
    }

    /**
     * Checks that the name of an OBJ material becomes an identifier and the original goes to the display name.
     *
     * @throws IOException           never.
     * @throws GeometryDataException never.
     */
    @Test
    void write_whenObjMaterialHasName_usesIdentifierAndDisplayName() throws IOException, GeometryDataException {
        final var binding = writer.write(new OBJMaterial("wood floor"), false, false, false, false);

        assertEquals("/Root/wood_floor", binding.path());
        assertTrue(text().contains("def Material \"wood_floor\" (\n        displayName = \"wood floor\"\n    )"));
    }

    /**
     * Checks that a name that is already an identifier has no display name.
     *
     * @throws IOException           never.
     * @throws GeometryDataException never.
     */
    @Test
    void write_whenThreeDSMaterialNameIsIdentifier_hasNoDisplayName() throws IOException, GeometryDataException {
        final var binding = writer.write(new ThreeDSMaterial("steel"), false, false, false, false);

        assertEquals("/Root/steel", binding.path());
        assertFalse(text().contains("displayName"));
    }

    /**
     * Checks that materials with the same name get different prims.
     *
     * @throws IOException           never.
     * @throws GeometryDataException never.
     */
    @Test
    void write_whenNamesRepeat_givesUniqueNames() throws IOException, GeometryDataException {
        final var first = writer.write(new OBJMaterial("m"), false, false, false, false);
        final var second = writer.write(new OBJMaterial("m"), false, false, false, false);

        assertEquals("/Root/m", first.path());
        assertEquals("/Root/m_1", second.path());
    }

    /**
     * Checks the shaders written for a material with all its maps.
     *
     * @throws IOException           never.
     * @throws GeometryDataException never.
     */
    @Test
    void write_whenAllMaps_writesTexturesAndConnections() throws IOException, GeometryDataException {
        final var material = new Material();
        material.setBaseColor(RED, GREEN, BLUE, ALPHA);
        material.setAlphaMode(AlphaMode.BLEND);
        material.setMetallicFactor(METALLIC);
        material.setRoughnessFactor(ROUGHNESS);
        material.setEmissiveColor(EMISSIVE_RED, 0.0f, GREEN);
        material.setBaseColorTextureMap(register(new Texture(IMAGE_A, ID_A)));
        final var metallicRoughness = register(new Texture(IMAGE_B, ID_B));
        material.setMetallicTextureMap(metallicRoughness);
        material.setRoughnessTextureMap(metallicRoughness);
        material.setNormalTextureMap(register(new Texture(IMAGE_C, ID_C)));
        material.setOcclusionTextureMap(register(new Texture(IMAGE_A, ID_A)));
        material.setEmissiveTextureMap(register(new Texture(IMAGE_B, ID_B)));

        final var binding = writer.write(material, true, false, false, false);

        assertTrue(binding.lostFeatures().isEmpty());
        assertEquals("""

                    def Material "Material"
                    {
                        token outputs:surface.connect = </Root/Material/Surface.outputs:surface>

                        def Shader "stReader"
                        {
                            uniform token info:id = "UsdPrimvarReader_float2"
                            float2 outputs:result
                            string inputs:varname = "st"
                        }

                        def Shader "BaseColorTexture"
                        {
                            uniform token info:id = "UsdUVTexture"
                            float3 outputs:rgb
                            float outputs:r
                            float outputs:g
                            float outputs:b
                            float outputs:a
                            asset inputs:file = @textures/a.png@
                            float2 inputs:st.connect = </Root/Material/stReader.outputs:result>
                            token inputs:wrapS = "repeat"
                            token inputs:wrapT = "repeat"
                            float4 inputs:scale = (0.5, 0.25, 1, 0.5)
                            token inputs:sourceColorSpace = "sRGB"
                        }

                        def Shader "MetallicRoughnessTexture"
                        {
                            uniform token info:id = "UsdUVTexture"
                            float3 outputs:rgb
                            float outputs:r
                            float outputs:g
                            float outputs:b
                            float outputs:a
                            asset inputs:file = @textures/b.png@
                            float2 inputs:st.connect = </Root/Material/stReader.outputs:result>
                            token inputs:wrapS = "repeat"
                            token inputs:wrapT = "repeat"
                            float4 inputs:scale = (1, 0.125, 0.75, 1)
                            token inputs:sourceColorSpace = "raw"
                        }

                        def Shader "NormalTexture"
                        {
                            uniform token info:id = "UsdUVTexture"
                            float3 outputs:rgb
                            float outputs:r
                            float outputs:g
                            float outputs:b
                            float outputs:a
                            asset inputs:file = @textures/c.png@
                            float2 inputs:st.connect = </Root/Material/stReader.outputs:result>
                            token inputs:wrapS = "repeat"
                            token inputs:wrapT = "repeat"
                            float4 inputs:scale = (2, 2, 2, 1)
                            float4 inputs:bias = (-1, -1, -1, 0)
                            token inputs:sourceColorSpace = "raw"
                        }

                        def Shader "OcclusionTexture"
                        {
                            uniform token info:id = "UsdUVTexture"
                            float3 outputs:rgb
                            float outputs:r
                            float outputs:g
                            float outputs:b
                            float outputs:a
                            asset inputs:file = @textures/a.png@
                            float2 inputs:st.connect = </Root/Material/stReader.outputs:result>
                            token inputs:wrapS = "repeat"
                            token inputs:wrapT = "repeat"
                            token inputs:sourceColorSpace = "raw"
                        }

                        def Shader "EmissiveTexture"
                        {
                            uniform token info:id = "UsdUVTexture"
                            float3 outputs:rgb
                            float outputs:r
                            float outputs:g
                            float outputs:b
                            float outputs:a
                            asset inputs:file = @textures/b.png@
                            float2 inputs:st.connect = </Root/Material/stReader.outputs:result>
                            token inputs:wrapS = "repeat"
                            token inputs:wrapT = "repeat"
                            float4 inputs:scale = (4, 0, 0.25, 1)
                            token inputs:sourceColorSpace = "sRGB"
                        }

                        def Shader "Surface"
                        {
                            uniform token info:id = "UsdPreviewSurface"
                            token outputs:surface
                            color3f inputs:diffuseColor.connect = </Root/Material/BaseColorTexture.outputs:rgb>
                            float inputs:opacity.connect = </Root/Material/BaseColorTexture.outputs:a>
                            float inputs:metallic.connect = </Root/Material/MetallicRoughnessTexture.outputs:b>
                            float inputs:roughness.connect = </Root/Material/MetallicRoughnessTexture.outputs:g>
                            normal3f inputs:normal.connect = </Root/Material/NormalTexture.outputs:rgb>
                            float inputs:occlusion.connect = </Root/Material/OcclusionTexture.outputs:r>
                            color3f inputs:emissiveColor.connect = </Root/Material/EmissiveTexture.outputs:rgb>
                        }
                    }
                }
                """, text().substring(text().indexOf("\n    def Material")));
    }

    /**
     * Checks that metallic and roughness maps that are different images are read each from its own channel.
     *
     * @throws IOException           never.
     * @throws GeometryDataException never.
     */
    @Test
    void write_whenMetallicAndRoughnessAreDifferentImages_writesTwoTextures()
            throws IOException, GeometryDataException {
        final var material = new Material();
        material.setMetallicFactor(METALLIC);
        material.setRoughnessFactor(ROUGHNESS);
        material.setMetallicTextureMap(register(new Texture(IMAGE_A, ID_A)));
        material.setRoughnessTextureMap(register(new Texture(IMAGE_B, ID_B)));

        final var binding = writer.write(material, true, false, false, false);

        final var text = text();
        assertTrue(binding.lostFeatures().isEmpty());
        assertTrue(text.contains("asset inputs:file = @textures/a.png@"));
        assertTrue(text.contains("asset inputs:file = @textures/b.png@"));
        assertTrue(text.contains("float4 inputs:scale = (1, 1, 0.75, 1)"));
        assertTrue(text.contains("float4 inputs:scale = (1, 0.125, 1, 1)"));
        assertTrue(text.contains("float inputs:metallic.connect = </Root/Material/MetallicTexture.outputs:b>"));
        assertTrue(text.contains("float inputs:roughness.connect = </Root/Material/RoughnessTexture.outputs:g>"));
    }

    /**
     * Checks that metallic and roughness maps of the same image with different sampling are not merged.
     *
     * @throws IOException           never.
     * @throws GeometryDataException never.
     */
    @Test
    void write_whenSameImageWithDifferentSampling_writesTwoTextures() throws IOException, GeometryDataException {
        final var metallic = register(new Texture(IMAGE_A, ID_A));
        final var roughness = register(new Texture(IMAGE_A, ID_A));
        roughness.setWrapModeU(TextureWrapMode.MIRRORED_REPEAT);
        final var material = new Material();
        material.setMetallicTextureMap(metallic);
        material.setRoughnessTextureMap(roughness);

        writer.write(material, true, false, false, false);

        assertEquals(2, count(text(), "UsdUVTexture"));
        assertTrue(text().contains("token inputs:wrapS = \"mirror\""));
    }

    /**
     * Checks that only a metallic map is written when there is no roughness map, whose factor is 1.
     *
     * @throws IOException           never.
     * @throws GeometryDataException never.
     */
    @Test
    void write_whenOnlyMetallicMap_connectsOnlyMetallic() throws IOException, GeometryDataException {
        final var material = new Material();
        material.setMetallicTextureMap(register(new Texture(IMAGE_A, ID_A)));

        writer.write(material, true, false, false, false);

        assertTrue(text().contains("float inputs:metallic.connect = "));
        assertFalse(text().contains("inputs:roughness.connect"));
        assertTrue(text().contains("float inputs:roughness = 1\n"));
    }

    /**
     * Checks that a map of the metallic and roughness image that is lost leaves the constant value.
     *
     * @throws IOException           never.
     * @throws GeometryDataException never.
     */
    @Test
    void write_whenMetallicAndRoughnessImagesAreMissing_writesConstantsAndReportsTextures()
            throws IOException, GeometryDataException {
        final var material = new Material();
        material.setMetallicFactor(METALLIC);
        material.setRoughnessFactor(ROUGHNESS);
        material.setMetallicTextureMap(new Texture(IMAGE_A, ID_A));
        material.setRoughnessTextureMap(new Texture(IMAGE_B, ID_B));

        final var binding = writer.write(material, true, false, false, false);

        assertEquals(Set.of(GeometryFeature.TEXTURES), binding.lostFeatures());
        assertTrue(text().contains("float inputs:metallic = 0.75"));
        assertTrue(text().contains("float inputs:roughness = 0.125"));
    }

    /**
     * Checks that a texture whose image was not registered is lost.
     *
     * @throws IOException           never.
     * @throws GeometryDataException never.
     */
    @Test
    void write_whenImageIsNotRegistered_reportsLostTextures() throws IOException, GeometryDataException {
        final var material = new Material();
        material.setBaseColor(RED, GREEN, BLUE, 1.0f);
        material.setBaseColorTextureMap(new Texture(IMAGE_A, ID_A));
        material.setNormalTextureMap(new Texture(IMAGE_B, ID_B));
        material.setOcclusionTextureMap(new Texture(ID_C));
        material.setEmissiveTextureMap(new Texture(IMAGE_C, ID_C));

        final var binding = writer.write(material, true, true, false, false);

        assertEquals(Set.of(GeometryFeature.TEXTURES), binding.lostFeatures());
        final var text = text();
        assertFalse(text.contains("UsdUVTexture"));
        assertTrue(text.contains("color3f inputs:diffuseColor = (0.5, 0.25, 1)"));
    }

    /**
     * Checks that a texture registered by its identifier (no file name) is found.
     *
     * @throws IOException           never.
     * @throws GeometryDataException never.
     */
    @Test
    void registerImage_whenTextureHasNoFileName_isFoundById() throws IOException, GeometryDataException {
        final var texture = new Texture(ID_A);
        writer.registerImage(texture, FOLDER + "image_1.png");
        final var material = new Material();
        material.setBaseColorTextureMap(new Texture(ID_A));

        final var binding = writer.write(material, true, false, false, false);

        assertTrue(binding.lostFeatures().isEmpty());
        assertTrue(text().contains("asset inputs:file = @textures/image_1.png@"));
    }

    /**
     * Checks that registering an image twice keeps the first path.
     *
     * @throws IOException           never.
     * @throws GeometryDataException never.
     */
    @Test
    void registerImage_whenAlreadyRegistered_keepsFirstPath() throws IOException, GeometryDataException {
        final var texture = new Texture(IMAGE_A, ID_A);
        writer.registerImage(texture, FOLDER + IMAGE_A);
        writer.registerImage(texture, FOLDER + IMAGE_B);
        final var material = new Material();
        material.setBaseColorTextureMap(texture);

        writer.write(material, true, false, false, false);

        assertTrue(text().contains("@textures/a.png@"));
        assertFalse(text().contains("@textures/b.png@"));
    }

    /**
     * Checks that a texture of the second set of coordinates reads {@code st1}.
     *
     * @throws IOException           never.
     * @throws GeometryDataException never.
     */
    @Test
    void write_whenTextureUsesSecondSet_readsSt1() throws IOException, GeometryDataException {
        final var texture = register(new Texture(IMAGE_A, ID_A));
        texture.setTextureCoordinatesSet(1);
        final var other = register(new Texture(IMAGE_B, ID_B));
        final var material = new Material();
        material.setBaseColorTextureMap(texture);
        material.setOcclusionTextureMap(other);

        final var binding = writer.write(material, true, true, false, false);

        final var text = text();
        assertTrue(binding.lostFeatures().isEmpty());
        assertTrue(text.contains("def Shader \"st1Reader\""));
        assertTrue(text.contains("string inputs:varname = \"st1\""));
        assertTrue(text.contains("float2 inputs:st.connect = </Root/Material/st1Reader.outputs:result>"));
        assertTrue(text.contains("float2 inputs:st.connect = </Root/Material/stReader.outputs:result>"));
        assertEquals(1, count(text, "def Shader \"st1Reader\""));
    }

    /**
     * Checks that a texture whose set of coordinates the chunk lacks is lost.
     *
     * @throws IOException           never.
     * @throws GeometryDataException never.
     */
    @Test
    void write_whenChunkLacksTheSet_reportsLostTextures() throws IOException, GeometryDataException {
        final var texture = register(new Texture(IMAGE_A, ID_A));
        texture.setTextureCoordinatesSet(1);
        final var material = new Material();
        material.setBaseColorTextureMap(texture);

        final var binding = writer.write(material, true, false, false, false);

        assertEquals(Set.of(GeometryFeature.TEXTURES), binding.lostFeatures());
        assertFalse(text().contains("UsdUVTexture"));
    }

    /**
     * Checks the tokens of the wrap modes.
     *
     * @throws IOException           never.
     * @throws GeometryDataException never.
     */
    @Test
    void write_whenWrapModesAreSet_writesTokens() throws IOException, GeometryDataException {
        final var texture = register(new Texture(IMAGE_A, ID_A));
        texture.setWrapModeU(TextureWrapMode.CLAMP_TO_EDGE);
        texture.setWrapModeV(TextureWrapMode.MIRRORED_REPEAT);
        final var material = new Material();
        material.setBaseColorTextureMap(texture);

        writer.write(material, true, false, false, false);

        assertTrue(text().contains("token inputs:wrapS = \"clamp\"\n"));
        assertTrue(text().contains("token inputs:wrapT = \"mirror\"\n"));
    }

    /**
     * Checks that a texture with scale and offset reads its coordinates through a {@code UsdTransform2d}.
     *
     * @throws IOException           never.
     * @throws GeometryDataException never.
     */
    @Test
    void write_whenTextureHasScaleAndOffset_writesTransform2d() throws IOException, GeometryDataException {
        final var texture = register(new Texture(IMAGE_A, ID_A));
        texture.setScaleU(SCALE_U);
        texture.setOffsetV(OFFSET_V);
        final var plain = register(new Texture(IMAGE_B, ID_B));
        final var material = new Material();
        material.setBaseColorTextureMap(texture);
        material.setNormalTextureMap(plain);

        writer.write(material, true, false, false, false);

        final var text = text();
        assertTrue(text.contains("""
                        def Shader "BaseColorTextureTransform"
                        {
                            uniform token info:id = "UsdTransform2d"
                            float2 outputs:result
                            float2 inputs:in.connect = </Root/Material/stReader.outputs:result>
                            float inputs:rotation = 0
                            float2 inputs:scale = (2, 1)
                            float2 inputs:translation = (0, 0.5)
                        }
                """));
        assertTrue(text.contains(
                "float2 inputs:st.connect = </Root/Material/BaseColorTextureTransform.outputs:result>"));
        assertEquals(1, count(text, "UsdTransform2d"));
    }

    /**
     * Checks that a scale that is not finite is written as 0.
     *
     * @throws IOException           never.
     * @throws GeometryDataException never.
     */
    @Test
    void write_whenScaleIsNotFinite_writesZero() throws IOException, GeometryDataException {
        final var texture = register(new Texture(IMAGE_A, ID_A));
        texture.setScaleU(Float.POSITIVE_INFINITY);
        texture.setOffsetU(Float.NaN);
        final var material = new Material();
        material.setBaseColorTextureMap(texture);

        writer.write(material, true, false, false, false);

        assertTrue(text().contains("float2 inputs:scale = (0, 1)"));
        assertTrue(text().contains("float2 inputs:translation = (0, 0)"));
    }

    /**
     * Checks that the opaque mode writes no opacity, even when the base color has alpha.
     *
     * @throws IOException           never.
     * @throws GeometryDataException never.
     */
    @Test
    void write_whenAlphaModeIsOpaque_writesNoOpacity() throws IOException, GeometryDataException {
        final var material = new Material();
        material.setBaseColor(RED, GREEN, BLUE, ALPHA);
        material.setAlphaMode(AlphaMode.OPAQUE);

        writer.write(material, false, false, false, false);

        assertFalse(text().contains("opacity"));
    }

    /**
     * Checks that a base color alpha is ignored when no alpha mode is available.
     *
     * @throws IOException           never.
     * @throws GeometryDataException never.
     */
    @Test
    void write_whenNoAlphaMode_writesNoOpacity() throws IOException, GeometryDataException {
        final var material = new Material();
        material.setBaseColor(RED, GREEN, BLUE, ALPHA);

        writer.write(material, false, false, false, false);

        assertFalse(text().contains("opacity"));
    }

    /**
     * Checks the blend mode: opacity from the alpha and no threshold.
     *
     * @throws IOException           never.
     * @throws GeometryDataException never.
     */
    @Test
    void write_whenAlphaModeIsBlend_writesOpacityWithoutThreshold() throws IOException, GeometryDataException {
        final var material = new Material();
        material.setBaseColor(RED, GREEN, BLUE, ALPHA);
        material.setAlphaMode(AlphaMode.BLEND);

        writer.write(material, false, false, false, false);

        assertTrue(text().contains("float inputs:opacity = 0.5"));
        assertFalse(text().contains("opacityThreshold"));
    }

    /**
     * Checks the mask mode: opacity and the cutoff as threshold.
     *
     * @throws IOException           never.
     * @throws GeometryDataException never.
     */
    @Test
    void write_whenAlphaModeIsMask_writesOpacityAndThreshold() throws IOException, GeometryDataException {
        final var material = new Material();
        material.setBaseColor(RED, GREEN, BLUE, ALPHA);
        material.setAlphaMode(AlphaMode.MASK);
        material.setAlphaCutoff(CUTOFF);

        writer.write(material, false, false, false, false);

        assertTrue(text().contains("float inputs:opacity = 0.5"));
        assertTrue(text().contains("float inputs:opacityThreshold = 0.4"));
    }

    /**
     * Checks that the mask mode without a cutoff uses 0.5.
     *
     * @throws IOException           never.
     * @throws GeometryDataException never.
     */
    @Test
    void write_whenAlphaModeIsMaskWithoutCutoff_usesDefaultThreshold() throws IOException, GeometryDataException {
        final var material = new Material();
        material.setAlphaMode(AlphaMode.MASK);

        writer.write(material, false, false, false, false);

        assertTrue(text().contains("float inputs:opacityThreshold = 0.5"));
        assertFalse(text().contains("float inputs:opacity ="));
    }

    /**
     * Checks that a base color texture feeds the opacity from its alpha channel.
     *
     * @throws IOException           never.
     * @throws GeometryDataException never.
     */
    @Test
    void write_whenAlphaModeIsBlendWithBaseColorTexture_readsAlphaChannel() throws IOException, GeometryDataException {
        final var texture = register(new Texture(IMAGE_A, ID_A));
        final var material = new Material();
        material.setAlphaMode(AlphaMode.BLEND);
        material.setBaseColorTextureMap(texture);
        material.setAlphaTextureMap(texture);

        final var binding = writer.write(material, true, false, false, false);

        assertEquals(Set.of(GeometryFeature.MATERIALS), binding.lostFeatures());
        assertTrue(text().contains("float inputs:opacity.connect = </Root/Material/BaseColorTexture.outputs:a>"));
    }

    /**
     * Checks that an alpha map that is not the image of the base color is lost.
     *
     * @throws IOException           never.
     * @throws GeometryDataException never.
     */
    @Test
    void write_whenAlphaMapIsAnotherImage_reportsLostTextures() throws IOException, GeometryDataException {
        final var material = new Material();
        material.setBaseColorTextureMap(register(new Texture(IMAGE_A, ID_A)));
        material.setAlphaTextureMap(register(new Texture(IMAGE_B, ID_B)));

        final var binding = writer.write(material, true, false, false, false);

        assertEquals(Set.of(GeometryFeature.TEXTURES, GeometryFeature.MATERIALS), binding.lostFeatures());
    }

    /**
     * Checks that an alpha map without base color map is lost.
     *
     * @throws IOException           never.
     * @throws GeometryDataException never.
     */
    @Test
    void write_whenAlphaMapHasNoBaseColorMap_reportsLostTextures() throws IOException, GeometryDataException {
        final var material = new Material();
        material.setAlphaTextureMap(register(new Texture(IMAGE_B, ID_B)));

        final var binding = writer.write(material, true, false, false, false);

        assertEquals(Set.of(GeometryFeature.TEXTURES, GeometryFeature.MATERIALS), binding.lostFeatures());
    }

    /**
     * Checks that an alpha map of an image that is not registered is lost.
     *
     * @throws IOException           never.
     * @throws GeometryDataException never.
     */
    @Test
    void write_whenAlphaMapImageIsNotRegistered_reportsLostTextures() throws IOException, GeometryDataException {
        final var material = new Material();
        material.setBaseColorTextureMap(new Texture(IMAGE_A, ID_A));
        material.setAlphaTextureMap(new Texture(IMAGE_A, ID_A));

        final var binding = writer.write(material, true, false, false, false);

        assertEquals(Set.of(GeometryFeature.TEXTURES, GeometryFeature.MATERIALS), binding.lostFeatures());
    }

    /**
     * Checks that ambient, specular and bump maps are lost.
     *
     * @throws IOException           never.
     * @throws GeometryDataException never.
     */
    @Test
    void write_whenAmbientSpecularOrBumpMaps_reportsLostTextures() throws IOException, GeometryDataException {
        final var ambient = new Material();
        ambient.setAmbientTextureMap(register(new Texture(IMAGE_A, ID_A)));
        final var specular = new Material();
        specular.setSpecularTextureMap(register(new Texture(IMAGE_A, ID_A)));
        final var bump = new Material();
        bump.setBumpTextureMap(register(new Texture(IMAGE_A, ID_A)));

        assertTrue(writer.write(ambient, true, false, false, false).lostFeatures().contains(GeometryFeature.TEXTURES));
        assertTrue(writer.write(specular, true, false, false, false).lostFeatures().contains(GeometryFeature.TEXTURES));
        assertTrue(writer.write(bump, true, false, false, false).lostFeatures().contains(GeometryFeature.TEXTURES));
    }

    /**
     * Checks that a Phong material is converted and reported as an approximation, and that its diffuse map becomes
     * the base color map.
     *
     * @throws IOException           never.
     * @throws GeometryDataException never.
     */
    @Test
    void write_whenPhongMaterial_convertsAndReportsMaterials() throws IOException, GeometryDataException {
        final var material = new Material();
        material.setDiffuseRedColor(DIFFUSE);
        material.setDiffuseGreenColor((short) 0);
        material.setDiffuseBlueColor((short) 0);
        material.setDiffuseTextureMap(register(new Texture(IMAGE_A, ID_A)));

        final var binding = writer.write(material, true, false, false, false);

        assertEquals(Set.of(GeometryFeature.MATERIALS), binding.lostFeatures());
        assertTrue(text().contains(DIFFUSE_CONNECTION));
        assertTrue(text().contains("float inputs:metallic = 0"));
        assertTrue(text().contains("float inputs:roughness = 1"));
    }

    /**
     * Checks that the material is never modified.
     *
     * @throws IOException           never.
     * @throws GeometryDataException never.
     */
    @Test
    void write_whenPhongMaterial_doesNotModifyIt() throws IOException, GeometryDataException {
        final var material = new Material();
        material.setDiffuseRedColor(DIFFUSE);

        writer.write(material, false, false, false, false);

        assertFalse(material.isBaseColorRedAvailable());
        assertFalse(material.isMetallicFactorAvailable());
    }

    /**
     * Checks that the set of lost features of a binding cannot be modified through the argument.
     */
    @Test
    void constructor_whenBindingIsCreated_copiesLostFeatures() {
        final var lost = new HashSet<>(Set.of(GeometryFeature.TEXTURES));

        final var binding = new USDMaterialWriter.Binding(MATERIAL_PATH, lost, null);
        lost.clear();

        assertEquals(Set.of(GeometryFeature.TEXTURES), binding.lostFeatures());
    }

    /**
     * Registers the image of a texture with the path that the tests expect.
     *
     * @param texture texture.
     * @return the same texture.
     */
    private Texture register(final Texture texture) {
        writer.registerImage(texture, FOLDER + (texture.isFileNameAvailable() ? texture.getFileName() : "image"));
        return texture;
    }

    /**
     * Ends the layer and gets its text.
     *
     * @return text of the layer.
     * @throws IOException never.
     */
    private String text() throws IOException {
        if (layer.getDepth() > 0) {
            layer.endPrim();
            layer.end();
        }
        return out.toString(StandardCharsets.UTF_8);
    }

    /**
     * Counts the occurrences of a text.
     *
     * @param text   text to search in.
     * @param needle text to count.
     * @return number of occurrences.
     */
    private static int count(final String text, final String needle) {
        var result = 0;
        var index = text.indexOf(needle);
        while (index >= 0) {
            result++;
            index = text.indexOf(needle, index + needle.length());
        }
        return result;
    }
}
