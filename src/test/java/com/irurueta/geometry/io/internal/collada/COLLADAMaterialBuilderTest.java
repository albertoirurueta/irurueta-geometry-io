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

import com.irurueta.geometry.io.internal.collada.COLLADAModel.Effect;
import com.irurueta.geometry.io.internal.collada.COLLADAModel.Param;
import com.irurueta.geometry.io.internal.collada.COLLADAModel.Property;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.HashMap;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

/**
 * Tests for {@link COLLADAMaterialBuilder}.
 */
class COLLADAMaterialBuilderTest {

    /**
     * Identifier of the material of the tests.
     */
    private static final String MATERIAL = "mat";

    /**
     * Identifier of the effect of the tests.
     */
    private static final String EFFECT = "fx";

    /**
     * Identifier of the image of the tests.
     */
    private static final String IMAGE = "img";

    /**
     * Tolerance used to compare floats.
     */
    private static final float ABSOLUTE_ERROR = 1e-4f;

    /**
     * Ambient components of the effect.
     */
    private static final float[] AMBIENT = {0.2f, 0.4f, 0.6f, 1.0f};

    /**
     * Ambient components as bytes.
     */
    private static final short[] AMBIENT_BYTES = {51, 102, 153};

    /**
     * Emission of the effect.
     */
    private static final float[] EMISSION = {0.1f, 0.2f, 0.3f};

    /**
     * Shininess of the effect.
     */
    private static final float SHININESS = 64.0f;

    /**
     * Value of the parameter that is an exponent.
     */
    private static final float EXPONENT = 8.0f;

    /**
     * Value of a full color component.
     */
    private static final int FULL_BYTE = 255;

    /**
     * Value of half of a color component.
     */
    private static final int HALF_BYTE = 128;

    /**
     * A quarter.
     */
    private static final float QUARTER = 0.25f;

    /**
     * Half.
     */
    private static final float HALF = 0.5f;

    /**
     * A value of transparency above 1.
     */
    private static final float ABOVE_ONE = 3.0f;

    /**
     * Percentage of transparency of an opacity of a quarter.
     */
    private static final int OPACITY_QUARTER = 75;

    /**
     * Percentage of transparency of an opacity of 0.125.
     */
    private static final int OPACITY_EIGHTH = 88;

    /**
     * Percentage of transparency of an opacity of a half.
     */
    private static final int OPACITY_HALF = 50;

    /**
     * Percentage of a whole.
     */
    private static final int FULL_PERCENT = 100;

    /**
     * Document whose materials are built.
     */
    private COLLADAModel model;

    /**
     * Builder under test.
     */
    private COLLADAMaterialBuilder builder;

    /**
     * Creates a model whose material {@code mat} uses the effect {@code fx}, and a builder.
     */
    @BeforeEach
    void setUp() {
        model = new COLLADAModel();
        model.getMaterialEffects().put(MATERIAL, EFFECT);
        builder = new COLLADAMaterialBuilder(model);
    }

    /**
     * Verifies that a material that does not exist has no result.
     */
    @Test
    void build_whenMaterialDoesNotExist_returnsNull() {
        assertNull(builder.build("unknown"));
    }

    /**
     * Verifies that a material whose effect does not exist has no result.
     */
    @Test
    void build_whenEffectDoesNotExist_returnsNull() {
        assertNull(builder.build(MATERIAL));
    }

    /**
     * Verifies that a material is built once, and that identifiers are sequential.
     */
    @Test
    void build_whenCalledAgain_returnsSameMaterialAndNumbersMaterialsInOrder() {
        putEffect(Map.of(), Map.of(), null);
        model.getMaterialEffects().put("other", EFFECT);

        final var first = builder.build(MATERIAL);
        final var second = builder.build("other");

        assertNotNull(first);
        assertSame(first, builder.build(MATERIAL));
        assertEquals(0, first.getId());
        assertEquals(1, second.getId());
        assertNotEquals(first, second);
        assertFalse(first.isDiffuseColorAvailable());
        assertFalse(first.isTransparencyAvailable());
    }

    /**
     * Verifies that colors are converted to bytes, with rounding and clamping, and that emission is kept as it is.
     */
    @Test
    void build_whenEffectHasColors_convertsThem() {
        putEffect(Map.of(
                COLLADAModel.AMBIENT, color(AMBIENT),
                COLLADAModel.DIFFUSE, color(new float[]{2.0f, -1.0f, 0.5f}),
                COLLADAModel.SPECULAR, color(new float[]{1.0f, 1.0f, 1.0f, 0.5f}),
                COLLADAModel.EMISSION, color(EMISSION),
                COLLADAModel.SHININESS, number(SHININESS)), Map.of(), null);

        final var material = builder.build(MATERIAL);

        assertEquals(AMBIENT_BYTES[0], material.getAmbientRedColor());
        assertEquals(AMBIENT_BYTES[1], material.getAmbientGreenColor());
        assertEquals(AMBIENT_BYTES[2], material.getAmbientBlueColor());
        assertEquals(FULL_BYTE, material.getDiffuseRedColor());
        assertEquals(0, material.getDiffuseGreenColor());
        assertEquals(HALF_BYTE, material.getDiffuseBlueColor());
        assertEquals(FULL_BYTE, material.getSpecularBlueColor());
        assertEquals(EMISSION[1], material.getEmissiveColorGreen(), ABSOLUTE_ERROR);
        assertEquals(SHININESS, material.getSpecularCoefficient(), ABSOLUTE_ERROR);
    }

    /**
     * Verifies that properties can refer to parameters of the effect, and that wrong ones are ignored.
     */
    @Test
    void build_whenPropertiesReferToParameters_usesTheirValues() {
        final var params = Map.of(
                "diffuseColor", new Param(new float[]{1, 0, 0, 1}, null, null, null),
                "exponent", new Param(new float[]{EXPONENT}, null, null, null));
        putEffect(Map.of(
                COLLADAModel.DIFFUSE, new Property(null, null, "diffuseColor"),
                COLLADAModel.SHININESS, new Property(null, null, "exponent"),
                COLLADAModel.AMBIENT, new Property(null, null, "missing"),
                COLLADAModel.SPECULAR, new Property(null, null, null),
                COLLADAModel.EMISSION, color(new float[]{0.0f, 0.0f})), params, null);

        final var material = builder.build(MATERIAL);

        assertEquals(FULL_BYTE, material.getDiffuseRedColor());
        assertEquals(EXPONENT, material.getSpecularCoefficient(), ABSOLUTE_ERROR);
        assertFalse(material.isAmbientColorAvailable());
        assertFalse(material.isSpecularColorAvailable());
        assertFalse(material.isEmissiveColorAvailable());
    }

    /**
     * Verifies that a property with a number is not a color and that a color is not a number.
     */
    @Test
    void build_whenPropertyHasWrongKind_ignoresIt() {
        putEffect(Map.of(
                COLLADAModel.DIFFUSE, number(1.0f),
                COLLADAModel.SHININESS, color(new float[]{1.0f, 1.0f, 1.0f})), Map.of(), null);

        final var material = builder.build(MATERIAL);

        assertFalse(material.isDiffuseColorAvailable());
        assertFalse(material.isSpecularCoefficientAvailable());
    }

    /**
     * Verifies the percentage of transparency.
     *
     * @param properties properties of the effect.
     * @param opaque     value of {@code opaque}.
     * @param expected   expected percentage of transparency, or -1 if there is none.
     */
    @ParameterizedTest
    @MethodSource("transparencies")
    void build_whenEffectHasTransparency_computesPercentage(final Map<String, Property> properties,
                                                            final String opaque, final int expected) {
        putEffect(properties, Map.of(), opaque);

        final var material = builder.build(MATERIAL);

        assertEquals(expected >= 0, material.isTransparencyAvailable());
        if (expected >= 0) {
            assertEquals(expected, material.getTransparency());
        }
    }

    /**
     * Verifies the chains of references that lead from a texture to its image.
     *
     * @param texture value of {@code texture}.
     * @param params  parameters of the effect.
     * @param name    expected file name, or null if there is no texture.
     */
    @ParameterizedTest
    @MethodSource("textures")
    void build_whenDiffuseHasTexture_findsImage(final String texture, final Map<String, Param> params,
                                                final String name) {
        model.getImages().put(IMAGE, "textures/a%20b.png");
        putEffect(Map.of(COLLADAModel.DIFFUSE, new Property(null, texture, null)), params, null);

        final var material = builder.build(MATERIAL);

        if (name == null) {
            assertFalse(material.isDiffuseTextureMapAvailable());
        } else {
            assertEquals(name, material.getDiffuseTextureMap().getFileName());
            assertEquals(material.getId(), material.getDiffuseTextureMap().getId());
        }
    }

    /**
     * Verifies that a diffuse color and a texture can be together, and that a texture of another property is
     * ignored.
     */
    @Test
    void build_whenOnlyOtherPropertiesHaveTextures_hasNoTexture() {
        model.getImages().put(IMAGE, "a.png");
        putEffect(Map.of(COLLADAModel.AMBIENT, new Property(null, IMAGE, null)), Map.of(), null);

        assertFalse(builder.build(MATERIAL).isDiffuseTextureMapAvailable());
    }

    /**
     * Verifies how references to files become file names.
     *
     * @param reference text of {@code init_from}.
     * @param expected  expected file name.
     */
    @ParameterizedTest
    @MethodSource("references")
    void fileNameOf_whenReference_returnsFileName(final String reference, final String expected) {
        assertEquals(expected, COLLADAMaterialBuilder.fileNameOf(reference));
    }

    /**
     * Verifies that the color of a transparent property that is a texture is ignored.
     */
    @Test
    void build_whenTransparentIsTexture_ignoresIt() {
        putEffect(Map.of(COLLADAModel.TRANSPARENT, new Property(null, "t", null)), Map.of(), null);

        final var material = builder.build(MATERIAL);

        assertNotNull(material);
        assertFalse(material.isTransparencyAvailable());
    }

    /**
     * Gets properties of effects with transparency.
     *
     * @return properties, {@code opaque} and the expected percentage.
     */
    private static Stream<Arguments> transparencies() {
        final var rgb = color(new float[]{HALF, HALF, HALF, QUARTER});
        return Stream.of(
                Arguments.of(Map.of(), null, -1),
                Arguments.of(Map.of(COLLADAModel.TRANSPARENCY, number(QUARTER)), null, OPACITY_QUARTER),
                Arguments.of(Map.of(COLLADAModel.TRANSPARENT, rgb), null, OPACITY_QUARTER),
                Arguments.of(Map.of(COLLADAModel.TRANSPARENT, rgb, COLLADAModel.TRANSPARENCY, number(HALF)),
                        "A_ONE", OPACITY_EIGHTH),
                Arguments.of(Map.of(COLLADAModel.TRANSPARENT, rgb), COLLADAMaterialBuilder.RGB_ZERO, OPACITY_HALF),
                Arguments.of(Map.of(COLLADAModel.TRANSPARENT, rgb, COLLADAModel.TRANSPARENCY, number(0.0f)),
                        COLLADAMaterialBuilder.RGB_ZERO, 0),
                Arguments.of(Map.of(COLLADAModel.TRANSPARENCY, number(HALF)), COLLADAMaterialBuilder.RGB_ZERO, 0),
                Arguments.of(Map.of(COLLADAModel.TRANSPARENCY, number(ABOVE_ONE)), null, 0),
                Arguments.of(Map.of(COLLADAModel.TRANSPARENCY, number(-1.0f)), null, FULL_PERCENT));
    }

    /**
     * Gets textures and the parameters that lead to their images.
     *
     * @return {@code texture}, parameters and expected file name.
     */
    private static Stream<Arguments> textures() {
        final var sampler = new Param(null, null, "surface", null);
        final var surface = new Param(null, IMAGE, null, null);
        return Stream.of(
                Arguments.of("sampler", Map.of("sampler", sampler, "surface", surface), "textures/a b.png"),
                Arguments.of("surface", Map.of("surface", surface), "textures/a b.png"),
                Arguments.of("sampler", Map.of("sampler", new Param(null, null, null, IMAGE)), "textures/a b.png"),
                Arguments.of(IMAGE, Map.of(), "textures/a b.png"),
                Arguments.of("sampler", Map.of("sampler", sampler), null),
                Arguments.of("sampler", Map.of("sampler", new Param(null, null, null, null)), null),
                Arguments.of("unknown-image", Map.of(), null));
    }

    /**
     * Gets references to files.
     *
     * @return reference and expected file name.
     */
    private static Stream<Arguments> references() {
        return Stream.of(
                Arguments.of(null, null),
                Arguments.of("", null),
                Arguments.of("   ", null),
                Arguments.of("a.png", "a.png"),
                Arguments.of("  a.png\n", "a.png"),
                Arguments.of("./a.png", "a.png"),
                Arguments.of("textures/a.png", "textures/a.png"),
                Arguments.of("../x/a.png", "../x/a.png"),
                Arguments.of("textures%2Fa%20b.png", "textures/a b.png"),
                Arguments.of("tex%C3%A9.png", "tex\u00e9.png"),
                Arguments.of("%F0%9F%98%80.png", "\ud83d\ude00.png"),
                Arguments.of("\ud83d\ude00%41.png", "\ud83d\ude00A.png"),
                Arguments.of("bad%zz%4", "bad%zz%4"),
                Arguments.of("100%", "100%"),
                Arguments.of("%\u00e9a", "%\u00e9a"),
                Arguments.of("file:///C:/dir/a%20b.png", "a b.png"),
                Arguments.of("FILE:a.png", "a.png"),
                Arguments.of("C:\\dir\\a.png", "a.png"),
                Arguments.of("\\\\server\\share\\a.png", "a.png"),
                Arguments.of("/abs/dir/a.png", "a.png"),
                Arguments.of("http://host/dir/a.png", "a.png"),
                Arguments.of("/abs/dir/", null));
    }

    /**
     * Creates a color property.
     *
     * @param values values.
     * @return property.
     */
    private static Property color(final float[] values) {
        return new Property(values, null, null);
    }

    /**
     * Creates a property with one number.
     *
     * @param value value.
     * @return property.
     */
    private static Property number(final float value) {
        return new Property(new float[]{value}, null, null);
    }

    /**
     * Puts the effect {@code fx} in the model.
     *
     * @param properties properties.
     * @param params     parameters.
     * @param opaque     value of {@code opaque}.
     */
    private void putEffect(final Map<String, Property> properties, final Map<String, Param> params,
                           final String opaque) {
        model.getEffects().put(EFFECT, new Effect(new HashMap<>(properties), new HashMap<>(params), opaque));
    }
}
