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
package com.irurueta.geometry.io.internal.usd;

import com.irurueta.geometry.Transform4x4;
import com.irurueta.geometry.io.AnimationChannel;
import com.irurueta.geometry.io.AnimationTarget;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.NodeTransform;
import com.irurueta.geometry.io.TransformOperation;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Transform of a prim: its {@code xformOp} attributes and its {@code xformOpOrder}, which can be received in any order.
 * <p>
 * USD matrices have row vectors, so the values of a {@code matrix4d} in the order of the file are already the
 * column-major order of the matrix with column vectors. With column vectors, the order {@code [A, B, C]} is the product
 * {@code A * B * C}, and a rotation such as {@code rotateXYZ}, which applies X first, is {@code Rz * Ry * Rx}.
 * <p>
 * Default values are checked when they are received, even those of operations that are not in the order. The order is
 * checked when the matrix or the node is asked for. Operations that are not in the order are ignored, as USD does.
 * <p>
 * An operation can also have time samples. {@link #matrix()} uses its default value, or its earliest sample if it has no
 * default, and {@link #animate(USDATimeline)} gives the transform of a node and the curves that animate it.
 */
final class USDATransform {

    /**
     * Prefix of the name of a transform operation.
     */
    private static final String PREFIX = "xformOp:";

    /**
     * Prefix of an operation of the order that is applied inverted.
     */
    private static final String INVERT = "!invert!";

    /**
     * Element of the order that ignores the transform of the ancestors.
     */
    private static final String RESET = "!resetXformStack!";

    /**
     * Separator of the parts of the name of an attribute.
     */
    private static final char NAMESPACE_SEPARATOR = ':';

    /**
     * Number of values of a vector.
     */
    private static final int VECTOR_VALUES = 3;

    /**
     * Number of values of a quaternion.
     */
    private static final int QUATERNION_VALUES = 4;

    /**
     * End of the error message of a value that is not made of numbers.
     */
    private static final String NOT_NUMERIC = " must be numeric";

    /**
     * Separator of the axis in the name of one of the three rotations of an operation.
     */
    private static final String AXIS_SEPARATOR = ":";

    /**
     * Position of the angle in the values of an axis rotation.
     */
    private static final int ANGLE_COMPONENT = 3;

    /**
     * Creates the exception of an error from its message, so that the caller can add where it happened.
     */
    private final Function<String, GeometryDataException> errors;

    /**
     * Default values of the operations by full name. It is null for an operation without value and for one whose type is
     * not supported.
     */
    private final Map<String, Value> operations = new HashMap<>();

    /**
     * Time samples of the operations by full name.
     */
    private final Map<String, USDASamples> samples = new HashMap<>();

    /**
     * Elements of {@code xformOpOrder}.
     */
    private List<?> order = List.of();

    /**
     * Creates the transform of a prim.
     *
     * @param errors creates the exception of an error from its message; it is expected to add the path of the prim.
     */
    USDATransform(final Function<String, GeometryDataException> errors) {
        this.errors = errors;
    }

    /**
     * Keeps a transform operation of the prim.
     *
     * @param name  full name of the attribute, such as {@code xformOp:translate:pivot}.
     * @param value value as given by the parser (a number or nested lists of numbers), or null if it has none.
     * @throws GeometryDataException if the operation is supported and its value is not valid.
     */
    void put(final String name, final Object value) throws GeometryDataException {
        final var type = typeOf(name);
        if (type == null || value == null) {
            operations.put(name, null);
        } else {
            final var values = valuesOf(type, name, value);
            operations.put(name, new Value(values, matrixOf(type, name, values)));
        }
    }

    /**
     * Keeps the time samples of a transform operation of the prim. They are read when the matrix or the node is asked
     * for, so samples can still be added to them.
     *
     * @param name             full name of the attribute, without {@code .timeSamples}.
     * @param operationSamples samples of the attribute.
     */
    void putSamples(final String name, final USDASamples operationSamples) {
        samples.put(name, operationSamples);
    }

    /**
     * Keeps the value of {@code xformOpOrder}. A value that is not a list is ignored.
     *
     * @param value value as given by the parser, or null.
     */
    void setOrder(final Object value) {
        if (value instanceof List<?> list) {
            order = list;
        }
    }

    /**
     * Tells whether the transform of the ancestors of the prim is ignored.
     *
     * @return true if the order has {@code !resetXformStack!}.
     */
    boolean resetsStack() {
        return order.contains(RESET);
    }

    /**
     * Composes the operations of the order. What comes before the last {@code !resetXformStack!} is ignored. An
     * operation without default value has the value of its earliest sample, and it is the identity if that sample is
     * blocked or it has none.
     *
     * @return 4x4 matrix with column vectors, in column-major order, or null if no operation applies.
     * @throws GeometryDataException if an operation of the order is missing, is not supported, has a sample that is not
     *                               valid, or has to be inverted and has no inverse.
     */
    double[] matrix() throws GeometryDataException {
        double[] result = null;
        for (final var element : appliedElements()) {
            final var operation = evaluate(element);
            if (result == null) {
                // the first matrix is kept as it is, so that a single operation is exact
                result = operation;
            } else {
                Transform4x4.multiply(result, 0, operation, 0, result, 0);
            }
        }
        return result;
    }

    /**
     * Gets the transform of the node of the prim and the curves that animate it.
     * <p>
     * Without samples in the operations of the order, the node has the matrix of {@link #matrix()} and there are no
     * curves. Otherwise the rest transform has the default values, or the earliest samples, and:
     * <ul>
     * <li>if {@code orient} is animated and the order is translate, orient, scale (any of them can be missing, and none
     * is inverted), the node has a translation, a rotation and a scale, and the curves animate
     * {@code TRANSLATION}, {@code ROTATION} and {@code SCALE}, with rotations that are interpolated spherically;</li>
     * <li>else the node has a list of operations and the curves animate their values. A rotation of three axes is three
     * operations, angles are in radians, inverted translations and rotations are negated, and the quaternion of an
     * {@code orient} is resampled so that its values can be linearly interpolated.</li>
     * </ul>
     *
     * @param timeline times of the layer, which are only used by animated operations.
     * @return the transform of the node and its curves, in the order of the operations.
     * @throws GeometryDataException if an operation of the order is missing or is not supported, a value or a sample of
     *                               it is not valid or is blocked, it has to be inverted and has no inverse, it is an
     *                               animated inverted {@code scale} or {@code transform}, or an {@code orient} needs too
     *                               many keyframes.
     */
    Animated animate(final USDATimeline timeline) throws GeometryDataException {
        final var applied = appliedElements();
        if (applied.stream().noneMatch(element -> isAnimated(nameOf(element)))) {
            final var matrix = matrix();
            return new Animated(matrix == null ? NodeTransform.IDENTITY : NodeTransform.ofMatrix(matrix), List.of());
        }
        final var elements = new ArrayList<Element>(applied.size());
        for (final var element : applied) {
            elements.add(elementOf(element));
        }
        return isAnimatedPlainOrient(elements) ? decomposed(elements, timeline) : composed(elements, timeline);
    }

    /**
     * Gets the elements of the order that are applied, which are those after the last reset of the stack.
     *
     * @return the elements.
     */
    private List<String> appliedElements() {
        return order.subList(order.lastIndexOf(RESET) + 1, order.size()).stream().map(String::valueOf).toList();
    }

    /**
     * Indicates whether an operation has samples.
     *
     * @param name full name of the operation.
     * @return true if it has at least one.
     */
    private boolean isAnimated(final String name) {
        final var operationSamples = samples.get(name);
        return operationSamples != null && !operationSamples.isEmpty();
    }

    /**
     * Indicates whether the order is translate, orient, scale, any of them can be missing, with an animated orient.
     *
     * @param elements elements of the order.
     * @return true if it is.
     */
    private boolean isAnimatedPlainOrient(final List<Element> elements) {
        var previous = -1;
        var animated = false;
        for (final var element : elements) {
            final var position = switch (element.type()) {
                case TRANSLATE -> 0;
                case ORIENT -> 1;
                case SCALE -> 2;
                default -> -1;
            };
            if (element.inverted() || position <= previous) {
                return false;
            }
            previous = position;
            animated |= element.type() == Type.ORIENT && isAnimated(element.name());
        }
        return animated;
    }

    /**
     * Checks an element of the order.
     *
     * @param text element, which can be an inverted operation.
     * @return the parts of the element.
     * @throws GeometryDataException if the operation is missing or is not supported.
     */
    private Element elementOf(final String text) throws GeometryDataException {
        final var name = nameOf(text);
        final var type = typeOf(name);
        if (type == null) {
            throw errors.apply("Unsupported transform operation '" + name + "'");
        }
        if (!operations.containsKey(name) && !samples.containsKey(name)) {
            throw errors.apply("Missing transform operation '" + name + "' of " + USDFormat.ATTR_XFORM_OP_ORDER);
        }
        return new Element(text, name, type, text.startsWith(INVERT));
    }

    /**
     * Gets the matrix of an element of the order with its default value or its earliest sample.
     *
     * @param text element, which can be an inverted operation.
     * @return a new matrix.
     * @throws GeometryDataException if the operation is missing, is not supported, is not valid or has no inverse.
     */
    private double[] evaluate(final String text) throws GeometryDataException {
        final var element = elementOf(text);
        final var matrix = staticMatrix(element);
        if (matrix == null) {
            return identity();
        }
        if (!element.inverted()) {
            return matrix.clone();
        }
        final var inverse = new double[Transform4x4.MATRIX_LENGTH];
        if (!Transform4x4.invert(matrix, 0, inverse, 0)) {
            throw errors.apply("Cannot invert the transform operation '" + element.name() + "': it has no inverse");
        }
        return inverse;
    }

    /**
     * Gets the matrix of the operation of an element, without inverting it.
     *
     * @param element element.
     * @return the matrix, or null if the operation has neither a default value nor an earliest sample with a value.
     * @throws GeometryDataException if the earliest sample is not valid.
     */
    private double[] staticMatrix(final Element element) throws GeometryDataException {
        final var value = operations.get(element.name());
        if (value != null) {
            return value.matrix();
        }
        final var operationSamples = samples.get(element.name());
        if (!isAnimated(element.name()) || operationSamples.isBlocked(0)) {
            return null;
        }
        final var values = operationSamples.valuesAt(0);
        if (values == null) {
            throw errors.apply(element.name() + NOT_NUMERIC);
        }
        checkValueCount(element.type(), element.name(), values.length);
        return matrixOf(element.type(), element.name(), values);
    }

    /**
     * Creates the curve of the samples of an animated operation, with the values of the file.
     *
     * @param element  element of the order.
     * @param timeline times of the layer.
     * @return the curve.
     * @throws GeometryDataException if the samples are not valid.
     */
    private USDACurve curveOf(final Element element, final USDATimeline timeline) throws GeometryDataException {
        final var result = USDACurve.of(samples.get(element.name()), timeline, errors);
        checkValueCount(element.type(), element.name(), result.componentCount());
        return result;
    }

    /**
     * Gets the values of an animated operation in the rest transform.
     *
     * @param name  full name of the operation.
     * @param curve curve of its samples.
     * @return the default value, or the earliest sample.
     */
    private double[] restValues(final String name, final USDACurve curve) {
        final var value = operations.get(name);
        return value != null ? value.values() : Arrays.copyOf(curve.values(), curve.componentCount());
    }

    /**
     * Creates the node of an order translate, orient, scale with an animated orient.
     *
     * @param elements elements of the order.
     * @param timeline times of the layer.
     * @return the node and its curves.
     * @throws GeometryDataException if some operation is not valid.
     */
    private Animated decomposed(final List<Element> elements, final USDATimeline timeline)
            throws GeometryDataException {
        double[] translation = null;
        double[] rotation = null;
        double[] scale = null;
        final var curves = new ArrayList<Curve>();
        for (final var element : elements) {
            USDACurve curve = null;
            final double[] rest;
            if (isAnimated(element.name())) {
                curve = curveOf(element, timeline);
                rest = restValues(element.name(), curve);
            } else {
                final var value = operations.get(element.name());
                rest = value == null ? null : value.values();
            }
            final AnimationChannel.Property property;
            switch (element.type()) {
                case TRANSLATE -> {
                    property = AnimationChannel.Property.TRANSLATION;
                    translation = rest;
                }
                case SCALE -> {
                    property = AnimationChannel.Property.SCALE;
                    scale = rest;
                }
                default -> {
                    property = AnimationChannel.Property.ROTATION;
                    rotation = rest;
                    if (curve != null) {
                        checkQuaternions(element.name(), curve);
                    }
                }
            }
            if (curve != null) {
                curves.add(new Curve(property, AnimationTarget.NO_OPERATION, 0, curve));
            }
        }
        return new Animated(NodeTransform.ofTranslationRotationScale(translation, rotation, scale), curves);
    }

    /**
     * Creates the node of a list of operations.
     *
     * @param elements elements of the order.
     * @param timeline times of the layer.
     * @return the node and its curves.
     * @throws GeometryDataException if some operation is not valid or cannot be animated.
     */
    private Animated composed(final List<Element> elements, final USDATimeline timeline)
            throws GeometryDataException {
        final var result = new ArrayList<TransformOperation>();
        final var curves = new ArrayList<Curve>();
        for (final var element : elements) {
            if (isAnimated(element.name())) {
                addAnimated(element, timeline, result, curves);
            } else {
                result.add(TransformOperation.matrix(element.text(), evaluate(element.text())));
            }
        }
        return new Animated(NodeTransform.ofOperations(result), curves);
    }

    /**
     * Adds the operations and curves of an animated element of the order.
     *
     * @param element  element.
     * @param timeline times of the layer.
     * @param result   operations of the node, where those of the element are added.
     * @param curves   curves of the node, where those of the element are added.
     * @throws GeometryDataException if the samples are not valid or the element cannot be animated.
     */
    private void addAnimated(final Element element, final USDATimeline timeline,
                             final List<TransformOperation> result, final List<Curve> curves)
            throws GeometryDataException {
        final var type = element.type();
        if (element.inverted() && (type == Type.SCALE || type == Type.TRANSFORM)) {
            throw errors.apply("Cannot animate the inverted transform operation '" + element.name()
                    + "': its inverse is not linear");
        }
        final var curve = curveOf(element, timeline);
        final var rest = restValues(element.name(), curve);
        final var sign = element.inverted() ? -1.0 : 1.0;
        final var factor = sign * Math.toRadians(1.0);
        final var text = element.text();
        switch (type) {
            case TRANSLATE -> add(TransformOperation.translation(text, sign * rest[0], sign * rest[1],
                    sign * rest[2]), 0, curve.scale(sign), result, curves);
            case SCALE -> add(TransformOperation.scale(text, rest[0], rest[1], rest[2]), 0, curve, result, curves);
            case TRANSFORM -> add(TransformOperation.matrix(text, rest), 0, curve, result, curves);
            case ORIENT -> {
                // the inverse of a rotation is that of the conjugate quaternion
                final var rotation = (element.inverted() ? curve.scale(1.0, -1.0, -1.0, -1.0) : curve)
                        .resampleRotation(USDACurve.MAX_KEYFRAMES);
                add(TransformOperation.quaternionRotation(text, rest[0], sign * rest[1], sign * rest[2],
                        sign * rest[QUATERNION_VALUES - 1]), 0, rotation, result, curves);
            }
            case ROTATE_X, ROTATE_Y, ROTATE_Z -> add(axisRotation(text, type.axes.charAt(0), rest[0] * factor),
                    ANGLE_COMPONENT, curve.scale(factor), result, curves);
            default -> {
                for (var i = 0; i < VECTOR_VALUES; i++) {
                    // the first operation is the outermost one, which is the last axis unless inverted
                    final var axis = type.axes.charAt(element.inverted() ? i : VECTOR_VALUES - 1 - i);
                    final var component = axis - 'X';
                    add(axisRotation(text + AXIS_SEPARATOR + axis, axis, rest[component] * factor), ANGLE_COMPONENT,
                            curve.select(component).scale(factor), result, curves);
                }
            }
        }
    }

    /**
     * Checks that the quaternions of all samples have a rotation.
     *
     * @param name  full name of the operation.
     * @param curve curve of quaternions.
     * @throws GeometryDataException if a quaternion is zero or has a norm that is not finite.
     */
    private void checkQuaternions(final String name, final USDACurve curve) throws GeometryDataException {
        final var values = curve.values();
        for (var i = 0; i < values.length; i += QUATERNION_VALUES) {
            checkQuaternion(name, Arrays.copyOfRange(values, i, i + QUATERNION_VALUES));
        }
    }

    /**
     * Checks that a quaternion has a rotation.
     *
     * @param name   full name of the operation.
     * @param values quaternion.
     * @throws GeometryDataException if it is zero or has a norm that is not finite.
     */
    private void checkQuaternion(final String name, final double[] values) throws GeometryDataException {
        final var norm = Math.sqrt(Arrays.stream(values).map(v -> v * v).sum());
        if (norm == 0.0 || !Double.isFinite(norm)) {
            throw errors.apply(name + " must be a quaternion that is not zero and has a finite norm");
        }
    }

    /**
     * Checks the number of values of an operation.
     *
     * @param type  type of the operation.
     * @param name  full name of the operation.
     * @param count number of values.
     * @throws GeometryDataException if it is not the number of values of the type.
     */
    private void checkValueCount(final Type type, final String name, final int count) throws GeometryDataException {
        if (count != type.valueCount) {
            throw errors.apply(name + " must have " + type.valueCount + " numbers");
        }
    }

    /**
     * Computes the matrix of the value of an operation.
     *
     * @param type   type of the operation.
     * @param name   full name of the operation.
     * @param values as many finite numbers as the type needs.
     * @return the matrix in column-major order.
     * @throws GeometryDataException if the value is not valid.
     */
    private double[] matrixOf(final Type type, final String name, final double[] values) throws GeometryDataException {
        return switch (type) {
            case TRANSFORM -> values;
            case TRANSLATE -> matrixFrom(TransformOperation.translation(name, values[0], values[1], values[2]));
            case SCALE -> matrixFrom(TransformOperation.scale(name, values[0], values[1], values[2]));
            case ORIENT -> {
                checkQuaternion(name, values);
                yield matrixFrom(TransformOperation.quaternionRotation(name, values[0], values[1], values[2],
                        values[QUATERNION_VALUES - 1]));
            }
            case ROTATE_X, ROTATE_Y, ROTATE_Z -> rotation(name, type.axes.charAt(0), values[0]);
            default -> eulerRotation(type, name, values);
        };
    }

    /**
     * Reads the numbers of the value of an operation.
     *
     * @param type  type of the operation.
     * @param name  full name of the operation.
     * @param value number or nested lists of numbers.
     * @return as many finite numbers as the type needs, in the order of the file.
     * @throws GeometryDataException if there is another number of them, or some is not a number or is not finite.
     */
    private double[] valuesOf(final Type type, final String name, final Object value) throws GeometryDataException {
        final var numbers = new ArrayList<Double>(type.valueCount);
        flatten(type, name, value, numbers);
        checkValueCount(type, name, numbers.size());
        final var result = numbers.stream().mapToDouble(Double::doubleValue).toArray();
        if (!Arrays.stream(result).allMatch(Double::isFinite)) {
            throw errors.apply(name + " has a value that is not finite");
        }
        return result;
    }

    /**
     * Adds the numbers of nested lists, stopping after one more than needed so that large values are not copied.
     *
     * @param type    type of the operation.
     * @param name    full name of the operation.
     * @param value   number or list.
     * @param numbers list where the numbers are added.
     * @throws GeometryDataException if there is something that is not a number.
     */
    private void flatten(final Type type, final String name, final Object value, final List<Double> numbers)
            throws GeometryDataException {
        if (value instanceof Number number) {
            if (numbers.size() <= type.valueCount) {
                numbers.add(number.doubleValue());
            }
        } else if (value instanceof List<?> list) {
            for (final var element : list) {
                flatten(type, name, element, numbers);
            }
        } else {
            throw errors.apply(name + (type == Type.TRANSFORM ? " must be a matrix of numbers" : NOT_NUMERIC));
        }
    }

    /**
     * Gets the full name of the operation of an element of the order.
     *
     * @param element element, which can be an inverted operation.
     * @return the name.
     */
    private static String nameOf(final String element) {
        return element.startsWith(INVERT) ? element.substring(INVERT.length()) : element;
    }

    /**
     * Gets the type of an operation from its name, such as {@code translate} in {@code xformOp:translate:pivot}.
     *
     * @param name full name of the operation.
     * @return the type, or null if it is not supported.
     */
    private static Type typeOf(final String name) {
        if (!name.startsWith(PREFIX)) {
            return null;
        }
        final var end = name.indexOf(NAMESPACE_SEPARATOR, PREFIX.length());
        final var type = name.substring(PREFIX.length(), end < 0 ? name.length() : end);
        return Arrays.stream(Type.values()).filter(candidate -> candidate.token.equals(type)).findFirst().orElse(null);
    }

    /**
     * Composes the three rotations of an operation such as {@code rotateXYZ}.
     *
     * @param type    type of the operation, whose axes give the order in which the rotations are applied.
     * @param name    full name of the operation.
     * @param degrees angles around X, Y and Z, whatever the order.
     * @return the matrix in column-major order.
     */
    private static double[] eulerRotation(final Type type, final String name, final double[] degrees) {
        final var result = identity();
        for (var i = 0; i < VECTOR_VALUES; i++) {
            final var axis = type.axes.charAt(i);
            // each rotation is applied after the previous ones, hence it multiplies on the left
            Transform4x4.multiply(rotation(name, axis, degrees[axis - 'X']), 0, result, 0, result, 0);
        }
        return result;
    }

    /**
     * Adds an operation and the curve that animates its values.
     *
     * @param operation      operation.
     * @param firstComponent first value of the operation that is animated.
     * @param curve          curve.
     * @param result         operations of the node.
     * @param curves         curves of the node.
     */
    private static void add(final TransformOperation operation, final int firstComponent, final USDACurve curve,
                            final List<TransformOperation> result, final List<Curve> curves) {
        curves.add(new Curve(AnimationChannel.Property.OPERATION, result.size(), firstComponent, curve));
        result.add(operation);
    }

    /**
     * Computes a rotation around an axis of the coordinate system.
     *
     * @param name    full name of the operation.
     * @param axis    {@code X}, {@code Y} or {@code Z}.
     * @param degrees angle.
     * @return the matrix in column-major order.
     */
    private static double[] rotation(final String name, final char axis, final double degrees) {
        return matrixFrom(axisRotation(name, axis, Math.toRadians(degrees)));
    }

    /**
     * Creates a rotation around an axis of the coordinate system.
     *
     * @param name    name of the operation.
     * @param axis    {@code X}, {@code Y} or {@code Z}.
     * @param radians angle.
     * @return the operation.
     */
    private static TransformOperation axisRotation(final String name, final char axis, final double radians) {
        return TransformOperation.axisRotation(name, axis == 'X' ? 1.0 : 0.0, axis == 'Y' ? 1.0 : 0.0,
                axis == 'Z' ? 1.0 : 0.0, radians);
    }

    /**
     * Gets the matrix of an operation.
     *
     * @param operation operation.
     * @return a new matrix in column-major order.
     */
    private static double[] matrixFrom(final TransformOperation operation) {
        final var result = new double[Transform4x4.MATRIX_LENGTH];
        operation.getMatrix(result, 0);
        return result;
    }

    /**
     * Creates the identity.
     *
     * @return a new identity matrix.
     */
    private static double[] identity() {
        return matrixFrom(TransformOperation.translation(null, 0.0, 0.0, 0.0));
    }

    /**
     * Supported types of operation.
     */
    private enum Type {
        /**
         * Translation.
         */
        TRANSLATE("translate", VECTOR_VALUES, ""),

        /**
         * Scale.
         */
        SCALE("scale", VECTOR_VALUES, ""),

        /**
         * Rotation around X.
         */
        ROTATE_X("rotateX", 1, "X"),

        /**
         * Rotation around Y.
         */
        ROTATE_Y("rotateY", 1, "Y"),

        /**
         * Rotation around Z.
         */
        ROTATE_Z("rotateZ", 1, "Z"),

        /**
         * Rotation around X, then Y, then Z.
         */
        ROTATE_XYZ("rotateXYZ", VECTOR_VALUES, "XYZ"),

        /**
         * Rotation around X, then Z, then Y.
         */
        ROTATE_XZY("rotateXZY", VECTOR_VALUES, "XZY"),

        /**
         * Rotation around Y, then X, then Z.
         */
        ROTATE_YXZ("rotateYXZ", VECTOR_VALUES, "YXZ"),

        /**
         * Rotation around Y, then Z, then X.
         */
        ROTATE_YZX("rotateYZX", VECTOR_VALUES, "YZX"),

        /**
         * Rotation around Z, then X, then Y.
         */
        ROTATE_ZXY("rotateZXY", VECTOR_VALUES, "ZXY"),

        /**
         * Rotation around Z, then Y, then X.
         */
        ROTATE_ZYX("rotateZYX", VECTOR_VALUES, "ZYX"),

        /**
         * Quaternion, with the scalar first.
         */
        ORIENT("orient", QUATERNION_VALUES, ""),

        /**
         * Whole matrix.
         */
        TRANSFORM("transform", Transform4x4.MATRIX_LENGTH, "");

        /**
         * Name of the type in the name of an attribute.
         */
        private final String token;

        /**
         * Number of values.
         */
        private final int valueCount;

        /**
         * Axes of the rotations in the order in which they are applied, empty if it is not a rotation around them.
         */
        private final String axes;

        /**
         * Creates a type.
         *
         * @param token  name in the name of an attribute.
         * @param valueCount number of values.
         * @param axes   axes of the rotations.
         */
        Type(final String token, final int valueCount, final String axes) {
            this.token = token;
            this.valueCount = valueCount;
            this.axes = axes;
        }
    }

    /**
     * Curve that animates the node of a prim.
     *
     * @param property       {@code OPERATION}, {@code TRANSLATION}, {@code ROTATION} or {@code SCALE}.
     * @param operation      position of the animated operation in those of the node, or
     *                       {@link AnimationTarget#NO_OPERATION} if the property is not {@code OPERATION}.
     * @param firstComponent first value of the operation that is animated, or zero.
     * @param curve          values along time.
     */
    record Curve(AnimationChannel.Property property, int operation, int firstComponent, USDACurve curve) {

        /**
         * Gets what the channel of this curve animates.
         *
         * @param node node of the prim.
         * @return the target.
         */
        AnimationTarget target(final int node) {
            return property == AnimationChannel.Property.OPERATION
                    ? AnimationTarget.ofOperation(node, operation, firstComponent, curve.componentCount())
                    : AnimationTarget.of(property, node);
        }
    }

    /**
     * Transform of the node of a prim and the curves that animate it.
     *
     * @param transform rest transform of the node.
     * @param curves    curves, empty if the prim is not animated.
     */
    record Animated(NodeTransform transform, List<Curve> curves) {

        /**
         * Copies the list of curves.
         */
        Animated {
            curves = List.copyOf(curves);
        }
    }

    /**
     * Default value of an operation.
     *
     * @param values numbers in the order of the file.
     * @param matrix matrix of the operation without inverting it.
     */
    private record Value(double[] values, double[] matrix) {
    }

    /**
     * Element of the order.
     *
     * @param text     element as it is in the order.
     * @param name     full name of the operation.
     * @param type     type of the operation.
     * @param inverted whether the operation is applied inverted.
     */
    private record Element(String text, String name, Type type, boolean inverted) {
    }
}
