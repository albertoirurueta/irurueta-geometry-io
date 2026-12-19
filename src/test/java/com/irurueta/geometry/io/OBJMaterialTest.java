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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for {@link OBJMaterial}.
 */
class OBJMaterialTest {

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
     * Name of materials used in tests.
     */
    private static final String MATERIAL_NAME = "materialName";

    /**
     * Verifies that a new material is created.
     */
    @Test
    void constructor_whenCreated_createsMaterial() {
        final var material = new OBJMaterial(MATERIAL_NAME);

        assertNotNull(material);
        assertEquals(MATERIAL_NAME, material.getMaterialName());
    }

    /**
     * Verifies that a new material has identifier zero.
     */
    @Test
    void getId_whenNew_returnsZero() {
        final var material = new OBJMaterial(MATERIAL_NAME);

        assertEquals(DEFAULT_ID, material.getId());
    }

    /**
     * Verifies that an identifier is stored.
     */
    @Test
    void setId_whenValue_storesId() {
        final var material = new OBJMaterial(MATERIAL_NAME);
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
        final var material = new OBJMaterial(MATERIAL_NAME);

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
        final var material = new OBJMaterial(MATERIAL_NAME);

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
        final var material = new OBJMaterial(MATERIAL_NAME);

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
        final var material = new OBJMaterial(MATERIAL_NAME);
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
     * Verifies that the material name is available after construction.
     */
    @Test
    void getMaterialName_whenConstructedWithName_returnsNameAndIsAvailable() {
        final var material = new OBJMaterial(MATERIAL_NAME);

        assertEquals(MATERIAL_NAME, material.getMaterialName());
        assertTrue(material.isMaterialNameAvailable());
    }

    /**
     * Verifies that setting a null name makes the name unavailable.
     */
    @Test
    void setMaterialName_whenNull_makesNameUnavailable() {
        final var material = new OBJMaterial(MATERIAL_NAME);

        material.setMaterialName(null);

        assertNull(material.getMaterialName());
        assertFalse(material.isMaterialNameAvailable());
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
                new Property("AmbientRedColor", OBJMaterial::getAmbientRedColor,
                        (m, v) -> m.setAmbientRedColor((Short) v),
                        OBJMaterial::isAmbientRedColorAvailable, Short.valueOf((short) -1), color),
                new Property("AmbientGreenColor", OBJMaterial::getAmbientGreenColor,
                        (m, v) -> m.setAmbientGreenColor((Short) v),
                        OBJMaterial::isAmbientGreenColorAvailable, Short.valueOf((short) -1), color),
                new Property("AmbientBlueColor", OBJMaterial::getAmbientBlueColor,
                        (m, v) -> m.setAmbientBlueColor((Short) v),
                        OBJMaterial::isAmbientBlueColorAvailable, Short.valueOf((short) -1), color),
                new Property("DiffuseRedColor", OBJMaterial::getDiffuseRedColor,
                        (m, v) -> m.setDiffuseRedColor((Short) v),
                        OBJMaterial::isDiffuseRedColorAvailable, Short.valueOf((short) -1), color),
                new Property("DiffuseGreenColor", OBJMaterial::getDiffuseGreenColor,
                        (m, v) -> m.setDiffuseGreenColor((Short) v),
                        OBJMaterial::isDiffuseGreenColorAvailable, Short.valueOf((short) -1), color),
                new Property("DiffuseBlueColor", OBJMaterial::getDiffuseBlueColor,
                        (m, v) -> m.setDiffuseBlueColor((Short) v),
                        OBJMaterial::isDiffuseBlueColorAvailable, Short.valueOf((short) -1), color),
                new Property("SpecularRedColor", OBJMaterial::getSpecularRedColor,
                        (m, v) -> m.setSpecularRedColor((Short) v),
                        OBJMaterial::isSpecularRedColorAvailable, Short.valueOf((short) -1), color),
                new Property("SpecularGreenColor", OBJMaterial::getSpecularGreenColor,
                        (m, v) -> m.setSpecularGreenColor((Short) v),
                        OBJMaterial::isSpecularGreenColorAvailable, Short.valueOf((short) -1), color),
                new Property("SpecularBlueColor", OBJMaterial::getSpecularBlueColor,
                        (m, v) -> m.setSpecularBlueColor((Short) v),
                        OBJMaterial::isSpecularBlueColorAvailable, Short.valueOf((short) -1), color),
                new Property("SpecularCoefficient", OBJMaterial::getSpecularCoefficient,
                        (m, v) -> m.setSpecularCoefficient((Float) v),
                        OBJMaterial::isSpecularCoefficientAvailable, 0.0f, coef),
                new Property("AmbientTextureMap", OBJMaterial::getAmbientTextureMap,
                        (m, v) -> m.setAmbientTextureMap((Texture) v),
                        OBJMaterial::isAmbientTextureMapAvailable, null, new Texture("ambient.png", TEXTURE_ID)),
                new Property("DiffuseTextureMap", OBJMaterial::getDiffuseTextureMap,
                        (m, v) -> m.setDiffuseTextureMap((Texture) v),
                        OBJMaterial::isDiffuseTextureMapAvailable, null, new Texture("diffuse.png", TEXTURE_ID)),
                new Property("SpecularTextureMap", OBJMaterial::getSpecularTextureMap,
                        (m, v) -> m.setSpecularTextureMap((Texture) v),
                        OBJMaterial::isSpecularTextureMapAvailable, null, new Texture("specular.png", TEXTURE_ID)),
                new Property("AlphaTextureMap", OBJMaterial::getAlphaTextureMap,
                        (m, v) -> m.setAlphaTextureMap((Texture) v),
                        OBJMaterial::isAlphaTextureMapAvailable, null, new Texture("alpha.png", TEXTURE_ID)),
                new Property("BumpTextureMap", OBJMaterial::getBumpTextureMap,
                        (m, v) -> m.setBumpTextureMap((Texture) v),
                        OBJMaterial::isBumpTextureMapAvailable, null, new Texture("bump.png", TEXTURE_ID)),
                new Property("Transparency", OBJMaterial::getTransparency, (m, v) -> m.setTransparency((Short) v),
                        OBJMaterial::isTransparencyAvailable, Short.valueOf((short) -1), color),
                new Property("Illumination", OBJMaterial::getIllumination,
                        (m, v) -> m.setIllumination((Illumination) v),
                        OBJMaterial::isIlluminationAvailable, null, illumination)
        ).map(Arguments::of);
    }

    /**
     * Provides the groups of colors (ambient, diffuse and specular).
     *
     * @return stream of color groups.
     */
    private static Stream<Arguments> colorGroups() {
        return Stream.of(
                new ColorGroup("Ambient", OBJMaterial::getAmbientRedColor, OBJMaterial::getAmbientGreenColor,
                        OBJMaterial::getAmbientBlueColor, OBJMaterial::isAmbientRedColorAvailable,
                        OBJMaterial::isAmbientGreenColorAvailable, OBJMaterial::isAmbientBlueColorAvailable,
                        OBJMaterial::isAmbientColorAvailable, OBJMaterial::setAmbientColor),
                new ColorGroup("Diffuse", OBJMaterial::getDiffuseRedColor, OBJMaterial::getDiffuseGreenColor,
                        OBJMaterial::getDiffuseBlueColor, OBJMaterial::isDiffuseRedColorAvailable,
                        OBJMaterial::isDiffuseGreenColorAvailable, OBJMaterial::isDiffuseBlueColorAvailable,
                        OBJMaterial::isDiffuseColorAvailable, OBJMaterial::setDiffuseColor),
                new ColorGroup("Specular", OBJMaterial::getSpecularRedColor, OBJMaterial::getSpecularGreenColor,
                        OBJMaterial::getSpecularBlueColor, OBJMaterial::isSpecularRedColorAvailable,
                        OBJMaterial::isSpecularGreenColorAvailable, OBJMaterial::isSpecularBlueColorAvailable,
                        OBJMaterial::isSpecularColorAvailable, OBJMaterial::setSpecularColor)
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
        void set(OBJMaterial material, short red, short green, short blue);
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
    private record Property(String name, Function<OBJMaterial, Object> getter,
                            BiConsumer<OBJMaterial, Object> setter, Predicate<OBJMaterial> available,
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
    private record ColorGroup(String name, Function<OBJMaterial, Short> red, Function<OBJMaterial, Short> green,
                              Function<OBJMaterial, Short> blue, Predicate<OBJMaterial> redAvailable,
                              Predicate<OBJMaterial> greenAvailable, Predicate<OBJMaterial> blueAvailable,
                              Predicate<OBJMaterial> available, ColorSetter setter) {

        /**
         * {@inheritDoc}
         */
        @Override
        public String toString() {
            return name;
        }
    }
}
