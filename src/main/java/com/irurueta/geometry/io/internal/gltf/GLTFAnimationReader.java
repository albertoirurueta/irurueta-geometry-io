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
package com.irurueta.geometry.io.internal.gltf;

import com.irurueta.geometry.Transform4x4;
import com.irurueta.geometry.io.Animation;
import com.irurueta.geometry.io.AnimationChannel;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.NodeTransform;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import static com.irurueta.geometry.io.internal.gltf.GLTFFormat.*;

/**
 * Converts the node animations of a glTF 2.0 document into {@link Animation} instances that target the nodes of its
 * {@link GLTFScene.Hierarchy}.
 * <p>
 * The translation, rotation and scale of a node can be animated with the {@code STEP}, {@code LINEAR} and
 * {@code CUBICSPLINE} interpolations. Times are in seconds. Quaternions, which glTF stores as x, y, z, w, are given as
 * (a, b, c, d), scalar first. The tangents of {@code CUBICSPLINE} are derivatives per second.
 * <p>
 * Channels without a node, whose node is not reached by the scene, or with the path {@code weights} or
 * {@code pointer} are skipped, and their data is not read.
 * <p>
 * Keyframes are held in the heap. Instances are not thread safe.
 */
public final class GLTFAnimationReader {

    /**
     * Maximum length of the arrays that are created.
     */
    private static final int MAX_ARRAY_LENGTH = Integer.MAX_VALUE - 8;

    /**
     * Number of elements read at a time from an accessor.
     */
    private static final int BLOCK_SIZE = 4096;

    /**
     * Number of elements of the output of a sampler for each keyframe with {@code CUBICSPLINE} interpolation: the
     * incoming tangent, the value and the outgoing tangent.
     */
    private static final int CUBIC_ELEMENTS = 3;

    /**
     * Start of the messages about an accessor.
     */
    private static final String ACCESSOR = "The accessor ";

    /**
     * Document that describes the animations.
     */
    private final GLTFDocument document;

    /**
     * Opener of the accessors of the document.
     */
    private final GLTFAccessors accessors;

    /**
     * Scene that is animated and position of each node of the document in it.
     */
    private final GLTFScene.Hierarchy hierarchy;

    /**
     * Constructor.
     *
     * @param document  document that describes the animations.
     * @param buffers   source of the data of the buffers of the document.
     * @param hierarchy scene of the document and position of each of its nodes in it.
     * @throws IllegalArgumentException if an argument is null.
     */
    public GLTFAnimationReader(final GLTFDocument document, final GLTFBuffers buffers,
                               final GLTFScene.Hierarchy hierarchy) {
        if (document == null || buffers == null || hierarchy == null) {
            throw new IllegalArgumentException("document, buffers and hierarchy must not be null");
        }
        this.document = document;
        accessors = new GLTFAccessors(document, buffers);
        this.hierarchy = hierarchy;
    }

    /**
     * Reads the animations of the document. It moves the file accesses of the document and its buffers.
     *
     * @return one animation for each one of the document, in order and with its name, even if all its channels are
     * skipped.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if an animation is not valid: a path is not known, two channels animate the same
     *                               property of a node, the rest matrix of a node cannot be decomposed and one of its
     *                               properties has no channel, or the keyframes of a channel are not valid.
     */
    public List<Animation> read() throws IOException, GeometryDataException {
        final var result = new ArrayList<Animation>();
        final var animations = document.readAnimations();
        for (var i = 0; i < animations.size(); i++) {
            result.add(convert(animations.get(i), i));
        }
        return Collections.unmodifiableList(result);
    }

    /**
     * Gets the length of an array that holds the values of some elements.
     *
     * @param count      number of elements, not negative.
     * @param components number of values of each element.
     * @return length of the array.
     * @throws GeometryDataException if the values do not fit in an array.
     */
    static int arrayLength(final long count, final int components) throws GeometryDataException {
        if (count > MAX_ARRAY_LENGTH / components) {
            throw new GeometryDataException("Too many keyframes: " + count);
        }
        return (int) count * components;
    }

    /**
     * Converts an animation.
     *
     * @param animation animation of the document.
     * @param index     index of the animation.
     * @return animation of the scene.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the animation is not valid.
     */
    private Animation convert(final GLTFDocument.Animation animation, final int index)
            throws IOException, GeometryDataException {
        final var channels = new ArrayList<AnimationChannel>();
        final var animatedNodes = new LinkedHashMap<Integer, AnimatedNode>();
        // times of the input accessors that have been read, which channels often share
        final var times = new HashMap<Integer, double[]>();
        final var sceneNodes = hierarchy.sceneNodes();
        for (var i = 0; i < animation.channels().size(); i++) {
            final var channel = animation.channels().get(i);
            final var path = channel.path();
            if (channel.node() < 0 || PATH_WEIGHTS.equals(path) || PATH_POINTER.equals(path)
                    || sceneNodes[channel.node()] < 0) {
                continue;
            }
            final var owner = "animations[" + index + "].channels[" + i + "]";
            final var property = propertyOf(path, owner);
            final var node = sceneNodes[channel.node()];
            final var animated = animatedNodes.computeIfAbsent(node,
                    key -> new AnimatedNode(owner, EnumSet.noneOf(AnimationChannel.Property.class)));
            if (!animated.properties().add(property)) {
                throw new GeometryDataException(owner + ": another channel animates the " + path + " of node "
                        + channel.node());
            }
            try {
                channels.add(convert(animation.samplers().get(channel.sampler()), node, property, times));
            } catch (final GeometryDataException | IllegalArgumentException e) {
                throw new GeometryDataException(owner + ": " + e.getMessage(), e);
            }
        }
        checkRestTransforms(animatedNodes);
        return new Animation(animation.name(), channels);
    }

    /**
     * Reads the keyframes of a channel.
     *
     * @param sampler  sampler of the channel.
     * @param node     index of the node in the scene.
     * @param property animated property.
     * @param times    times already read, by the index of their accessor.
     * @return channel.
     * @throws IOException              if an I/O error occurs.
     * @throws GeometryDataException    if an accessor or the times are not valid.
     * @throws IllegalArgumentException if the model rejects the keyframes.
     */
    private AnimationChannel convert(final GLTFDocument.AnimationSampler sampler, final int node,
                                     final AnimationChannel.Property property, final Map<Integer, double[]> times)
            throws IOException, GeometryDataException {
        var input = times.get(sampler.input());
        if (input == null) {
            input = readTimes(sampler.input());
            times.put(sampler.input(), input);
        }
        final var cubic = INTERPOLATION_CUBICSPLINE.equals(sampler.interpolation());
        final var output = readValues(sampler.output(), property, input.length, cubic ? CUBIC_ELEMENTS : 1);
        if (cubic) {
            return AnimationChannel.cubicSpline(node, property, input, output[1], output[0], output[2]);
        }
        return INTERPOLATION_STEP.equals(sampler.interpolation())
                ? AnimationChannel.step(node, property, input, output[0])
                : AnimationChannel.linear(node, property, input, output[0]);
    }

    /**
     * Reads the times of the keyframes of a sampler.
     *
     * @param index index of the accessor.
     * @return times in seconds.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the accessor is not valid or the times are not finite, not negative and
     *                               strictly increasing.
     */
    private double[] readTimes(final int index) throws IOException, GeometryDataException {
        final var accessor = document.getAccessors().get(index);
        final var count = accessor.count();
        if (accessor.componentType() != COMPONENT_TYPE_FLOAT) {
            throw new GeometryDataException(ACCESSOR + index + " of times is not of floats");
        }
        if (count < 1) {
            throw new GeometryDataException(ACCESSOR + index + " of times is empty");
        }
        final var reader = accessors.open(index, TYPE_SCALAR, count);
        // without buffer view all the elements but the substituted ones are zero, so only one of them can be valid
        if (accessor.bufferView() < 0
                && count > (accessor.sparse() == null ? 0 : accessor.sparse().count()) + 1L) {
            throw new GeometryDataException(ACCESSOR + index + " of times does not increase");
        }

        final var result = new double[arrayLength(count, 1)];
        final var block = new float[Math.min(result.length, BLOCK_SIZE)];
        var previous = -1.0;
        for (var start = 0; start < result.length; start += block.length) {
            final var n = Math.min(block.length, result.length - start);
            reader.readFloats(start, n, block, 0);
            for (var i = 0; i < n; i++) {
                final double time = block[i];
                if (!(time >= 0.0 && time > previous && time < Double.POSITIVE_INFINITY)) {
                    throw new GeometryDataException(ACCESSOR + index
                            + " of times is not finite, not negative and strictly increasing");
                }
                result[start + i] = time;
                previous = time;
            }
        }
        return result;
    }

    /**
     * Reads the values of the keyframes of a sampler.
     *
     * @param index               index of the accessor.
     * @param property            animated property.
     * @param keyframes           number of keyframes.
     * @param elementsPerKeyframe number of elements of the accessor for each keyframe.
     * @return one array for each element of a keyframe, with the values of all the keyframes. Quaternions are (a, b,
     * c, d).
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the accessor is not valid.
     */
    private double[][] readValues(final int index, final AnimationChannel.Property property, final int keyframes,
                                  final int elementsPerKeyframe) throws IOException, GeometryDataException {
        final var rotation = property == AnimationChannel.Property.ROTATION;
        final var accessor = document.getAccessors().get(index);
        if (!isValidComponentType(accessor, rotation)) {
            throw new GeometryDataException(ACCESSOR + index + " has a component type that is not valid for "
                    + (rotation ? "rotations" : "translations and scales"));
        }
        final var elements = (long) keyframes * elementsPerKeyframe;
        final var reader = accessors.open(index, rotation ? TYPE_VEC4 : TYPE_VEC3, elements);

        final var components = property.getComponentCount();
        final var result = new double[elementsPerKeyframe][arrayLength(keyframes, components)];
        final var block = new float[(int) Math.min(elements, BLOCK_SIZE) * components];
        // glTF stores quaternions as x, y, z, w, and the scalar part goes first in the model
        final var shift = rotation ? 1 : 0;
        for (var start = 0L; start < elements; start += BLOCK_SIZE) {
            final var n = (int) Math.min(BLOCK_SIZE, elements - start);
            reader.readFloats(start, n, block, 0);
            for (var i = 0; i < n; i++) {
                final var element = start + i;
                final var target = result[(int) (element % elementsPerKeyframe)];
                final var offset = (int) (element / elementsPerKeyframe) * components;
                for (var c = 0; c < components; c++) {
                    target[offset + (c + shift) % components] = block[i * components + c];
                }
            }
        }
        return result;
    }

    /**
     * Checks that the nodes whose rest transform is needed have one that can be decomposed.
     *
     * @param animatedNodes animated properties of each node of the scene.
     * @throws GeometryDataException if a node does not have channels for all its properties and its rest matrix
     *                               cannot be decomposed.
     */
    private void checkRestTransforms(final Map<Integer, AnimatedNode> animatedNodes) throws GeometryDataException {
        final var matrix = new double[Transform4x4.MATRIX_LENGTH];
        final var translation = new double[AnimationChannel.Property.TRANSLATION.getComponentCount()];
        final var rotation = new double[AnimationChannel.Property.ROTATION.getComponentCount()];
        final var scale = new double[AnimationChannel.Property.SCALE.getComponentCount()];
        for (final var entry : animatedNodes.entrySet()) {
            final var transform = hierarchy.scene().getNode(entry.getKey()).getLocalTransform();
            final var animated = entry.getValue();
            if (transform.getType() == NodeTransform.Type.TRANSLATION_ROTATION_SCALE
                    || animated.properties().size() == AnimationChannel.Property.values().length) {
                continue;
            }
            transform.getMatrix(matrix, 0);
            if (!Transform4x4.decompose(matrix, 0, translation, 0, rotation, 0, scale, 0)) {
                throw new GeometryDataException(animated.owner() + ": the rest matrix of the node cannot be "
                        + "decomposed, so its translation, rotation and scale need a channel each");
            }
        }
    }

    /**
     * Gets the property that a path animates.
     *
     * @param path  path of the channel.
     * @param owner description of the channel.
     * @return property.
     * @throws GeometryDataException if the path is not known.
     */
    private static AnimationChannel.Property propertyOf(final String path, final String owner)
            throws GeometryDataException {
        return switch (path) {
            case KEY_TRANSLATION -> AnimationChannel.Property.TRANSLATION;
            case KEY_ROTATION -> AnimationChannel.Property.ROTATION;
            case KEY_SCALE -> AnimationChannel.Property.SCALE;
            default -> throw new GeometryDataException(owner + ": path " + path + " is not supported");
        };
    }

    /**
     * Indicates whether the values of an output accessor can have its component type: floats, or also normalised
     * bytes and shorts for rotations.
     *
     * @param accessor accessor.
     * @param rotation whether the values are rotations.
     * @return true if it is valid.
     */
    private static boolean isValidComponentType(final GLTFDocument.Accessor accessor, final boolean rotation) {
        return switch (accessor.componentType()) {
            case COMPONENT_TYPE_FLOAT -> true;
            case COMPONENT_TYPE_BYTE, COMPONENT_TYPE_UNSIGNED_BYTE, COMPONENT_TYPE_SHORT,
                    COMPONENT_TYPE_UNSIGNED_SHORT -> rotation && accessor.normalized();
            default -> false;
        };
    }

    /**
     * Properties of a node that have a channel.
     *
     * @param owner      description of the first channel of the node.
     * @param properties animated properties, which are added while the channels are converted.
     */
    private record AnimatedNode(String owner, Set<AnimationChannel.Property> properties) {
    }
}
