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
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import static com.irurueta.geometry.io.internal.gltf.GLTFFormat.*;

/**
 * Converts the animations of a glTF 2.0 document into {@link Animation} instances that target the nodes of its
 * {@link GLTFScene.Hierarchy}, and its materials and cameras, whose indices are those of the document.
 * <p>
 * The translation, rotation and scale of a node can be animated with the {@code STEP}, {@code LINEAR} and
 * {@code CUBICSPLINE} interpolations. Times are in seconds. Quaternions, which glTF stores as x, y, z, w, are given as
 * (a, b, c, d), scalar first. Angles are in radians. The tangents of {@code CUBICSPLINE} are derivatives per second.
 * <p>
 * The weights of the morph targets of a node (path {@code weights}) can also be animated with those interpolations, if
 * the node has morph targets in the given hierarchy. Their output accessor is {@code SCALAR} and has one element for
 * each keyframe and target (and three times as many with {@code CUBICSPLINE}, where each keyframe has all the incoming
 * tangents, then all the values and then all the outgoing tangents). It has floats or normalised bytes or shorts.
 * <p>
 * The channels with the path {@code pointer} of {@code KHR_animation_pointer} can animate those properties, the
 * visibility of a node, the base and emissive colours of a material and the values of a camera. Their node is ignored.
 * Their values can have integer components, normalised or not, except the visibility, which needs unsigned bytes (any
 * value but 0 is visible) and {@code STEP}. Emissive colours are multiplied by the emissive strength of the material.
 * <p>
 * Channels with the path of a node but without a node or whose node is not reached by the scene, channels with the path
 * {@code weights} of a node without morph targets, and channels with the path {@code pointer} that have no pointer or
 * whose pointer is not supported (such as those to the weights of a node or a mesh), are skipped, and their data is not
 * read.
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
     * Number of components of the values that are vectors of 3 components.
     */
    private static final int VECTOR_COMPONENTS = 3;

    /**
     * Start of the messages about an accessor.
     */
    private static final String ACCESSOR = "The accessor ";

    /**
     * Factor of the values of the channels of a node, which are used as they are in the file.
     */
    private static final double NO_FACTOR = 1.0;

    /**
     * Properties of the local transform of a node.
     */
    private static final Set<AnimationChannel.Property> TRANSFORM_PROPERTIES = Collections.unmodifiableSet(
            EnumSet.of(AnimationChannel.Property.TRANSLATION, AnimationChannel.Property.ROTATION,
                    AnimationChannel.Property.SCALE));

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
     *                               property of a target, the rest matrix of a node cannot be decomposed and one of the
     *                               properties of its transform has no channel, the keyframes of a channel are not
     *                               valid, or a pointer refers to a camera and the cameras are not valid.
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
        final var animatedProperties = new HashSet<AnimatedProperty>();
        final var animatedNodes = new LinkedHashMap<Integer, AnimatedNode>();
        // times of the input accessors that have been read, which channels often share
        final var times = new HashMap<Integer, double[]>();
        final var resolver = new GLTFPointerResolver(document, hierarchy);
        final var sceneNodes = hierarchy.sceneNodes();
        for (var i = 0; i < animation.channels().size(); i++) {
            final var channel = animation.channels().get(i);
            final var path = channel.path();
            final var pointer = PATH_POINTER.equals(path);
            final var owner = "animations[" + index + "].channels[" + i + "]";
            GLTFPointerResolver.Target target = null;
            if (pointer) {
                if (channel.pointer() != null) {
                    target = resolver.resolve(channel.pointer());
                }
            } else if (channel.node() >= 0 && sceneNodes[channel.node()] >= 0
                    && (!KEY_WEIGHTS.equals(path) || morphTargetCount(sceneNodes[channel.node()]) > 0)) {
                target = new GLTFPointerResolver.Target(propertyOf(path, owner), sceneNodes[channel.node()],
                        NO_FACTOR);
            }
            if (target == null) {
                continue;
            }

            final var property = target.property();
            if (!animatedProperties.add(new AnimatedProperty(property, target.index()))) {
                throw new GeometryDataException(owner + ": another channel animates "
                        + (pointer ? channel.pointer() : "the " + path + " of node " + channel.node()));
            }
            if (TRANSFORM_PROPERTIES.contains(property)) {
                animatedNodes.computeIfAbsent(target.index(),
                                key -> new AnimatedNode(owner, EnumSet.noneOf(AnimationChannel.Property.class)))
                        .properties().add(property);
            }
            try {
                channels.add(convert(animation.samplers().get(channel.sampler()), target, pointer, times));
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
     * @param sampler sampler of the channel.
     * @param target  target of the channel in the scene.
     * @param pointer whether the channel uses a pointer.
     * @param times   times already read, by the index of their accessor.
     * @return channel.
     * @throws IOException              if an I/O error occurs.
     * @throws GeometryDataException    if an accessor or the times are not valid.
     * @throws IllegalArgumentException if the model rejects the keyframes.
     */
    private AnimationChannel convert(final GLTFDocument.AnimationSampler sampler,
                                     final GLTFPointerResolver.Target target, final boolean pointer,
                                     final Map<Integer, double[]> times)
            throws IOException, GeometryDataException {
        var input = times.get(sampler.input());
        if (input == null) {
            input = readTimes(sampler.input());
            times.put(sampler.input(), input);
        }
        final var cubic = INTERPOLATION_CUBICSPLINE.equals(sampler.interpolation());
        final var output = readValues(sampler.output(), target, pointer, input.length,
                cubic ? CUBIC_ELEMENTS : 1);
        final var node = target.index();
        final var property = target.property();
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
     * @param target              target of the channel in the scene.
     * @param pointer             whether the channel uses a pointer.
     * @param keyframes           number of keyframes.
     * @param elementsPerKeyframe number of elements of the accessor for each keyframe.
     * @return one array for each element of a keyframe, with the values of all the keyframes multiplied by the factor
     * of the target. Quaternions are (a, b, c, d), visibilities are 0 or 1, and morph weights have one value for each
     * morph target of the node.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the accessor is not valid.
     */
    private double[][] readValues(final int index, final GLTFPointerResolver.Target target, final boolean pointer,
                                  final int keyframes, final int elementsPerKeyframe)
            throws IOException, GeometryDataException {
        final var property = target.property();
        final var rotation = property == AnimationChannel.Property.ROTATION;
        final var visibility = property == AnimationChannel.Property.VISIBILITY;
        final var weights = property == AnimationChannel.Property.MORPH_WEIGHTS;
        final var accessor = document.getAccessors().get(index);
        final var valid = pointer ? isValidPointerComponentType(accessor, visibility)
                : isValidComponentType(accessor, rotation || weights);
        if (!valid) {
            final String values;
            if (pointer) {
                values = visibility ? "visibility" : "pointers";
            } else if (weights) {
                values = "morph weights";
            } else {
                values = rotation ? "rotations" : "translations and scales";
            }
            throw new GeometryDataException(ACCESSOR + index + " has a component type that is not valid for "
                    + values);
        }
        final var components = weights ? morphTargetCount(target.index()) : property.getComponentCount();
        // each weight is an element of the accessor, whereas the other values are one element for each keyframe
        final var accessorComponents = weights ? 1 : components;
        final var length = arrayLength(keyframes, components);
        final var elements = (long) elementsPerKeyframe * (length / accessorComponents);
        final var reader = accessors.open(index, typeOf(accessorComponents), elements);

        final var result = new double[elementsPerKeyframe][length];
        final var block = new float[(int) Math.min(elements, BLOCK_SIZE) * accessorComponents];
        // glTF stores quaternions as x, y, z, w, and the scalar part goes first in the model
        final var shift = rotation ? 1 : 0;
        final var factor = target.factor();
        for (var start = 0L; start < elements; start += BLOCK_SIZE) {
            final var n = (int) Math.min(BLOCK_SIZE, elements - start);
            reader.readFloats(start, n, block, 0);
            for (var i = 0; i < n * accessorComponents; i++) {
                // position of the value among all those of the accessor
                final var position = start * accessorComponents + i;
                final var group = position / components;
                final var values = result[(int) (group % elementsPerKeyframe)];
                final var offset = (int) (group / elementsPerKeyframe) * components;
                final var value = block[i];
                final var converted = visibility && value != 0.0f ? 1.0 : value * factor;
                values[offset + (int) ((position + shift) % components)] = converted;
            }
        }
        return result;
    }

    /**
     * Gets the number of morph targets of a node.
     *
     * @param node index of the node in the scene.
     * @return number of morph targets, 0 if it has none.
     */
    private int morphTargetCount(final int node) {
        return hierarchy.scene().getNode(node).getMorphTargetCount();
    }

    /**
     * Checks that the nodes whose rest transform is needed have one that can be decomposed.
     *
     * @param animatedNodes animated properties of each node of the scene.
     * @throws GeometryDataException if a node does not have channels for its translation, rotation and scale and
     *                               its rest matrix cannot be decomposed.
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
                    || animated.properties().containsAll(TRANSFORM_PROPERTIES)) {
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
            case KEY_WEIGHTS -> AnimationChannel.Property.MORPH_WEIGHTS;
            default -> throw new GeometryDataException(owner + ": path " + path + " is not supported");
        };
    }

    /**
     * Indicates whether the values of an output accessor can have its component type: floats, or also normalised
     * bytes and shorts for rotations and morph weights.
     *
     * @param accessor          accessor.
     * @param normalizedAllowed whether the values are rotations or morph weights.
     * @return true if it is valid.
     */
    private static boolean isValidComponentType(final GLTFDocument.Accessor accessor,
                                                final boolean normalizedAllowed) {
        return switch (accessor.componentType()) {
            case COMPONENT_TYPE_FLOAT -> true;
            case COMPONENT_TYPE_BYTE, COMPONENT_TYPE_UNSIGNED_BYTE, COMPONENT_TYPE_SHORT,
                    COMPONENT_TYPE_UNSIGNED_SHORT -> normalizedAllowed && accessor.normalized();
            default -> false;
        };
    }

    /**
     * Gets the type of the accessors of values with some components.
     *
     * @param components number of components: 1, 3 or 4.
     * @return type of the accessor.
     */
    private static String typeOf(final int components) {
        return switch (components) {
            case 1 -> TYPE_SCALAR;
            case VECTOR_COMPONENTS -> TYPE_VEC3;
            default -> TYPE_VEC4;
        };
    }

    /**
     * Indicates whether the values of the output accessor of a pointer can have its component type: unsigned bytes for
     * the visibility, and floats or integers, normalised or not, for the others.
     *
     * @param accessor   accessor.
     * @param visibility whether the values are visibilities.
     * @return true if it is valid.
     */
    private static boolean isValidPointerComponentType(final GLTFDocument.Accessor accessor,
                                                       final boolean visibility) {
        if (visibility) {
            return accessor.componentType() == COMPONENT_TYPE_UNSIGNED_BYTE;
        }
        return switch (accessor.componentType()) {
            case COMPONENT_TYPE_FLOAT, COMPONENT_TYPE_BYTE, COMPONENT_TYPE_UNSIGNED_BYTE, COMPONENT_TYPE_SHORT,
                    COMPONENT_TYPE_UNSIGNED_SHORT, COMPONENT_TYPE_UNSIGNED_INT -> true;
            default -> false;
        };
    }

    /**
     * A property of a node, material or camera that has a channel.
     *
     * @param property animated property.
     * @param index    index of its target in the scene.
     */
    private record AnimatedProperty(AnimationChannel.Property property, int index) {
    }

    /**
     * Properties of the transform of a node that have a channel.
     *
     * @param owner      description of the first channel of the node.
     * @param properties animated properties of the transform, which are added while the channels are converted.
     */
    private record AnimatedNode(String owner, Set<AnimationChannel.Property> properties) {
    }
}
