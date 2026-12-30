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

import java.util.Objects;

/**
 * What a channel of an animation changes: a property of a node, a material or a camera of a scene, all of its values or
 * only some consecutive ones.
 * <p>
 * A target is one of these:
 * <ul>
 * <li>A whole property ({@link #of(AnimationChannel.Property, int)}).</li>
 * <li>Some values of one operation of the local transform of a node
 * ({@link #ofOperation(int, int, int, int)}), whose property is {@link AnimationChannel.Property#OPERATION}.</li>
 * <li>Some values of a property of a material
 * ({@link #ofColor(AnimationChannel.Property, int, int, int)}).</li>
 * <li>Some consecutive morph weights of a node ({@link #ofMorphWeights(int, int, int)}). All of them are a whole
 * property.</li>
 * </ul>
 * <p>
 * Instances are immutable, hence they can be shared by several threads.
 */
public final class AnimationTarget {

    /**
     * Operation of a target that does not refer to an operation of a transform.
     */
    public static final int NO_OPERATION = -1;

    /**
     * Maximum number of values of an operation of a transform, which is that of a matrix.
     */
    private static final int MAX_OPERATION_VALUES = 16;

    /**
     * Animated property.
     */
    private final AnimationChannel.Property property;

    /**
     * Index of the node, material or camera.
     */
    private final int index;

    /**
     * Position of the operation in the transform of the node, or {@link #NO_OPERATION}.
     */
    private final int operation;

    /**
     * First animated value.
     */
    private final int firstComponent;

    /**
     * Number of animated values, or 0 for all the morph weights of a node.
     */
    private final int componentCount;

    /**
     * Constructor. Arguments must have been checked.
     *
     * @param property       animated property.
     * @param index          index of the node, material or camera.
     * @param operation      position of the operation, or {@link #NO_OPERATION}.
     * @param firstComponent first animated value.
     * @param componentCount number of animated values, or 0 for all the morph weights of a node.
     */
    private AnimationTarget(final AnimationChannel.Property property, final int index, final int operation,
                            final int firstComponent, final int componentCount) {
        this.property = property;
        this.index = index;
        this.operation = operation;
        this.firstComponent = firstComponent;
        this.componentCount = componentCount;
    }

    /**
     * Creates the target of all the values of a property.
     *
     * @param property animated property, other than {@link AnimationChannel.Property#OPERATION}.
     * @param index    index of the node, material or camera in the scene, according to the property, not negative.
     * @return the target.
     * @throws IllegalArgumentException if the index is negative, or the property is null or is an operation.
     */
    public static AnimationTarget of(final AnimationChannel.Property property, final int index) {
        checkIndex(index);
        checkProperty(property);
        if (property == AnimationChannel.Property.OPERATION) {
            throw new IllegalArgumentException("the target of an operation is created with ofOperation");
        }
        return new AnimationTarget(property, index, NO_OPERATION, 0, property.getComponentCount());
    }

    /**
     * Creates the target of some values of one operation of the local transform of a node.
     *
     * @param node           index of the node in the scene, not negative.
     * @param operation      position of the operation in {@link NodeTransform#getOperations()}, not negative.
     * @param firstComponent first animated value of the operation, not negative.
     * @param componentCount number of animated values, at least one. An operation has at most 16 values.
     * @return the target.
     * @throws IllegalArgumentException if the node or the operation is negative, or the range of values does not fit
     *                                  in an operation.
     */
    public static AnimationTarget ofOperation(final int node, final int operation, final int firstComponent,
                                              final int componentCount) {
        checkIndex(node);
        if (operation < 0) {
            throw new IllegalArgumentException("operation must not be negative: " + operation);
        }
        checkRange(firstComponent, componentCount, MAX_OPERATION_VALUES);
        return new AnimationTarget(AnimationChannel.Property.OPERATION, node, operation, firstComponent,
                componentCount);
    }

    /**
     * Creates the target of some values of a property of a material.
     *
     * @param property       a property of materials.
     * @param material       index of the material in the scene, not negative.
     * @param firstComponent first animated value of the property, not negative.
     * @param componentCount number of animated values, at least one.
     * @return the target.
     * @throws IllegalArgumentException if the material is negative, the property is null or is not of materials, or
     *                                  the range of values does not fit in the property.
     */
    public static AnimationTarget ofColor(final AnimationChannel.Property property, final int material,
                                          final int firstComponent, final int componentCount) {
        checkIndex(material);
        checkProperty(property);
        if (property.getTargetType() != AnimationChannel.TargetType.MATERIAL) {
            throw new IllegalArgumentException(property + " is not a property of materials");
        }
        checkRange(firstComponent, componentCount, property.getComponentCount());
        return new AnimationTarget(property, material, NO_OPERATION, firstComponent, componentCount);
    }

    /**
     * Creates the target of some consecutive morph weights of a node. All of them, however many there are, are the
     * target given by {@link #of(AnimationChannel.Property, int)} with
     * {@link AnimationChannel.Property#MORPH_WEIGHTS}, which is not equal to any target created by this method.
     *
     * @param node        index of the node in the scene, not negative.
     * @param firstWeight first animated weight, not negative.
     * @param weightCount number of animated weights, at least one. The sum of both ranges must not exceed
     *                    {@link Integer#MAX_VALUE}.
     * @return the target.
     * @throws IllegalArgumentException if the node or the first weight is negative, there are no weights, or the range
     *                                  is too large.
     */
    public static AnimationTarget ofMorphWeights(final int node, final int firstWeight, final int weightCount) {
        checkIndex(node);
        checkRange(firstWeight, weightCount, Integer.MAX_VALUE);
        return new AnimationTarget(AnimationChannel.Property.MORPH_WEIGHTS, node, NO_OPERATION, firstWeight,
                weightCount);
    }

    /**
     * Gets the animated property.
     *
     * @return animated property.
     */
    public AnimationChannel.Property getProperty() {
        return property;
    }

    /**
     * Gets the index of the node, material or camera, according to the property.
     *
     * @return index in the scene, among those of its type.
     */
    public int getIndex() {
        return index;
    }

    /**
     * Gets the position of the animated operation in {@link NodeTransform#getOperations()}.
     *
     * @return position of the operation, or {@link #NO_OPERATION} if the property is not
     * {@link AnimationChannel.Property#OPERATION}.
     */
    public int getOperation() {
        return operation;
    }

    /**
     * Gets the first animated value of the property or the operation. For morph weights it is the first animated
     * weight of the node.
     *
     * @return position of the first animated value, 0 for all the morph weights of a node.
     */
    public int getFirstComponent() {
        return firstComponent;
    }

    /**
     * Gets the number of animated values.
     *
     * @return number of animated values, or 0 for all the morph weights of a node, whose number depends on the
     * channel.
     */
    public int getComponentCount() {
        return componentCount;
    }

    /**
     * Creates the same target of another node, material or camera.
     *
     * @param newIndex index of the node, material or camera, not negative.
     * @return the target.
     * @throws IllegalArgumentException if the index is negative.
     */
    public AnimationTarget withIndex(final int newIndex) {
        checkIndex(newIndex);
        return new AnimationTarget(property, newIndex, operation, firstComponent, componentCount);
    }

    /**
     * Indicates whether an object is a target of the same values.
     *
     * @param other object to compare.
     * @return true if it is.
     */
    @Override
    public boolean equals(final Object other) {
        if (this == other) {
            return true;
        }
        return other instanceof AnimationTarget target && property == target.property && index == target.index
                && operation == target.operation && firstComponent == target.firstComponent
                && componentCount == target.componentCount;
    }

    /**
     * Gets the hash code of this target.
     *
     * @return hash code.
     */
    @Override
    public int hashCode() {
        return Objects.hash(property, index, operation, firstComponent, componentCount);
    }

    /**
     * Checks the index of a node, material or camera.
     *
     * @param index the index.
     * @throws IllegalArgumentException if it is negative.
     */
    private static void checkIndex(final int index) {
        if (index < 0) {
            throw new IllegalArgumentException("target must not be negative: " + index);
        }
    }

    /**
     * Checks that a property is given.
     *
     * @param property the property.
     * @throws IllegalArgumentException if it is null.
     */
    private static void checkProperty(final AnimationChannel.Property property) {
        if (property == null) {
            throw new IllegalArgumentException("property must not be null");
        }
    }

    /**
     * Checks a range of values.
     *
     * @param first first value.
     * @param count number of values.
     * @param total number of values that there are.
     * @throws IllegalArgumentException if the range is empty or does not fit.
     */
    private static void checkRange(final int first, final int count, final int total) {
        if (first < 0 || count < 1 || count > total - first) {
            throw new IllegalArgumentException("the range of " + count + " values from " + first
                    + " does not fit in " + total + " values");
        }
    }
}
