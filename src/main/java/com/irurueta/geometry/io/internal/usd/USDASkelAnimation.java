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

import com.irurueta.geometry.io.GeometryDataException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * What a {@code SkelAnimation} prim animates: the local transforms of some joints and the weights of some blend
 * shapes. An attribute with time samples is a curve with them, and one that only has a default value is a curve of one
 * keyframe.
 */
final class USDASkelAnimation {

    /**
     * Number of values of a translation or a scale.
     */
    private static final int XYZ = 3;

    /**
     * Number of values of a quaternion.
     */
    private static final int QUATERNION = 4;

    /**
     * Prim of the animation.
     */
    private final USDAPrim prim;

    /**
     * Paths of the animated joints.
     */
    private final List<String> joints;

    /**
     * Position of each blend shape by its name.
     */
    private final Map<String, Integer> blendShapes = new HashMap<>();

    /**
     * Translations of all the joints, or null.
     */
    private final USDACurve translations;

    /**
     * Rotations of all the joints as quaternions, scalar first, or null.
     */
    private final USDACurve rotations;

    /**
     * Scales of all the joints, or null.
     */
    private final USDACurve scales;

    /**
     * Weights of all the blend shapes, or null.
     */
    private final USDACurve weights;

    /**
     * Constructor.
     *
     * @param prim     {@code SkelAnimation} prim.
     * @param timeline times of the layer.
     * @throws GeometryDataException if a joint or blend shape is repeated, a value is blocked or the number of values
     *                               does not match that of joints or blend shapes.
     */
    USDASkelAnimation(final USDAPrim prim, final USDATimeline timeline) throws GeometryDataException {
        this.prim = prim;
        final var jointTokens = prim.tokens(USDFormat.ATTR_JOINTS);
        joints = jointTokens != null ? jointTokens : List.of();
        if (joints.stream().distinct().count() != joints.size()) {
            throw prim.error("Repeated joint in " + USDFormat.ATTR_JOINTS);
        }
        final var shapeTokens = prim.tokens(USDFormat.ATTR_BLEND_SHAPES);
        final var shapes = shapeTokens != null ? shapeTokens : List.<String>of();
        for (var i = 0; i < shapes.size(); i++) {
            if (blendShapes.putIfAbsent(shapes.get(i), i) != null) {
                throw prim.error("Repeated blend shape: " + shapes.get(i));
            }
        }
        translations = curve(USDFormat.ATTR_TRANSLATIONS, XYZ, joints.size(), timeline);
        rotations = curve(USDFormat.ATTR_ROTATIONS, QUATERNION, joints.size(), timeline);
        scales = curve(USDFormat.ATTR_SCALES, XYZ, joints.size(), timeline);
        weights = curve(USDFormat.ATTR_BLEND_SHAPE_WEIGHTS, 1, shapes.size(), timeline);
        checkRotations();
    }

    /**
     * Gets the paths of the animated joints.
     *
     * @return paths.
     */
    List<String> joints() {
        return joints;
    }

    /**
     * Tells whether the transforms of the joints are animated.
     *
     * @return true if there are translations, rotations or scales.
     */
    boolean animatesJoints() {
        return translations != null || rotations != null || scales != null;
    }

    /**
     * Gets the translation of a joint.
     *
     * @param joint position in {@link #joints()}.
     * @return curve, or null if translations are not animated.
     */
    USDACurve translation(final int joint) {
        return component(translations, joint, XYZ);
    }

    /**
     * Gets the rotation of a joint.
     *
     * @param joint position in {@link #joints()}.
     * @return curve of quaternions, scalar first, or null if rotations are not animated.
     */
    USDACurve rotation(final int joint) {
        return component(rotations, joint, QUATERNION);
    }

    /**
     * Gets the scale of a joint.
     *
     * @param joint position in {@link #joints()}.
     * @return curve, or null if scales are not animated.
     */
    USDACurve scale(final int joint) {
        return component(scales, joint, XYZ);
    }

    /**
     * Gets the weights of the blend shapes of a mesh, in its order. A shape that this animation does not have gets 0.
     *
     * @param names names of the blend shapes of the mesh.
     * @return curve with a weight for each name, or null if weights are not animated.
     * @throws GeometryDataException if there are too many values.
     */
    USDACurve weights(final List<String> names) throws GeometryDataException {
        if (weights == null) {
            return null;
        }
        final var times = weights.times();
        final var all = weights.values();
        final var total = (long) times.length * names.size();
        if (total > Integer.MAX_VALUE) {
            throw prim.error("There are too many weights of blend shapes");
        }
        final var width = weights.componentCount();
        final var values = new double[(int) total];
        for (var i = 0; i < names.size(); i++) {
            final var position = blendShapes.get(names.get(i));
            if (position != null) {
                for (var k = 0; k < times.length; k++) {
                    values[k * names.size() + i] = all[k * width + position];
                }
            }
        }
        return USDACurve.linear(USDFormat.ATTR_BLEND_SHAPE_WEIGHTS, times, values, prim::error);
    }

    /**
     * Reads an attribute with values for all the joints or blend shapes.
     *
     * @param attribute name of the attribute.
     * @param width     number of values of each joint or blend shape.
     * @param count     number of joints or blend shapes.
     * @param timeline  times of the layer.
     * @return curve, or null if the attribute has no value or there is nothing to animate.
     * @throws GeometryDataException if a value is blocked or the number of values is wrong.
     */
    private USDACurve curve(final String attribute, final int width, final int count, final USDATimeline timeline)
            throws GeometryDataException {
        final var samples = prim.samples(attribute);
        final USDACurve result;
        final long values;
        if (samples != null) {
            result = count == 0 && samples.width() == 0 ? null : USDACurve.of(samples, timeline, prim::error);
            values = result != null ? result.componentCount() : 0;
        } else {
            final var numbers = prim.numbers(attribute);
            if (numbers == null) {
                return null;
            }
            values = numbers.length;
            result = numbers.length == 0 ? null
                    : USDACurve.linear(attribute, new double[1], numbers, prim::error);
        }
        if (values != (long) count * width) {
            throw prim.error(attribute + " must have " + count * (long) width + " values and has " + values);
        }
        return result;
    }

    /**
     * Checks that all the rotations are quaternions that can be normalised.
     *
     * @throws GeometryDataException if one is zero or its norm is not finite.
     */
    private void checkRotations() throws GeometryDataException {
        if (rotations == null) {
            return;
        }
        final var values = rotations.values();
        for (var i = 0; i < values.length; i += QUATERNION) {
            var sum = 0.0;
            for (var j = 0; j < QUATERNION; j++) {
                sum += values[i + j] * values[i + j];
            }
            if (!(sum > 0.0 && Double.isFinite(sum))) {
                throw prim.error(USDFormat.ATTR_ROTATIONS
                        + " must be quaternions that are not zero and have a finite norm");
            }
        }
    }

    /**
     * Gets the values of a joint.
     *
     * @param curve curve of all the joints, or null.
     * @param joint position of the joint.
     * @param width number of values of each joint.
     * @return curve of the joint, or null.
     */
    private static USDACurve component(final USDACurve curve, final int joint, final int width) {
        if (curve == null) {
            return null;
        }
        final var components = new int[width];
        for (var i = 0; i < width; i++) {
            components[i] = joint * width + i;
        }
        return curve.select(components);
    }
}
