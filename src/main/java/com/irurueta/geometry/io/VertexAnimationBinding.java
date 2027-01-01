/*
 * Copyright (C) 2027 Alberto Irurueta Carro (alberto@irurueta.com)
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

import java.util.Arrays;

/**
 * Link between the vertices of a {@link DataChunk} and a {@link VertexAnimation}. For each vertex of the chunk it has
 * the element of the frames of the positions and, if normals are animated, that of the frames of the normals. Vertices
 * that share an element move together.
 * <p>
 * Arrays are kept by reference, as in {@link MorphTarget}, and must not be changed.
 * <p>
 * If the animation is not in memory, the order in which the elements of the vertices have to be read is computed once,
 * which takes one more {@code int} per vertex for positions and another one for normals.
 */
public final class VertexAnimationBinding {

    /**
     * Number of bits of the position of an element in a sort key.
     */
    private static final int POSITION_BITS = 32;

    /**
     * The animation.
     */
    private final VertexAnimation animation;

    /**
     * Element of the positions of each vertex, or null.
     */
    private final int[] positionElements;

    /**
     * Element of the normals of each vertex, or null.
     */
    private final int[] normalElements;

    /**
     * Positions of {@link #positionElements} sorted by element, or null.
     */
    private final int[] positionOrder;

    /**
     * Positions of {@link #normalElements} sorted by element, or null.
     */
    private final int[] normalOrder;

    /**
     * Constructor.
     *
     * @param animation        animation of the vertices.
     * @param positionElements element of the positions of each vertex, kept by reference. It is null if, and only if,
     *                         the animation does not animate positions.
     * @param normalElements   element of the normals of each vertex, kept by reference. It is null if, and only if, the
     *                         animation does not animate normals.
     * @throws IllegalArgumentException if the animation is null, an array is missing or not expected, their lengths
     *                                  differ, or an element is out of the range of the animation.
     */
    public VertexAnimationBinding(final VertexAnimation animation, final int[] positionElements,
                                  final int[] normalElements) {
        if (animation == null) {
            throw new IllegalArgumentException("animation must not be null");
        }
        checkElements(positionElements, animation.getPositionFrameCount() > 0, animation.getPositionElementCount(),
                "positionElements");
        checkElements(normalElements, animation.getNormalFrameCount() > 0, animation.getNormalElementCount(),
                "normalElements");
        if (positionElements != null && normalElements != null && positionElements.length != normalElements.length) {
            throw new IllegalArgumentException("positionElements and normalElements must have the same length");
        }
        this.animation = animation;
        this.positionElements = positionElements;
        this.normalElements = normalElements;
        final var inMemory = animation.isInMemory();
        positionOrder = inMemory ? null : sortedOrder(positionElements);
        normalOrder = inMemory ? null : sortedOrder(normalElements);
    }

    /**
     * Gets the animation of the vertices.
     *
     * @return the animation.
     */
    public VertexAnimation getAnimation() {
        return animation;
    }

    /**
     * Gets the element of the positions of each vertex, without copying them.
     *
     * @return one element per vertex, or null if positions are not animated.
     */
    public int[] getPositionElements() {
        return positionElements;
    }

    /**
     * Gets the element of the normals of each vertex, without copying them.
     *
     * @return one element per vertex, or null if normals are not animated.
     */
    public int[] getNormalElements() {
        return normalElements;
    }

    /**
     * Gets the positions of {@link #getPositionElements()} sorted by element.
     *
     * @return the order, or null if positions are not animated or the animation is in memory.
     */
    int[] getPositionOrder() {
        return positionOrder;
    }

    /**
     * Gets the positions of {@link #getNormalElements()} sorted by element.
     *
     * @return the order, or null if normals are not animated or the animation is in memory.
     */
    int[] getNormalOrder() {
        return normalOrder;
    }

    /**
     * Checks the elements of the vertices.
     *
     * @param elements  elements, or null.
     * @param animated  whether the values of these elements are animated.
     * @param count     number of elements of each frame.
     * @param arrayName name of the array for the message.
     * @throws IllegalArgumentException if the array is missing or not expected, or an element is out of range.
     */
    private static void checkElements(final int[] elements, final boolean animated, final long count,
                                      final String arrayName) {
        if (animated == (elements == null)) {
            throw new IllegalArgumentException(arrayName + (animated ? " is required" : " must be null"));
        }
        if (elements != null && Arrays.stream(elements).anyMatch(element -> element < 0 || element >= count)) {
            throw new IllegalArgumentException(arrayName + " has elements out of range");
        }
    }

    /**
     * Computes the positions of some elements sorted by element. Keys of primitives are sorted, so that no object is
     * created for each vertex.
     *
     * @param elements non-negative elements, or null.
     * @return the order, or null if there are no elements.
     */
    private static int[] sortedOrder(final int[] elements) {
        if (elements == null) {
            return null;
        }
        final var keys = new long[elements.length];
        for (var i = 0; i < elements.length; i++) {
            keys[i] = (long) elements[i] << POSITION_BITS | i;
        }
        Arrays.sort(keys);
        final var order = new int[elements.length];
        for (var i = 0; i < order.length; i++) {
            // the low bits are the position, which is not negative
            order[i] = (int) keys[i];
        }
        return order;
    }
}
