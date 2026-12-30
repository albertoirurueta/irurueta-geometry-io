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
import com.irurueta.geometry.io.Illumination;
import com.irurueta.geometry.io.Material;
import com.irurueta.geometry.io.OBJMaterial;
import com.irurueta.geometry.io.Texture;
import com.irurueta.geometry.io.TextureWrapMode;
import com.irurueta.geometry.io.ThreeDSMaterial;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;


import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests {@link GLTFMaterialWriter}.
 */
class GLTFMaterialWriterTest {

    /**
     * Name of the first image.
     */
    private static final String IMAGE_A = "a.png";

    /**
     * Name of the second image.
     */
    private static final String IMAGE_B = "b.jpg";

    /**
     * Identifier of the first texture.
     */
    private static final int ID_A = 1;

    /**
     * Identifier of the second texture.
     */
    private static final int ID_B = 2;

    /**
     * Buffer view that holds an image.
     */
    private static final int BUFFER_VIEW = 7;

    /**
     * Media type of PNG images.
     */
    private static final String PNG = "image/png";

    /**
     * Media type of JPEG images.
     */
    private static final String JPEG = "image/jpeg";

    /**
     * Name of the texture transform extension.
     */
    private static final String TRANSFORM = "KHR_texture_transform";

    /**
     * Name of the emissive strength extension.
     */
    private static final String STRENGTH = "KHR_materials_emissive_strength";

    /**
     * Value used for a factor.
     */
    private static final float HALF = 0.5f;

    /**
     * Value used for a factor.
     */
    private static final float QUARTER = 0.25f;

    /**
     * Factor over the valid range.
     */
    private static final float OVER = 2.0f;

    /**
     * Scale used in transforms.
     */
    private static final float SCALE_V = 3.0f;

    /**
     * Transparency in percent.
     */
    private static final short TRANSPARENCY = 50;

    /**
     * Animated emissive peak over 1.
     */
    private static final float PEAK = 4.0f;

    /**
     * JSON of a rough material.
     */
    private static final String ROUGH = "{\"pbrMetallicRoughness\":{\"roughnessFactor\":0.5}}";

    /**
     * JSON of a metallic material.
     */
    private static final String METALLIC = "{\"pbrMetallicRoughness\":{\"metallicFactor\":0.5}}";

    /**
     * Writer under test.
     */
    private GLTFMaterialWriter writer;

    /**
     * Creates a writer with the two images registered.
     */
    @BeforeEach
    void setUp() {
        writer = new GLTFMaterialWriter();
        writer.registerImage(IMAGE_A, "a.png", -1, PNG);
        writer.registerImage(IMAGE_B, null, BUFFER_VIEW, JPEG);
    }

    /**
     * Checks that an empty material is written as an empty object and that nothing is lost.
     */
    @Test
    void register_whenMaterialIsEmpty_writesEmptyObjectWithoutLoss() {
        final var result = writer.register(new Material(), true, true);

        assertEquals(0, result.index());
        assertTrue(result.lostFeatures().isEmpty());
        assertEquals(List.of("{}"), writer.getMaterials());
        assertTrue(writer.getExtensionsUsed().isEmpty());
    }

    /**
     * Checks that images are written with a URI or a buffer view and registered once.
     */
    @Test
    void registerImage_whenKeyIsRepeated_returnsExistingIndex() {
        assertEquals(1, writer.registerImage(IMAGE_B, "other.png", 0, PNG));
        assertEquals(List.of("{\"uri\":\"a.png\",\"mimeType\":\"image/png\"}",
                "{\"bufferView\":7,\"mimeType\":\"image/jpeg\"}"), writer.getImages());
    }

    /**
     * Checks the key of textures with and without file name.
     */
    @Test
    void imageKeyOf_whenTextureHasNoFileName_usesId() {
        assertEquals(IMAGE_A, GLTFMaterialWriter.imageKeyOf(new Texture(IMAGE_A, ID_A)));
        assertEquals("#" + ID_B, GLTFMaterialWriter.imageKeyOf(new Texture(ID_B)));
    }

    /**
     * Checks every PBR field.
     */
    @Test
    void register_whenMaterialHasEveryPbrField_writesEveryField() {
        final var material = new Material();
        material.setBaseColor(1.0f, HALF, QUARTER, HALF);
        material.setMetallicFactor(HALF);
        material.setRoughnessFactor(QUARTER);
        material.setAlphaMode(AlphaMode.MASK);
        material.setAlphaCutoff(HALF);
        material.setDoubleSided(true);
        material.setBaseColorTextureMap(new Texture(IMAGE_A, ID_A));
        material.setNormalTextureMap(new Texture(IMAGE_B, ID_B));
        material.setOcclusionTextureMap(new Texture(IMAGE_A, ID_A));
        material.setEmissiveColor(HALF, 0.0f, 1.0f);
        material.setEmissiveTextureMap(new Texture(IMAGE_B, ID_B));

        final var result = writer.register(material, true, false);

        assertTrue(result.lostFeatures().isEmpty());
        assertEquals("{\"pbrMetallicRoughness\":{\"baseColorFactor\":[1.0,0.5,0.25,0.5],"
                + "\"baseColorTexture\":{\"index\":0},\"metallicFactor\":0.5,\"roughnessFactor\":0.25},"
                + "\"normalTexture\":{\"index\":1},\"occlusionTexture\":{\"index\":0},"
                + "\"emissiveTexture\":{\"index\":1},\"emissiveFactor\":[0.5,0.0,1.0],\"alphaMode\":\"MASK\","
                + "\"alphaCutoff\":0.5,\"doubleSided\":true}", writer.getMaterials().getFirst());
        assertEquals(List.of("{\"source\":0}", "{\"source\":1}"), writer.getTextures());
        assertTrue(writer.getSamplers().isEmpty());
    }

    /**
     * Checks that the opaque mode, which is the default of glTF, is omitted and factors are clamped.
     */
    @Test
    void register_whenFactorsAreOutOfRangeAndModeIsOpaque_clampsAndOmitsDefaults() {
        final var material = new Material();
        material.setMetallicFactor(OVER);
        material.setRoughnessFactor(0.0f);
        material.setAlphaMode(AlphaMode.OPAQUE);

        writer.register(material, true, true);

        assertEquals("{\"pbrMetallicRoughness\":{\"metallicFactor\":1.0,\"roughnessFactor\":0.0}}",
                writer.getMaterials().getFirst());
    }

    /**
     * Checks that the alpha cutoff is only written with the {@code MASK} mode, because the Khronos validator warns
     * when it accompanies another mode (the reader always gives the default cutoff).
     */
    @Test
    void register_whenAlphaCutoffAccompaniesBlendOrNoMode_omitsAlphaCutoff() {
        final var blend = new Material();
        blend.setAlphaMode(AlphaMode.BLEND);
        blend.setAlphaCutoff(HALF);
        final var none = new Material();
        none.setAlphaCutoff(HALF);

        writer.register(blend, true, true);
        writer.register(none, true, true);

        assertEquals("{\"alphaMode\":\"BLEND\"}", writer.getMaterials().getFirst());
        assertFalse(writer.getMaterials().getLast().contains("alphaCutoff"));
    }

    /**
     * Checks the conversion of a Phong material and that the source is not modified.
     */
    @Test
    void register_whenMaterialIsPhong_derivesPbrWithoutModifyingSource() {
        final var material = new Material();
        material.setDiffuseColor((short) 0, (short) 0, (short) 0);
        material.setTransparency(TRANSPARENCY);
        material.setDiffuseTextureMap(new Texture(IMAGE_A, ID_A));

        final var result = writer.register(material, true, true);

        assertEquals(Set.of(GeometryFeature.MATERIALS), result.lostFeatures());
        assertEquals("{\"pbrMetallicRoughness\":{\"baseColorFactor\":[0.0,0.0,0.0,0.5],"
                + "\"baseColorTexture\":{\"index\":0},\"metallicFactor\":0.0,\"roughnessFactor\":1.0},"
                + "\"alphaMode\":\"BLEND\"}", writer.getMaterials().getFirst());
        assertFalse(material.isBaseColorAvailable());
        assertFalse(material.isMetallicFactorAvailable());
        assertFalse(material.isAlphaModeAvailable());
        assertFalse(material.isBaseColorTextureMapAvailable());
    }

    /**
     * Checks that ambient, specular and bump maps are lost.
     */
    @Test
    void register_whenMaterialHasAmbientSpecularAndBumpMaps_losesTextures() {
        final var ambient = new Material();
        ambient.setAmbientTextureMap(new Texture(IMAGE_A, ID_A));
        final var specular = new Material();
        specular.setSpecularTextureMap(new Texture(IMAGE_A, ID_A));
        final var bump = new Material();
        bump.setBumpTextureMap(new Texture(IMAGE_A, ID_A));

        for (final var material : List.of(ambient, specular, bump)) {
            assertTrue(writer.register(material, true, true).lostFeatures().contains(GeometryFeature.TEXTURES));
        }
    }

    /**
     * Checks that an alpha map is free when it is the image of the base color and lost otherwise.
     */
    @Test
    void register_whenAlphaMapDiffers_losesTexturesOnlyIfNotBaseColorImage() {
        final var same = new Material();
        same.setBaseColorTextureMap(new Texture(IMAGE_A, ID_A));
        same.setAlphaTextureMap(new Texture(IMAGE_A, ID_A));
        final var different = new Material();
        different.setBaseColorTextureMap(new Texture(IMAGE_A, ID_A));
        different.setAlphaTextureMap(new Texture(IMAGE_B, ID_B));
        final var withoutBase = new Material();
        withoutBase.setAlphaTextureMap(new Texture(IMAGE_A, ID_A));

        assertFalse(writer.register(same, true, true).lostFeatures().contains(GeometryFeature.TEXTURES));
        assertTrue(writer.register(different, true, true).lostFeatures().contains(GeometryFeature.TEXTURES));
        assertTrue(writer.register(withoutBase, true, true).lostFeatures().contains(GeometryFeature.TEXTURES));
    }

    /**
     * Checks that metallic and roughness maps sharing an image are written as one texture.
     */
    @Test
    void register_whenMetallicAndRoughnessShareImage_writesMetallicRoughnessTexture() {
        final var material = new Material();
        material.setMetallicTextureMap(new Texture(IMAGE_A, ID_A));
        material.setRoughnessTextureMap(new Texture(IMAGE_A, ID_A));

        final var result = writer.register(material, true, true);

        assertTrue(result.lostFeatures().isEmpty());
        assertEquals("{\"pbrMetallicRoughness\":{\"metallicRoughnessTexture\":{\"index\":0}}}",
                writer.getMaterials().getFirst());
    }

    /**
     * Checks that metallic and roughness maps with different images, or only one of them, are lost.
     */
    @Test
    void register_whenMetallicAndRoughnessDiffer_losesTextures() {
        final var different = new Material();
        different.setMetallicTextureMap(new Texture(IMAGE_A, ID_A));
        different.setRoughnessTextureMap(new Texture(IMAGE_B, ID_B));
        final var single = new Material();
        single.setRoughnessTextureMap(new Texture(IMAGE_A, ID_A));

        assertTrue(writer.register(different, true, true).lostFeatures().contains(GeometryFeature.TEXTURES));
        assertTrue(writer.register(single, true, true).lostFeatures().contains(GeometryFeature.TEXTURES));
        assertEquals("{}", writer.getMaterials().getFirst());
    }

    /**
     * Checks that a map whose image is not registered is lost.
     */
    @Test
    void register_whenImageIsNotRegistered_losesTextures() {
        final var material = new Material();
        material.setNormalTextureMap(new Texture("missing.gif", ID_A));

        final var result = writer.register(material, true, true);

        assertTrue(result.lostFeatures().contains(GeometryFeature.TEXTURES));
        assertEquals("{}", writer.getMaterials().getFirst());
    }

    /**
     * Checks that a map whose set of texture coordinates is missing is lost, and the second set is written.
     */
    @Test
    void register_whenTextureCoordinatesSetIsMissing_losesTextures() {
        final var texture = new Texture(IMAGE_A, ID_A);
        texture.setTextureCoordinatesSet(1);
        final var material = new Material();
        material.setNormalTextureMap(texture);

        assertTrue(writer.register(material, true, false).lostFeatures().contains(GeometryFeature.TEXTURES));
        final var result = writer.register(material, false, true);

        assertFalse(result.lostFeatures().contains(GeometryFeature.TEXTURES));
        assertEquals("{\"normalTexture\":{\"index\":0,\"texCoord\":1}}", writer.getMaterials().get(result.index()));
    }

    /**
     * Checks the texture transform, with the V axis flipped.
     */
    @Test
    void register_whenTextureHasScaleAndOffset_writesTransformWithFlippedV() {
        final var texture = new Texture(IMAGE_A, ID_A);
        texture.setScaleU(OVER);
        texture.setScaleV(SCALE_V);
        texture.setOffsetU(QUARTER);
        texture.setOffsetV(HALF);
        final var material = new Material();
        material.setNormalTextureMap(texture);

        writer.register(material, true, true);

        assertEquals("{\"normalTexture\":{\"index\":0,\"extensions\":{\"KHR_texture_transform\":"
                + "{\"offset\":[0.25,-2.5],\"scale\":[2.0,3.0]}}}}", writer.getMaterials().getFirst());
        assertEquals(List.of(TRANSFORM), writer.getExtensionsUsed());
    }

    /**
     * Checks every wrap mode.
     */
    @Test
    void register_whenTexturesHaveWrapModes_writesSamplers() {
        final var clamp = new Texture(IMAGE_A, ID_A);
        clamp.setWrapModeU(TextureWrapMode.CLAMP_TO_EDGE);
        final var mirrored = new Texture(IMAGE_A, ID_A);
        mirrored.setWrapModeV(TextureWrapMode.MIRRORED_REPEAT);
        final var material = new Material();
        material.setBaseColorTextureMap(clamp);
        material.setNormalTextureMap(mirrored);

        writer.register(material, true, true);

        assertEquals(List.of("{\"wrapS\":33071,\"wrapT\":10497}", "{\"wrapS\":10497,\"wrapT\":33648}"),
                writer.getSamplers());
        assertEquals(List.of("{\"source\":0,\"sampler\":0}", "{\"source\":0,\"sampler\":1}"), writer.getTextures());
    }

    /**
     * Checks an emissive color over 1.
     */
    @Test
    void register_whenEmissiveIsOverOne_writesFactorAndStrength() {
        final var material = new Material();
        material.setEmissiveColor(OVER, 1.0f, HALF);

        writer.register(material, true, true);

        assertEquals("{\"emissiveFactor\":[1.0,0.5,0.25],\"extensions\":{\"KHR_materials_emissive_strength\":"
                + "{\"emissiveStrength\":2.0}}}", writer.getMaterials().getFirst());
        assertEquals(List.of(STRENGTH), writer.getExtensionsUsed());
    }

    /**
     * Checks an emissive map without color.
     */
    @Test
    void register_whenEmissiveMapHasNoColor_writesWhiteFactor() {
        final var material = new Material();
        material.setEmissiveTextureMap(new Texture(IMAGE_A, ID_A));

        writer.register(material, true, true);

        assertEquals("{\"emissiveTexture\":{\"index\":0},\"emissiveFactor\":[1.0,1.0,1.0]}",
                writer.getMaterials().getFirst());
    }

    /**
     * Checks that equal materials, textures and samplers are stored once.
     */
    @Test
    void register_whenMaterialIsRepeated_returnsSameIndex() {
        final var first = new Material();
        first.setBaseColorTextureMap(new Texture(IMAGE_A, ID_A));
        final var second = new Material();
        second.setBaseColorTextureMap(new Texture(IMAGE_A, ID_A));
        final var other = new Material();
        other.setMetallicFactor(HALF);

        assertEquals(0, writer.register(first, true, true).index());
        assertEquals(0, writer.register(second, true, true).index());
        assertEquals(1, writer.register(other, true, true).index());
        assertEquals(2, writer.getMaterials().size());
        assertEquals(1, writer.getTextures().size());
    }

    /**
     * Checks that names with quotes and control characters are escaped, for OBJ and 3DS materials.
     */
    @Test
    void register_whenNameHasQuotes_escapesName() {
        final var obj = new OBJMaterial("a\"b\\c\n\u0001");
        final var threeDs = new ThreeDSMaterial("it's \"x\"");

        writer.register(obj, true, true);
        writer.register(threeDs, true, true);

        assertEquals("{\"name\":\"a\\\"b\\\\c\\n\\u0001\"}", writer.getMaterials().get(0));
        assertEquals("{\"name\":\"it's \\\"x\\\"\"}", writer.getMaterials().get(1));
    }

    /**
     * Checks that two equal scene materials keep their own positions and do not absorb other materials.
     */
    @Test
    void register_whenSceneMaterialsAreEqual_keepsThemApart() {
        final var first = rough();
        final var second = rough();
        setScene(List.of(first, second));

        assertEquals(0, writer.register(first, true, true).index());
        assertEquals(1, writer.register(second, true, true).index());
        assertEquals(2, writer.register(rough(), true, true).index());
        assertEquals(2, writer.register(rough(), true, true).index());
        assertEquals(List.of(ROUGH, ROUGH, ROUGH), writer.getMaterials());
    }

    /**
     * Checks that positions follow the scene when chunks use the materials in reverse order.
     */
    @Test
    void register_whenSceneMaterialsAreUsedInReverse_keepsSceneOrder() {
        final var first = rough();
        final var second = metallic();
        setScene(List.of(first, second));

        assertEquals(1, writer.register(second, true, true).index());
        assertEquals(0, writer.register(first, true, true).index());
        assertEquals(List.of(ROUGH, METALLIC), writer.getMaterials());
    }

    /**
     * Checks that the instance that chunks share and the one of the scene resolve to the same entry, with the values
     * of the scene.
     */
    @Test
    void register_whenChunkUsesSharedMaterial_writesSceneValues() {
        final var edited = rough();
        final var shared = metallic();
        writer.setSceneMaterials(List.of(edited), List.of(shared), Map.of(), Set.of());

        assertEquals(0, writer.register(shared, true, true).index());
        assertEquals(0, writer.register(edited, true, true).index());
        assertEquals(List.of(ROUGH), writer.getMaterials());
    }

    /**
     * Checks that only the texture maps of the shared material are written.
     */
    @Test
    void register_whenSharedMaterialLacksMap_omitsMap() {
        final var edited = new Material();
        edited.setNormalTextureMap(new Texture(IMAGE_A, ID_A));
        edited.setOcclusionTextureMap(new Texture(IMAGE_A, ID_A));
        final var shared = new Material();
        shared.setOcclusionTextureMap(new Texture(IMAGE_A, ID_A));
        writer.setSceneMaterials(List.of(edited), List.of(shared), Map.of(), Set.of());

        writer.register(shared, true, true);

        assertEquals(List.of("{\"occlusionTexture\":{\"index\":0}}"), writer.getMaterials());
    }

    /**
     * Checks that a use with other texture coordinates gives a variant after the scene materials.
     */
    @Test
    void register_whenSceneMaterialIsUsedWithOtherCoordinates_addsVariant() {
        final var textured = new Material();
        textured.setNormalTextureMap(new Texture(IMAGE_A, ID_A));
        final var other = rough();
        setScene(List.of(textured, other));

        assertEquals(0, writer.register(textured, true, false).index());
        final var variant = writer.register(textured, false, false);
        assertEquals(2, variant.index());
        assertEquals(Set.of(GeometryFeature.TEXTURES), variant.lostFeatures());
        assertEquals(2, writer.register(textured, false, false).index());
        assertEquals(0, writer.register(textured, true, false).index());
        assertEquals(List.of(0, 2), writer.indicesOf(0));
        assertTrue(writer.indicesOf(1).isEmpty());
    }

    /**
     * Checks that materials that no chunk used are written when finishing.
     */
    @Test
    void finishSceneMaterials_whenMaterialsAreUnused_writesThem() {
        final var phong = new Material();
        phong.setDiffuseColor((short) 0, (short) 0, (short) 0);
        final var used = rough();
        setScene(List.of(phong, used));
        writer.register(used, true, true);

        final var lost = writer.finishSceneMaterials();

        assertEquals(Set.of(GeometryFeature.MATERIALS), lost);
        assertEquals(2, writer.getMaterials().size());
        assertEquals(ROUGH, writer.getMaterials().getLast());
        assertEquals(List.of(0), writer.indicesOf(0));
    }

    /**
     * Checks that an animated emissive color over 1 raises the strength and divides the rest color.
     */
    @Test
    void register_whenAnimatedEmissiveIsOverOne_raisesStrength() {
        final var material = new Material();
        material.setEmissiveColor(1.0f, HALF, 0.0f);
        writer.setSceneMaterials(List.of(material), List.of(material), Map.of(0, PEAK), Set.of());

        writer.register(material, true, true);

        assertEquals(PEAK, writer.emissiveStrengthOf(0));
        assertEquals("{\"emissiveFactor\":[0.25,0.125,0.0],\"extensions\":{\"KHR_materials_emissive_strength\":"
                + "{\"emissiveStrength\":4.0}}}", writer.getMaterials().getFirst());
        assertEquals(List.of(STRENGTH), writer.getExtensionsUsed());
    }

    /**
     * Checks that an emissive map without color keeps its rest appearance when the strength is raised.
     */
    @Test
    void register_whenAnimatedEmissiveRaisesStrengthOfMap_dividesWhiteFactor() {
        final var material = new Material();
        material.setEmissiveTextureMap(new Texture(IMAGE_A, ID_A));
        writer.setSceneMaterials(List.of(material), List.of(material), Map.of(0, PEAK), Set.of());

        writer.register(material, true, true);

        assertTrue(writer.getMaterials().getFirst().contains("\"emissiveFactor\":[0.25,0.25,0.25]"));
    }

    /**
     * Checks that the strength is not written when the animated values and the rest color do not exceed 1.
     */
    @Test
    void emissiveStrengthOf_whenValuesDoNotExceedOne_returnsOneWithoutExtension() {
        final var material = new Material();
        material.setEmissiveColor(HALF, HALF, HALF);
        writer.setSceneMaterials(List.of(material), List.of(material), Map.of(0, HALF), Set.of());

        writer.register(material, true, true);

        assertEquals(1.0f, writer.emissiveStrengthOf(0));
        assertTrue(writer.getExtensionsUsed().isEmpty());
    }

    /**
     * Checks that an animated translucency writes the blend mode only if the material sets no mode.
     */
    @Test
    void register_whenOpacityIsAnimatedBelowOne_writesBlendUnlessModeIsSet() {
        final var unset = new Material();
        final var phong = new Material();
        phong.setDiffuseColor((short) 0, (short) 0, (short) 0);
        final var opaque = new Material();
        opaque.setAlphaMode(AlphaMode.OPAQUE);
        final var materials = List.of(unset, phong, opaque);
        writer.setSceneMaterials(materials, materials, Map.of(), Set.of(0, 1, 2));

        writer.finishSceneMaterials();

        assertEquals("{\"alphaMode\":\"BLEND\"}", writer.getMaterials().get(0));
        assertTrue(writer.getMaterials().get(1).contains("\"alphaMode\":\"BLEND\""));
        assertEquals("{}", writer.getMaterials().get(2));
    }

    /**
     * Checks that the lists of scene and shared materials must have the same size.
     */
    @Test
    void setSceneMaterials_whenSizesDiffer_throwsIllegalArgumentException() {
        final var materials = List.of(new Material());
        final var shared = List.<Material>of();
        final var peaks = Map.<Integer, Float>of();
        final var translucent = Set.<Integer>of();

        assertThrows(IllegalArgumentException.class,
                () -> writer.setSceneMaterials(materials, shared, peaks, translucent));
    }

    /**
     * Checks that scene materials cannot be set after a material has been registered.
     */
    @Test
    void setSceneMaterials_whenMaterialWasRegistered_throwsIllegalStateException() {
        writer.registerDefault();
        final var materials = List.of(new Material());

        assertThrows(IllegalStateException.class, () -> setScene(materials));
    }

    /**
     * Checks that any single Phong property or diffuse map makes a material a Phong one.
     */
    @Test
    void hasPhongProperty_whenOnlyOneIsSet_returnsTrue() {
        final var texture = new Texture(IMAGE_A, ID_A);
        final List<Consumer<Material>> setters = List.of(
                material -> material.setAmbientRedColor((short) 1),
                material -> material.setAmbientGreenColor((short) 1),
                material -> material.setAmbientBlueColor((short) 1),
                material -> material.setDiffuseRedColor((short) 1),
                material -> material.setDiffuseGreenColor((short) 1),
                material -> material.setDiffuseBlueColor((short) 1),
                material -> material.setSpecularRedColor((short) 1),
                material -> material.setSpecularGreenColor((short) 1),
                material -> material.setSpecularBlueColor((short) 1),
                material -> material.setSpecularCoefficient(HALF),
                material -> material.setTransparency(TRANSPARENCY),
                material -> material.setIllumination(Illumination.values()[0]),
                material -> material.setAmbientTextureMap(texture),
                material -> material.setDiffuseTextureMap(texture),
                material -> material.setSpecularTextureMap(texture),
                material -> material.setAlphaTextureMap(texture),
                material -> material.setBumpTextureMap(texture));

        assertFalse(GLTFMaterialWriter.hasPhongProperty(new Material()));
        for (final var setter : setters) {
            final var material = new Material();
            setter.accept(material);

            assertTrue(GLTFMaterialWriter.hasPhongProperty(material));
        }
    }

    /**
     * Checks that materials of formats with names that have none give no name.
     */
    @Test
    void nameOf_whenNamedFormatMaterialHasNoName_returnsNull() {
        assertNull(GLTFMaterialWriter.nameOf(new OBJMaterial((String) null)));
        assertNull(GLTFMaterialWriter.nameOf(new ThreeDSMaterial((String) null)));
    }

    /**
     * Checks that numbers that are not finite are written as zero.
     */
    @Test
    void number_whenValueIsNotFinite_returnsZero() {
        assertEquals("0.0", GLTFMaterialWriter.number(Float.NaN));
    }

    /**
     * Checks that carriage returns and tabs are escaped.
     */
    @Test
    void quote_whenTextHasReturnsAndTabs_escapesThem() {
        assertEquals("\"a\\rb\\tc\"", GLTFMaterialWriter.quote("a\rb\tc"));
    }

    /**
     * Checks that an animated or resting emissive value that is not finite does not raise the strength.
     */
    @Test
    void emissiveStrengthOf_whenValuesAreNotFinite_returnsOne() {
        final var material = new Material();
        material.setEmissiveColor(Float.POSITIVE_INFINITY, Float.NaN, HALF);
        writer.setSceneMaterials(List.of(material), List.of(material), Map.of(0, Float.POSITIVE_INFINITY), Set.of());

        writer.register(material, true, true);

        assertEquals(1.0f, writer.emissiveStrengthOf(0));
        assertTrue(writer.getMaterials().getFirst().contains("\"emissiveFactor\":["));
    }

    /**
     * Checks that any single change of scale or offset writes the texture transform.
     */
    @Test
    void register_whenOnlyOneTextureTransformValueChanges_writesTransform() {
        final List<Consumer<Texture>> setters = List.of(
                texture -> texture.setScaleU(OVER),
                texture -> texture.setScaleV(OVER),
                texture -> texture.setOffsetU(HALF),
                texture -> texture.setOffsetV(HALF));

        for (final var setter : setters) {
            final var texture = new Texture(IMAGE_A, ID_A);
            setter.accept(texture);
            final var material = new Material();
            material.setNormalTextureMap(texture);

            final var result = writer.register(material, true, true);

            assertTrue(writer.getMaterials().get(result.index()).contains(TRANSFORM));
        }
    }

    /**
     * Checks that an alpha map with the image of the base color is lost when that image is not registered.
     */
    @Test
    void register_whenAlphaAndBaseColorImageIsNotRegistered_losesTextures() {
        final var material = new Material();
        material.setBaseColorTextureMap(new Texture("missing.gif", ID_A));
        material.setAlphaTextureMap(new Texture("missing.gif", ID_A));

        assertTrue(writer.register(material, true, true).lostFeatures().contains(GeometryFeature.TEXTURES));
    }

    /**
     * Sets scene materials that chunks share, without animated values.
     *
     * @param materials materials of the scene.
     */
    private void setScene(final List<Material> materials) {
        writer.setSceneMaterials(materials, materials, Map.of(), Set.of());
    }

    /**
     * Creates a rough material.
     *
     * @return new material.
     */
    private static Material rough() {
        final var material = new Material();
        material.setRoughnessFactor(HALF);
        return material;
    }

    /**
     * Creates a metallic material.
     *
     * @return new material.
     */
    private static Material metallic() {
        final var material = new Material();
        material.setMetallicFactor(HALF);
        return material;
    }
}
