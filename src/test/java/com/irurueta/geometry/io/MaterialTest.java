/*
 * Copyright (C) 2012 Alberto Irurueta Carro (alberto@irurueta.com)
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

import com.irurueta.statistics.UniformRandomizer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.Random;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for {@link Material}.
 */
class MaterialTest {

    /**
     * Minimum random color value.
     */
    private static final int MIN_COLOR_VALUE = 0;

    /**
     * Maximum random color value.
     */
    private static final int MAX_COLOR_VALUE = 255;

    /**
     * Minimum random specular coefficient.
     */
    private static final float MIN_SPECULAR_COEFFICIENT = 0.0f;

    /**
     * Maximum random specular coefficient.
     */
    private static final float MAX_SPECULAR_COEFFICIENT = 1000.0f;

    /**
     * Minimum random illumination value.
     */
    private static final int MIN_ILLUMINATION_VALUE = 0;

    /**
     * Maximum random illumination value.
     */
    private static final int MAX_ILLUMINATION_VALUE = 10;

    /**
     * Seed for random generators, so that tests are reproducible.
     */
    private static final long SEED = 123456L;

    /**
     * Value of colors and transparency when they are not available.
     */
    private static final short UNAVAILABLE = -1;

    /**
     * Default material identifier.
     */
    private static final int DEFAULT_ID = 0;

    /**
     * Identifier of textures used in tests.
     */
    private static final int TEXTURE_ID = 0;

    /**
     * Value of PBR factors when they are not available.
     */
    private static final float PBR_UNAVAILABLE = -1.0f;

    /**
     * Delta used to compare float values.
     */
    private static final float DELTA = 1e-6f;

    /**
     * Red value used in PBR tests.
     */
    private static final float RED = 0.1f;

    /**
     * Green value used in PBR tests.
     */
    private static final float GREEN = 0.2f;

    /**
     * Blue value used in PBR tests.
     */
    private static final float BLUE = 0.3f;

    /**
     * Alpha value used in PBR tests.
     */
    private static final float ALPHA = 0.4f;

    /**
     * Emissive component over 1 used in PBR tests.
     */
    private static final float EMISSIVE_OVER_ONE = 4.5f;

    /**
     * Metallic, roughness and alpha cutoff value used in PBR tests.
     */
    private static final float FACTOR = 0.75f;

    /**
     * Verifies that a new material is created.
     */
    @Test
    void constructor_whenCreated_createsMaterial() {
        final var material = new Material();

        assertNotNull(material);
    }

    /**
     * Verifies that a new material has identifier zero.
     */
    @Test
    void getId_whenNew_returnsZero() {
        final var material = new Material();

        assertEquals(DEFAULT_ID, material.getId());
    }

    /**
     * Verifies that an identifier is stored.
     */
    @Test
    void setId_whenValue_storesId() {
        final var material = new Material();
        final var randomizer = new UniformRandomizer(new Random(SEED));
        final var id = randomizer.nextInt();

        material.setId(id);

        assertEquals(id, material.getId());
    }

    /**
     * Verifies that every property of a new material has its default value and is not available.
     *
     * @param property property under test.
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("properties")
    void getter_whenNotSet_returnsDefaultValueAndIsNotAvailable(final Property property) {
        final var material = new Material();

        assertEquals(property.defaultValue(), property.getter().apply(material));
        assertFalse(property.available().test(material));
    }

    /**
     * Verifies that every property stores its value and becomes available.
     *
     * @param property property under test.
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("properties")
    void setter_whenValue_storesValueAndMakesItAvailable(final Property property) {
        final var material = new Material();

        property.setter().accept(material, property.newValue());

        assertEquals(property.newValue(), property.getter().apply(material));
        assertTrue(property.available().test(material));
    }

    /**
     * Verifies that a new material has no color of any group available.
     *
     * @param group color group under test.
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("colorGroups")
    void colorGetters_whenNotSet_returnDefaultAndAreNotAvailable(final ColorGroup group) {
        final var material = new Material();

        assertEquals(UNAVAILABLE, group.red().apply(material));
        assertFalse(group.redAvailable().test(material));
        assertEquals(UNAVAILABLE, group.green().apply(material));
        assertFalse(group.greenAvailable().test(material));
        assertEquals(UNAVAILABLE, group.blue().apply(material));
        assertFalse(group.blueAvailable().test(material));
        assertFalse(group.available().test(material));
    }

    /**
     * Verifies that setting a whole color stores the three components and makes the color available.
     *
     * @param group color group under test.
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("colorGroups")
    void setColor_whenComponents_storesComponentsAndMakesColorAvailable(final ColorGroup group) {
        final var material = new Material();
        final var randomizer = new UniformRandomizer(new Random(SEED));
        final var red = (short) randomizer.nextInt(MIN_COLOR_VALUE, MAX_COLOR_VALUE);
        final var green = (short) randomizer.nextInt(MIN_COLOR_VALUE, MAX_COLOR_VALUE);
        final var blue = (short) randomizer.nextInt(MIN_COLOR_VALUE, MAX_COLOR_VALUE);

        group.setter().set(material, red, green, blue);

        assertEquals(red, group.red().apply(material));
        assertTrue(group.redAvailable().test(material));
        assertEquals(green, group.green().apply(material));
        assertTrue(group.greenAvailable().test(material));
        assertEquals(blue, group.blue().apply(material));
        assertTrue(group.blueAvailable().test(material));
        assertTrue(group.available().test(material));
    }

    /**
     * Verifies that a new material has no PBR property available.
     */
    @Test
    void isPbrAvailable_whenNew_returnsFalse() {
        final var material = new Material();

        assertFalse(material.isPbrAvailable());
        assertFalse(material.isBaseColorAvailable());
        assertFalse(material.isEmissiveColorAvailable());
        assertFalse(material.isAlphaModeAvailable());
        assertFalse(material.isDoubleSided());
        assertNull(material.getAlphaMode());
        assertEquals(PBR_UNAVAILABLE, material.getBaseColorRed());
        assertEquals(PBR_UNAVAILABLE, material.getMetallicFactor());
        assertEquals(PBR_UNAVAILABLE, material.getRoughnessFactor());
        assertEquals(PBR_UNAVAILABLE, material.getAlphaCutoff());
        assertEquals(PBR_UNAVAILABLE, material.getEmissiveColorRed());
        assertFalse(material.isMetallicFactorAvailable());
        assertFalse(material.isRoughnessFactorAvailable());
        assertFalse(material.isAlphaCutoffAvailable());
    }

    /**
     * Verifies that base color components are stored and made available.
     */
    @Test
    void setBaseColor_whenComponents_storesComponentsAndMakesColorAvailable() {
        final var material = new Material();

        material.setBaseColor(RED, GREEN, BLUE, ALPHA);

        assertEquals(RED, material.getBaseColorRed(), DELTA);
        assertEquals(GREEN, material.getBaseColorGreen(), DELTA);
        assertEquals(BLUE, material.getBaseColorBlue(), DELTA);
        assertEquals(ALPHA, material.getBaseColorAlpha(), DELTA);
        assertTrue(material.isBaseColorRedAvailable());
        assertTrue(material.isBaseColorGreenAvailable());
        assertTrue(material.isBaseColorBlueAvailable());
        assertTrue(material.isBaseColorAlphaAvailable());
        assertTrue(material.isBaseColorAvailable());
        assertTrue(material.isPbrAvailable());
    }

    /**
     * Verifies that base color is not available when one component is not.
     */
    @Test
    void isBaseColorAvailable_whenAlphaNotAvailable_returnsFalse() {
        final var material = new Material();
        material.setBaseColor(RED, GREEN, BLUE, PBR_UNAVAILABLE);

        assertFalse(material.isBaseColorAlphaAvailable());
        assertFalse(material.isBaseColorAvailable());
        assertTrue(material.isPbrAvailable());
    }

    /**
     * Verifies that single base color components can be set.
     */
    @Test
    void setBaseColorComponents_whenValues_storesValues() {
        final var material = new Material();

        material.setBaseColorRed(RED);
        material.setBaseColorGreen(GREEN);
        material.setBaseColorBlue(BLUE);
        material.setBaseColorAlpha(ALPHA);

        assertEquals(RED, material.getBaseColorRed(), DELTA);
        assertEquals(GREEN, material.getBaseColorGreen(), DELTA);
        assertEquals(BLUE, material.getBaseColorBlue(), DELTA);
        assertEquals(ALPHA, material.getBaseColorAlpha(), DELTA);
        assertTrue(material.isBaseColorAvailable());
    }

    /**
     * Verifies that metallic factor is stored and makes PBR available.
     */
    @Test
    void setMetallicFactor_whenValue_storesValueAndMakesPbrAvailable() {
        final var material = new Material();

        material.setMetallicFactor(FACTOR);

        assertEquals(FACTOR, material.getMetallicFactor(), DELTA);
        assertTrue(material.isMetallicFactorAvailable());
        assertTrue(material.isPbrAvailable());
    }

    /**
     * Verifies that roughness factor is stored and makes PBR available.
     */
    @Test
    void setRoughnessFactor_whenValue_storesValueAndMakesPbrAvailable() {
        final var material = new Material();

        material.setRoughnessFactor(FACTOR);

        assertEquals(FACTOR, material.getRoughnessFactor(), DELTA);
        assertTrue(material.isRoughnessFactorAvailable());
        assertTrue(material.isPbrAvailable());
    }

    /**
     * Verifies that alpha cutoff is stored and makes PBR available.
     */
    @Test
    void setAlphaCutoff_whenValue_storesValueAndMakesPbrAvailable() {
        final var material = new Material();

        material.setAlphaCutoff(FACTOR);

        assertEquals(FACTOR, material.getAlphaCutoff(), DELTA);
        assertTrue(material.isAlphaCutoffAvailable());
        assertTrue(material.isPbrAvailable());
    }

    /**
     * Verifies that emissive color accepts components over 1.
     */
    @Test
    void setEmissiveColor_whenComponentsOverOne_storesComponentsAndMakesColorAvailable() {
        final var material = new Material();

        material.setEmissiveColor(EMISSIVE_OVER_ONE, GREEN, BLUE);

        assertEquals(EMISSIVE_OVER_ONE, material.getEmissiveColorRed(), DELTA);
        assertEquals(GREEN, material.getEmissiveColorGreen(), DELTA);
        assertEquals(BLUE, material.getEmissiveColorBlue(), DELTA);
        assertTrue(material.isEmissiveColorRedAvailable());
        assertTrue(material.isEmissiveColorGreenAvailable());
        assertTrue(material.isEmissiveColorBlueAvailable());
        assertTrue(material.isEmissiveColorAvailable());
        assertTrue(material.isPbrAvailable());
    }

    /**
     * Verifies that single emissive color components can be set.
     */
    @Test
    void setEmissiveColorComponents_whenValues_storesValues() {
        final var material = new Material();

        material.setEmissiveColorRed(RED);
        assertFalse(material.isEmissiveColorAvailable());
        material.setEmissiveColorGreen(GREEN);
        material.setEmissiveColorBlue(BLUE);

        assertEquals(RED, material.getEmissiveColorRed(), DELTA);
        assertEquals(GREEN, material.getEmissiveColorGreen(), DELTA);
        assertEquals(BLUE, material.getEmissiveColorBlue(), DELTA);
        assertTrue(material.isEmissiveColorAvailable());
    }

    /**
     * Verifies that alpha mode is stored and makes PBR available.
     */
    @Test
    void setAlphaMode_whenValue_storesValueAndMakesPbrAvailable() {
        final var material = new Material();

        material.setAlphaMode(AlphaMode.BLEND);

        assertEquals(AlphaMode.BLEND, material.getAlphaMode());
        assertTrue(material.isAlphaModeAvailable());
        assertTrue(material.isPbrAvailable());
    }

    /**
     * Verifies that the double sided flag does not make PBR available.
     */
    @Test
    void setDoubleSided_whenTrue_storesValueButPbrIsNotAvailable() {
        final var material = new Material();

        material.setDoubleSided(true);

        assertTrue(material.isDoubleSided());
        assertFalse(material.isPbrAvailable());
    }

    /**
     * Verifies that each PBR texture map is stored and makes PBR available.
     *
     * @param map texture map accessors under test.
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("pbrTextureMaps")
    void pbrTextureMap_whenSet_storesTextureAndMakesPbrAvailable(final PbrTextureMap map) {
        final var material = new Material();
        final var texture = new Texture(TEXTURE_ID);
        assertNull(map.getter().apply(material));
        assertFalse(map.available().test(material));

        map.setter().accept(material, texture);

        assertSame(texture, map.getter().apply(material));
        assertTrue(map.available().test(material));
        assertTrue(material.isPbrAvailable());
    }

    /**
     * Verifies that no base color is written when none of its components is available.
     */
    @Test
    void getBaseColorToWrite_whenNoComponent_returnsNull() {
        assertNull(new Material().getBaseColorToWrite());
    }

    /**
     * Verifies that the available components of the base color are written and the missing ones are 1.
     */
    @Test
    void getBaseColorToWrite_whenSomeComponents_fillsMissingWithOne() {
        final var redAndAlpha = new Material();
        redAndAlpha.setBaseColorRed(RED);
        redAndAlpha.setBaseColorAlpha(ALPHA);
        final var greenAndBlue = new Material();
        greenAndBlue.setBaseColorGreen(GREEN);
        greenAndBlue.setBaseColorBlue(BLUE);

        assertArrayEquals(new float[]{RED, 1.0f, 1.0f, ALPHA}, redAndAlpha.getBaseColorToWrite(), 0.0f);
        assertArrayEquals(new float[]{1.0f, GREEN, BLUE, 1.0f}, greenAndBlue.getBaseColorToWrite(), 0.0f);
    }

    /**
     * Verifies that no emissive color is written when none of its components is available.
     */
    @Test
    void getEmissiveColorToWrite_whenNoComponent_returnsNull() {
        assertNull(new Material().getEmissiveColorToWrite());
    }

    /**
     * Verifies that the available components of the emissive color are written and the missing ones are 0.
     */
    @Test
    void getEmissiveColorToWrite_whenSomeComponents_fillsMissingWithZero() {
        final var red = new Material();
        red.setEmissiveColorRed(RED);
        final var greenAndBlue = new Material();
        greenAndBlue.setEmissiveColorGreen(GREEN);
        greenAndBlue.setEmissiveColorBlue(BLUE);

        assertArrayEquals(new float[]{RED, 0.0f, 0.0f}, red.getEmissiveColorToWrite(), 0.0f);
        assertArrayEquals(new float[]{0.0f, GREEN, BLUE}, greenAndBlue.getEmissiveColorToWrite(), 0.0f);
    }

    /**
     * Provides the PBR texture maps.
     *
     * @return accessors of each PBR texture map.
     */
    private static Stream<Arguments> pbrTextureMaps() {
        return Stream.of(
                new PbrTextureMap("baseColor", Material::getBaseColorTextureMap, Material::setBaseColorTextureMap,
                        Material::isBaseColorTextureMapAvailable),
                new PbrTextureMap("metallic", Material::getMetallicTextureMap, Material::setMetallicTextureMap,
                        Material::isMetallicTextureMapAvailable),
                new PbrTextureMap("roughness", Material::getRoughnessTextureMap, Material::setRoughnessTextureMap,
                        Material::isRoughnessTextureMapAvailable),
                new PbrTextureMap("emissive", Material::getEmissiveTextureMap, Material::setEmissiveTextureMap,
                        Material::isEmissiveTextureMapAvailable),
                new PbrTextureMap("normal", Material::getNormalTextureMap, Material::setNormalTextureMap,
                        Material::isNormalTextureMapAvailable),
                new PbrTextureMap("occlusion", Material::getOcclusionTextureMap, Material::setOcclusionTextureMap,
                        Material::isOcclusionTextureMapAvailable)).map(Arguments::of);
    }

    /**
     * Provides the properties having an availability flag.
     *
     * @return stream of properties.
     */
    private static Stream<Arguments> properties() {
        final var randomizer = new UniformRandomizer(new Random(SEED));
        final var color = (short) randomizer.nextInt(MIN_COLOR_VALUE, MAX_COLOR_VALUE);
        final var coef = randomizer.nextFloat(MIN_SPECULAR_COEFFICIENT, MAX_SPECULAR_COEFFICIENT);
        final var illumination = Illumination.forValue(
                randomizer.nextInt(MIN_ILLUMINATION_VALUE, MAX_ILLUMINATION_VALUE));

        return Stream.of(
                new Property("AmbientRedColor", Material::getAmbientRedColor, (m, v) -> m.setAmbientRedColor((Short) v),
                        Material::isAmbientRedColorAvailable, Short.valueOf((short) -1), color),
                new Property("AmbientGreenColor", Material::getAmbientGreenColor,
                        (m, v) -> m.setAmbientGreenColor((Short) v),
                        Material::isAmbientGreenColorAvailable, Short.valueOf((short) -1), color),
                new Property("AmbientBlueColor", Material::getAmbientBlueColor,
                        (m, v) -> m.setAmbientBlueColor((Short) v),
                        Material::isAmbientBlueColorAvailable, Short.valueOf((short) -1), color),
                new Property("DiffuseRedColor", Material::getDiffuseRedColor, (m, v) -> m.setDiffuseRedColor((Short) v),
                        Material::isDiffuseRedColorAvailable, Short.valueOf((short) -1), color),
                new Property("DiffuseGreenColor", Material::getDiffuseGreenColor,
                        (m, v) -> m.setDiffuseGreenColor((Short) v),
                        Material::isDiffuseGreenColorAvailable, Short.valueOf((short) -1), color),
                new Property("DiffuseBlueColor", Material::getDiffuseBlueColor,
                        (m, v) -> m.setDiffuseBlueColor((Short) v),
                        Material::isDiffuseBlueColorAvailable, Short.valueOf((short) -1), color),
                new Property("SpecularRedColor", Material::getSpecularRedColor,
                        (m, v) -> m.setSpecularRedColor((Short) v),
                        Material::isSpecularRedColorAvailable, Short.valueOf((short) -1), color),
                new Property("SpecularGreenColor", Material::getSpecularGreenColor,
                        (m, v) -> m.setSpecularGreenColor((Short) v),
                        Material::isSpecularGreenColorAvailable, Short.valueOf((short) -1), color),
                new Property("SpecularBlueColor", Material::getSpecularBlueColor,
                        (m, v) -> m.setSpecularBlueColor((Short) v),
                        Material::isSpecularBlueColorAvailable, Short.valueOf((short) -1), color),
                new Property("SpecularCoefficient", Material::getSpecularCoefficient,
                        (m, v) -> m.setSpecularCoefficient((Float) v),
                        Material::isSpecularCoefficientAvailable, 0.0f, coef),
                new Property("AmbientTextureMap", Material::getAmbientTextureMap,
                        (m, v) -> m.setAmbientTextureMap((Texture) v),
                        Material::isAmbientTextureMapAvailable, null, new Texture("ambient.png", TEXTURE_ID)),
                new Property("DiffuseTextureMap", Material::getDiffuseTextureMap,
                        (m, v) -> m.setDiffuseTextureMap((Texture) v),
                        Material::isDiffuseTextureMapAvailable, null, new Texture("diffuse.png", TEXTURE_ID)),
                new Property("SpecularTextureMap", Material::getSpecularTextureMap,
                        (m, v) -> m.setSpecularTextureMap((Texture) v),
                        Material::isSpecularTextureMapAvailable, null, new Texture("specular.png", TEXTURE_ID)),
                new Property("AlphaTextureMap", Material::getAlphaTextureMap,
                        (m, v) -> m.setAlphaTextureMap((Texture) v),
                        Material::isAlphaTextureMapAvailable, null, new Texture("alpha.png", TEXTURE_ID)),
                new Property("BumpTextureMap", Material::getBumpTextureMap, (m, v) -> m.setBumpTextureMap((Texture) v),
                        Material::isBumpTextureMapAvailable, null, new Texture("bump.png", TEXTURE_ID)),
                new Property("Transparency", Material::getTransparency, (m, v) -> m.setTransparency((Short) v),
                        Material::isTransparencyAvailable, Short.valueOf((short) -1), color),
                new Property("Illumination", Material::getIllumination, (m, v) -> m.setIllumination((Illumination) v),
                        Material::isIlluminationAvailable, null, illumination)
        ).map(Arguments::of);
    }

    /**
     * Provides the groups of colors (ambient, diffuse and specular).
     *
     * @return stream of color groups.
     */
    private static Stream<Arguments> colorGroups() {
        return Stream.of(
                new ColorGroup("Ambient", Material::getAmbientRedColor, Material::getAmbientGreenColor,
                        Material::getAmbientBlueColor, Material::isAmbientRedColorAvailable,
                        Material::isAmbientGreenColorAvailable, Material::isAmbientBlueColorAvailable,
                        Material::isAmbientColorAvailable, Material::setAmbientColor),
                new ColorGroup("Diffuse", Material::getDiffuseRedColor, Material::getDiffuseGreenColor,
                        Material::getDiffuseBlueColor, Material::isDiffuseRedColorAvailable,
                        Material::isDiffuseGreenColorAvailable, Material::isDiffuseBlueColorAvailable,
                        Material::isDiffuseColorAvailable, Material::setDiffuseColor),
                new ColorGroup("Specular", Material::getSpecularRedColor, Material::getSpecularGreenColor,
                        Material::getSpecularBlueColor, Material::isSpecularRedColorAvailable,
                        Material::isSpecularGreenColorAvailable, Material::isSpecularBlueColorAvailable,
                        Material::isSpecularColorAvailable, Material::setSpecularColor)
        ).map(Arguments::of);
    }

    /**
     * Setter of the three components of a color.
     */
    @FunctionalInterface
    private interface ColorSetter {

        /**
         * Sets the color.
         *
         * @param material material to be modified.
         * @param red      red component.
         * @param green    green component.
         * @param blue     blue component.
         */
        void set(Material material, short red, short green, short blue);
    }

    /**
     * Property of a material having a getter, a setter and an availability flag.
     *
     * @param name         name of the property.
     * @param getter       getter of the property.
     * @param setter       setter of the property.
     * @param available    availability predicate.
     * @param defaultValue value of a new material.
     * @param newValue     value to be set.
     */
    private record Property(String name, Function<Material, Object> getter,
                            BiConsumer<Material, Object> setter, Predicate<Material> available,
                            Object defaultValue, Object newValue) {

        /**
         * {@inheritDoc}
         */
        @Override
        public String toString() {
            return name;
        }
    }

    /**
     * Group of red, green and blue colors.
     *
     * @param name           name of the group.
     * @param red            getter of red component.
     * @param green          getter of green component.
     * @param blue           getter of blue component.
     * @param redAvailable   availability of red component.
     * @param greenAvailable availability of green component.
     * @param blueAvailable  availability of blue component.
     * @param available      availability of the whole color.
     * @param setter         setter of the whole color.
     */
    private record ColorGroup(String name, Function<Material, Short> red, Function<Material, Short> green,
                              Function<Material, Short> blue, Predicate<Material> redAvailable,
                              Predicate<Material> greenAvailable, Predicate<Material> blueAvailable,
                              Predicate<Material> available, ColorSetter setter) {

        /**
         * {@inheritDoc}
         */
        @Override
        public String toString() {
            return name;
        }
    }

    /**
     * Accessors of a PBR texture map.
     *
     * @param name      name of the map.
     * @param getter    getter of the map.
     * @param setter    setter of the map.
     * @param available availability of the map.
     */
    private record PbrTextureMap(String name, Function<Material, Texture> getter,
                                 BiConsumer<Material, Texture> setter, Predicate<Material> available) {

        /**
         * {@inheritDoc}
         */
        @Override
        public String toString() {
            return name;
        }
    }
}
