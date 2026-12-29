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

import com.irurueta.geometry.GeometryInterpolator;

/**
 * State of the material colours and opacities of a {@link ScenePose}. An opacity is handled as one more colour, of a
 * single value, but it is stored apart. It is a copy of the rest colours and opacities of the scene, so no material is
 * ever written.
 * <p>
 * All arrays are created by the constructor, and no other method allocates memory, except to report an error.
 */
final class ScenePoseColors {

    /**
     * Number of the base colour, in the order of the availability flags.
     */
    private static final int BASE = 0;

    /**
     * Number of the emissive colour, in the order of the availability flags.
     */
    private static final int EMISSIVE = 1;

    /**
     * Number of the ambient colour, in the order of the availability flags.
     */
    private static final int AMBIENT = 2;

    /**
     * Number of the diffuse colour, in the order of the availability flags.
     */
    private static final int DIFFUSE = 3;

    /**
     * Number of the specular colour, in the order of the availability flags.
     */
    private static final int SPECULAR = 4;

    /**
     * Number of the opacity, after those of the colours.
     */
    private static final int OPACITY = 5;

    /**
     * Position of each colour in the values of a material, in the order of the availability flags.
     */
    private static final int[] COLOR_OFFSETS = {Scene.BASE_COLOR_OFFSET, Scene.EMISSIVE_COLOR_OFFSET,
        Scene.AMBIENT_COLOR_OFFSET, Scene.DIFFUSE_COLOR_OFFSET, Scene.SPECULAR_COLOR_OFFSET};

    /**
     * Scene of the materials.
     */
    private final Scene scene;

    /**
     * Colours of all the materials, {@link Scene#MATERIAL_COLOR_VALUES} values per material.
     */
    private final double[] colors;

    /**
     * Whether each colour is available, {@link Scene#MATERIAL_COLORS} values per material.
     */
    private final boolean[] available;

    /**
     * Opacities of all the materials, one value per material.
     */
    private final double[] opacities;

    /**
     * Whether each opacity is available, one value per material.
     */
    private final boolean[] opacitiesAvailable;

    /**
     * Creates the colours of the materials of a scene, which must be reset before they are used.
     *
     * @param scene scene of the materials.
     * @throws ArithmeticException if the scene has so many materials that their colours do not fit in an array.
     */
    ScenePoseColors(final Scene scene) {
        this.scene = scene;
        final var count = scene.getMaterials().size();
        colors = new double[Math.multiplyExact(count, Scene.MATERIAL_COLOR_VALUES)];
        available = new boolean[count * Scene.MATERIAL_COLORS];
        opacities = new double[count];
        opacitiesAvailable = new boolean[count];
    }

    /**
     * Restores the rest colours and opacities.
     */
    void reset() {
        scene.copyRestColors(colors, available);
        scene.copyRestOpacities(opacities, opacitiesAvailable);
    }

    /**
     * Sets a colour of a material, which becomes available.
     *
     * @param material index of the material.
     * @param property a colour property or the opacity.
     * @param values   array containing the values.
     * @param offset   position of the values.
     * @throws IllegalArgumentException if there is no material with the given index, the property is not a colour nor
     *                                  the opacity, the array is null, the range does not fit in it or a value is not
     *                                  finite. Nothing is changed in that case.
     */
    void set(final int material, final AnimationChannel.Property property, final double[] values, final int offset) {
        final var color = color(material, property);
        write(material, color, 0, property.getComponentCount(), values, offset);
    }

    /**
     * Sets some consecutive values of a colour of a material, which becomes available, and keeps the others.
     *
     * @param material       index of the material.
     * @param property       a colour property or the opacity.
     * @param firstComponent first value of the colour that is set.
     * @param componentCount number of values that are set.
     * @param values         array containing the values.
     * @param offset         position of the values.
     * @throws IllegalArgumentException if there is no material with the given index, the property is not a colour nor
     *                                  the opacity, the values are not in the colour, the array is null, the range
     *                                  does not fit in it or a value is not finite. Nothing is changed in that case.
     */
    void setComponents(final int material, final AnimationChannel.Property property, final int firstComponent,
                       final int componentCount, final double[] values, final int offset) {
        final var color = color(material, property);
        if (firstComponent < 0 || componentCount < 1
                || componentCount > property.getComponentCount() - firstComponent) {
            throw new IllegalArgumentException(property + " does not have " + componentCount + " values from "
                    + firstComponent);
        }
        write(material, color, firstComponent, componentCount, values, offset);
    }

    /**
     * Writes a colour of a material, or its default value if it is not available.
     *
     * @param material index of the material.
     * @param property a colour property or the opacity.
     * @param result   array where the values are stored.
     * @param offset   position of the values.
     * @return true if the colour is available.
     * @throws IllegalArgumentException if there is no material with the given index, the property is not a colour nor
     *                                  the opacity, the array is null or the range does not fit in it. Nothing is
     *                                  written in that case.
     */
    boolean get(final int material, final AnimationChannel.Property property, final float[] result,
                final int offset) {
        final var color = color(material, property);
        final var count = property.getComponentCount();
        ScenePose.checkResult(result, offset, count);
        if (color == OPACITY) {
            result[offset] = (float) opacities[material];
            return opacitiesAvailable[material];
        }
        final var position = material * Scene.MATERIAL_COLOR_VALUES + COLOR_OFFSETS[color];
        for (var i = 0; i < count; i++) {
            result[offset + i] = (float) colors[position + i];
        }
        return available[material * Scene.MATERIAL_COLORS + color];
    }

    /**
     * Makes these colours the blend of those of two poses, which can include this one. A colour is available if it
     * is in any of the blended poses, or in the one that is copied with a factor of 0 or 1.
     *
     * @param a      colours obtained with a factor of 0.
     * @param b      colours obtained with a factor of 1.
     * @param factor blending factor, between 0 and 1.
     */
    void blend(final ScenePoseColors a, final ScenePoseColors b, final double factor) {
        if (factor == 0.0) {
            copy(a);
        } else if (factor == 1.0) {
            copy(b);
        } else {
            GeometryInterpolator.interpolate(a.colors, 0, b.colors, 0, colors.length, factor, colors, 0);
            for (var i = 0; i < available.length; i++) {
                available[i] = a.available[i] || b.available[i];
            }
            GeometryInterpolator.interpolate(a.opacities, 0, b.opacities, 0, opacities.length, factor, opacities, 0);
            for (var i = 0; i < opacitiesAvailable.length; i++) {
                opacitiesAvailable[i] = a.opacitiesAvailable[i] || b.opacitiesAvailable[i];
            }
        }
    }

    /**
     * Copies the colours of another pose.
     *
     * @param source colours to copy, which can be these ones.
     */
    private void copy(final ScenePoseColors source) {
        System.arraycopy(source.colors, 0, colors, 0, colors.length);
        System.arraycopy(source.available, 0, available, 0, available.length);
        System.arraycopy(source.opacities, 0, opacities, 0, opacities.length);
        System.arraycopy(source.opacitiesAvailable, 0, opacitiesAvailable, 0, opacitiesAvailable.length);
    }

    /**
     * Writes some values of a colour of a material, which becomes available.
     *
     * @param material       index of the material, which exists.
     * @param color          number of the colour, in the order of the availability flags.
     * @param firstComponent first value of the colour that is set.
     * @param count          number of values that are set, which fit in the colour.
     * @param values         array containing the values.
     * @param offset         position of the values.
     * @throws IllegalArgumentException if the array is null, the range does not fit in it or a value is not finite.
     *                                  Nothing is changed in that case.
     */
    private void write(final int material, final int color, final int firstComponent, final int count,
                       final double[] values, final int offset) {
        ScenePose.checkRange(values, offset, count, "values");
        for (var i = 0; i < count; i++) {
            if (!Double.isFinite(values[offset + i])) {
                throw new IllegalArgumentException("values must be finite");
            }
        }
        if (color == OPACITY) {
            opacities[material] = values[offset];
            opacitiesAvailable[material] = true;
        } else {
            System.arraycopy(values, offset, colors,
                    material * Scene.MATERIAL_COLOR_VALUES + COLOR_OFFSETS[color] + firstComponent, count);
            available[material * Scene.MATERIAL_COLORS + color] = true;
        }
    }

    /**
     * Checks a material and a property and gets the number of the colour.
     *
     * @param material index of the material.
     * @param property a colour property or the opacity.
     * @return number of the colour, in the order of the availability flags.
     * @throws IllegalArgumentException if there is no material with the given index or the property is not a colour
     *                                  nor the opacity.
     */
    private int color(final int material, final AnimationChannel.Property property) {
        if (material < 0 || material >= scene.getMaterials().size()) {
            throw new IllegalArgumentException("there is no material with index " + material);
        }
        if (property == null) {
            throw new IllegalArgumentException("property must not be null");
        }
        return switch (property) {
            case BASE_COLOR -> BASE;
            case EMISSIVE_COLOR -> EMISSIVE;
            case AMBIENT_COLOR -> AMBIENT;
            case DIFFUSE_COLOR -> DIFFUSE;
            case SPECULAR_COLOR -> SPECULAR;
            case OPACITY -> OPACITY;
            default -> throw new IllegalArgumentException(property + " is not a colour nor the opacity");
        };
    }
}
