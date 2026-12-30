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

import com.irurueta.geometry.io.Animation;
import com.irurueta.geometry.io.AnimationChannel;
import com.irurueta.geometry.io.AnimationTarget;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.TransformOperation;
import com.irurueta.geometry.io.internal.collada.COLLADAAnimationParser.AnimationNode;
import com.irurueta.geometry.io.internal.collada.COLLADAAnimationParser.Channel;
import com.irurueta.geometry.io.internal.collada.COLLADAAnimationParser.Clip;
import com.irurueta.geometry.io.internal.collada.COLLADAAnimationParser.Keyframes;
import com.irurueta.geometry.io.internal.collada.COLLADAModel.Camera;
import com.irurueta.geometry.io.internal.collada.COLLADAModel.CameraType;
import com.irurueta.geometry.io.internal.collada.COLLADAModel.Effect;
import com.irurueta.geometry.io.internal.collada.COLLADATargetResolver.CameraTarget;
import com.irurueta.geometry.io.internal.collada.COLLADATargetResolver.EffectTarget;
import com.irurueta.geometry.io.internal.collada.COLLADATargetResolver.MorphTarget;
import com.irurueta.geometry.io.internal.collada.COLLADATargetResolver.NodeTarget;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.IntStream;

/**
 * Turns the animations and clips of a COLLADA document into those of a {@link COLLADAHierarchy}.
 * <ul>
 *     <li>A channel of the document gives one channel of the scene for each copy of an animated node, for each
 *     material that uses an animated effect, for each node that has the weights of an animated morph controller, or
 *     for an animated camera. They share their keyframes.</li>
 *     <li>Channels whose target does not exist or is not part of the scene are skipped, as are those of values that
 *     have no effect: the alpha of colors, and the values of {@code transparent} that do not give the opacity.</li>
 *     <li>Angles are converted to radians, and whole matrices from rows to columns. The angle of a rotation whose
 *     axis cannot be normalised is ignored when it is animated on its own.</li>
 *     <li>There is an animation for each clip, with times shifted so that it starts at 0, and another one for the
 *     animations that no clip uses. Without clips there is a single animation. A document without any channel that
 *     can be used gives no animations.</li>
 * </ul>
 * Animations of properties that cannot be represented are rejected: both {@code transparency} and
 * {@code transparent}, or several members of a {@code transparent} color with {@code RGB_ZERO}; a field of view of a
 * camera that has both {@code xfov} and {@code yfov}; and the {@code aspect_ratio} of an orthographic camera, or of a
 * perspective one that has both fields of view.
 * <p>
 * Memory is bounded: the number of channels is limited, as is the total size of the keyframes of the channels that are
 * not shared, which grows when clips cut the same keyframes. Instances of this class are not thread safe.
 */
final class COLLADAAnimationBuilder {

    /**
     * Maximum number of channels of all the animations of a document.
     */
    static final int MAX_CHANNELS = 1_000_000;

    /**
     * Number of components of a color without alpha.
     */
    private static final int RGB_COMPONENTS = 3;

    /**
     * Index of the alpha of a color.
     */
    private static final int ALPHA = 3;

    /**
     * Number of rows and columns of a matrix.
     */
    private static final int MATRIX_SIZE = 4;

    /**
     * Number of values of a matrix.
     */
    private static final int MATRIX_VALUES = MATRIX_SIZE * MATRIX_SIZE;

    /**
     * Position of the angle among the values of an axis rotation.
     */
    private static final int ROTATION_ANGLE = 3;

    /**
     * Radians in a degree.
     */
    private static final double RADIANS_PER_DEGREE = Math.PI / 180.0;

    /**
     * Start of the messages that identify the animation.
     */
    private static final String ANIMATION_PREFIX = "animation ";

    /**
     * Start of the messages that identify the target.
     */
    private static final String TARGET_PREFIX = ": the target ";

    /**
     * Start of the messages that identify a clip.
     */
    private static final String CLIP_PREFIX = "clip ";

    /**
     * Parser of the animations.
     */
    private final COLLADAAnimationParser parser;

    /**
     * Document.
     */
    private final COLLADAModel model;

    /**
     * Hierarchy to which the animations are added.
     */
    private final COLLADAHierarchy hierarchy;

    /**
     * Maximum number of channels.
     */
    private final int maxChannels;

    /**
     * Resolver of targets.
     */
    private final COLLADATargetResolver resolver;

    /**
     * Curves of the keyframes, before transforming them.
     */
    private final Map<Keyframes, COLLADACurveBuilder.Curve> curves = new HashMap<>();

    /**
     * Channels that have been created, which other targets can share.
     */
    private final Map<ChannelKey, AnimationChannel> channels = new HashMap<>();

    /**
     * Number of values of the keyframes of the curves.
     */
    private long curveValues;

    /**
     * Number of values of the keyframes of the created channels.
     */
    private long channelValues;

    /**
     * Number of channels of all the animations.
     */
    private int channelCount;

    /**
     * Constructor.
     *
     * @param parser      parser of the animations.
     * @param model       document.
     * @param hierarchy   hierarchy of the document.
     * @param maxChannels maximum number of channels.
     */
    private COLLADAAnimationBuilder(final COLLADAAnimationParser parser, final COLLADAModel model,
                                    final COLLADAHierarchy hierarchy, final int maxChannels) {
        this.parser = parser;
        this.model = model;
        this.hierarchy = hierarchy;
        this.maxChannels = maxChannels;
        resolver = new COLLADATargetResolver(model);
    }

    /**
     * Adds the animations of a document to the scene of its hierarchy.
     *
     * @param parser    parser that has read the whole document.
     * @param model     document, read with animated reading enabled.
     * @param hierarchy hierarchy of the document.
     * @throws GeometryDataException if keyframes are wrong or use an unsupported interpolation, a value is animated
     *                               twice in an animation or in a way that cannot be represented, a clip is wrong, or
     *                               there are too many channels or keyframes.
     */
    static void build(final COLLADAAnimationParser parser, final COLLADAModel model,
                      final COLLADAHierarchy hierarchy) throws GeometryDataException {
        build(parser, model, hierarchy, MAX_CHANNELS);
    }

    /**
     * Adds the animations of a document to the scene of its hierarchy, with a limit of channels.
     *
     * @param parser      parser that has read the whole document.
     * @param model       document, read with animated reading enabled.
     * @param hierarchy   hierarchy of the document.
     * @param maxChannels maximum number of channels of all the animations.
     * @throws GeometryDataException if the animations cannot be built.
     */
    static void build(final COLLADAAnimationParser parser, final COLLADAModel model,
                      final COLLADAHierarchy hierarchy, final int maxChannels) throws GeometryDataException {
        new COLLADAAnimationBuilder(parser, model, hierarchy, maxChannels).addAnimations();
    }

    /**
     * Adds the animations.
     *
     * @throws GeometryDataException if they cannot be built.
     */
    private void addAnimations() throws GeometryDataException {
        final var entries = new IdentityHashMap<AnimationNode, Entry>();
        final var roots = new ArrayList<Entry>();
        for (final var animation : parser.getAnimations()) {
            final var entry = entryOf(animation, entries);
            if (entry != null) {
                roots.add(entry);
            }
        }

        final var used = Collections.<Entry>newSetFromMap(new IdentityHashMap<>());
        final var clips = parser.getClips();
        for (final var clip : clips) {
            addClip(clip, entries, used, !roots.isEmpty());
        }

        final var remaining = new ArrayList<Template>();
        for (final var root : roots) {
            collect(root, used, remaining);
        }
        if (!remaining.isEmpty()) {
            final var content = new Content();
            for (final var template : remaining) {
                content.add(template, Double.NaN, Double.NaN);
            }
            hierarchy.getSceneBuilder().addAnimation(new Animation(null, content.result));
        }
    }

    /**
     * Adds the animation of a clip.
     *
     * @param clip     clip.
     * @param entries  entries of the animations.
     * @param used     entries that are used by a clip, to which those of this one are added.
     * @param animated whether the document has any channel that can be used.
     * @throws GeometryDataException if the clip is wrong or its animation cannot be built.
     */
    private void addClip(final Clip clip, final Map<AnimationNode, Entry> entries, final Set<Entry> used,
                         final boolean animated) throws GeometryDataException {
        final var start = clip.start();
        var end = clip.end();
        if (end < start) {
            throw new GeometryDataException(CLIP_PREFIX + clip.name() + ": end " + end + " is lower than start "
                    + start);
        }

        final var templates = new ArrayList<Template>();
        final var visited = Collections.<Entry>newSetFromMap(new IdentityHashMap<>());
        for (final var id : clip.animations()) {
            final var entry = entries.get(parser.getAnimation(id));
            if (entry != null) {
                collect(entry, visited, templates);
            }
        }
        used.addAll(visited);
        if (!animated) {
            return;
        }

        if (Double.isNaN(end)) {
            end = start;
            for (final var template : templates) {
                end = Math.max(end, template.curve().getLastTime());
            }
        }
        final var duration = end - start;
        if (!Double.isFinite(duration)) {
            throw new GeometryDataException(CLIP_PREFIX + clip.name() + ": its duration is not finite");
        }
        final var content = new Content();
        for (final var template : templates) {
            content.add(template, start, end);
        }
        hierarchy.getSceneBuilder().addAnimation(new Animation(clip.name(), content.result, duration));
    }

    /**
     * Resolves the channels of an animation and of those that it contains.
     *
     * @param animation animation.
     * @param entries   entries of the animations, to which those of this one are added.
     * @return entry, or null if neither the animation nor those that it contains have a channel that can be used.
     * @throws GeometryDataException if keyframes are wrong or cannot be represented.
     */
    private Entry entryOf(final AnimationNode animation, final Map<AnimationNode, Entry> entries)
            throws GeometryDataException {
        final var templates = new ArrayList<Template>();
        for (final var channel : animation.channels()) {
            addTemplates(channel, templates);
        }
        final var children = new ArrayList<Entry>();
        for (final var child : animation.animations()) {
            final var entry = entryOf(child, entries);
            if (entry != null) {
                children.add(entry);
            }
        }
        if (templates.isEmpty() && children.isEmpty()) {
            return null;
        }
        // chains of animations without channels are skipped, so that walking costs what the channels do
        final var result = templates.isEmpty() && children.size() == 1
                ? children.getFirst() : new Entry(templates, children);
        entries.put(animation, result);
        return result;
    }

    /**
     * Adds what a channel of the document animates.
     *
     * @param channel   channel.
     * @param templates templates to which those of the channel are added.
     * @throws GeometryDataException if keyframes are wrong or cannot be represented.
     */
    private void addTemplates(final Channel channel, final List<Template> templates) throws GeometryDataException {
        final var target = resolver.resolve(channel.target()).orElse(null);
        if (target instanceof NodeTarget node) {
            addNodeTemplate(channel, node, templates);
        } else if (target instanceof EffectTarget effect) {
            addEffectTemplates(channel, effect, templates);
        } else if (target instanceof CameraTarget camera) {
            addCameraTemplates(channel, camera, templates);
        } else if (target instanceof MorphTarget morph) {
            addMorphTemplate(channel, morph, templates);
        }
    }

    /**
     * Adds the animation of values of an operation of a node.
     *
     * @param channel   channel.
     * @param target    animated values.
     * @param templates templates.
     * @throws GeometryDataException if keyframes are wrong.
     */
    private void addNodeTemplate(final Channel channel, final NodeTarget target, final List<Template> templates)
            throws GeometryDataException {
        final var node = target.node();
        final var copies = hierarchy.getNodeCopies(node.id());
        if (copies.isEmpty()) {
            return;
        }
        final var type = node.operations().get(target.operation()).getType();
        final var first = target.first();
        final var count = target.count();
        final var angle = switch (type) {
            case AXIS_ROTATION -> ROTATION_ANGLE - first;
            case SKEW -> -first;
            default -> -1;
        };
        // an angle without an axis does nothing
        if (count == 1 && angle == 0 && node.nullRotations().containsKey(target.operation())) {
            return;
        }

        final var curve = curve(channel, count);
        List<Integer> order = null;
        List<Double> factors = null;
        if (type == TransformOperation.Type.MATRIX && count == MATRIX_VALUES) {
            // the document writes matrices by rows
            order = IntStream.range(0, MATRIX_VALUES)
                    .mapToObj(i -> i % MATRIX_SIZE * MATRIX_SIZE + i / MATRIX_SIZE)
                    .toList();
        }
        if (angle >= 0 && angle < count) {
            factors = IntStream.range(0, count)
                    .mapToObj(i -> i == angle ? RADIANS_PER_DEGREE : 1.0)
                    .toList();
        }
        final var base = AnimationTarget.ofOperation(copies.getFirst(), target.operation(), first, count);
        templates.add(new Template(channel, curve, new Transform(order, factors, null), base, copies));
    }

    /**
     * Adds the animation of weights of a morph controller, for the nodes that have them.
     *
     * @param channel   channel.
     * @param target    animated weights.
     * @param templates templates.
     * @throws GeometryDataException if keyframes are wrong.
     */
    private void addMorphTemplate(final Channel channel, final MorphTarget target, final List<Template> templates)
            throws GeometryDataException {
        final var nodes = hierarchy.getMorphNodes(target.controller());
        if (nodes.isEmpty()) {
            return;
        }
        final var curve = curve(channel, target.count());
        final var base = AnimationTarget.ofMorphWeights(nodes.getFirst(), target.first(), target.count());
        templates.add(new Template(channel, curve, new Transform(null, null, null), base, nodes));
    }

    /**
     * Adds the animation of values of an effect, for the materials that use it.
     *
     * @param channel   channel.
     * @param target    animated values.
     * @param templates templates.
     * @throws GeometryDataException if keyframes are wrong or cannot be represented.
     */
    private void addEffectTemplates(final Channel channel, final EffectTarget target, final List<Template> templates)
            throws GeometryDataException {
        final var materials = hierarchy.getEffectMaterials(target.effect());
        if (materials.isEmpty()) {
            return;
        }
        final var effect = model.getEffects().get(target.effect());
        for (final var name : target.properties()) {
            switch (name) {
                case COLLADAModel.TRANSPARENCY -> addTransparencyTemplate(channel, target, effect, materials,
                        templates);
                case COLLADAModel.TRANSPARENT -> addTransparentTemplate(channel, target, effect, materials, templates);
                default -> addColorTemplate(channel, target, effect, name, materials, templates);
            }
        }
    }

    /**
     * Adds the animation of a color of materials. The alpha is ignored.
     *
     * @param channel   channel.
     * @param target    animated values.
     * @param effect    effect.
     * @param name      name of the shading property.
     * @param materials materials that use the effect.
     * @param templates templates.
     * @throws GeometryDataException if keyframes are wrong.
     */
    private void addColorTemplate(final Channel channel, final EffectTarget target, final Effect effect,
                                  final String name, final List<Integer> materials, final List<Template> templates)
            throws GeometryDataException {
        final var first = target.first();
        final var kept = Math.min(target.count(), RGB_COMPONENTS - first);
        if (COLLADAMaterialBuilder.colorOf(effect, name) == null || kept <= 0) {
            return;
        }
        final var property = switch (name) {
            case COLLADAModel.AMBIENT -> AnimationChannel.Property.AMBIENT_COLOR;
            case COLLADAModel.DIFFUSE -> AnimationChannel.Property.DIFFUSE_COLOR;
            case COLLADAModel.SPECULAR -> AnimationChannel.Property.SPECULAR_COLOR;
            default -> AnimationChannel.Property.EMISSIVE_COLOR;
        };
        final var curve = curve(channel, target.count());
        final var order = kept == target.count() ? null : IntStream.range(0, kept).boxed().toList();
        final var base = AnimationTarget.ofColor(property, materials.getFirst(), first, kept);
        templates.add(new Template(channel, curve, new Transform(order, null, null), base, materials));
    }

    /**
     * Adds the animation of the opacity that the amount of transparency gives.
     *
     * @param channel   channel.
     * @param target    animated values.
     * @param effect    effect.
     * @param materials materials that use the effect.
     * @param templates templates.
     * @throws GeometryDataException if keyframes are wrong.
     */
    private void addTransparencyTemplate(final Channel channel, final EffectTarget target, final Effect effect,
                                         final List<Integer> materials, final List<Template> templates)
            throws GeometryDataException {
        if (COLLADAMaterialBuilder.floatOf(effect, COLLADAModel.TRANSPARENCY) == null) {
            return;
        }
        final var color = COLLADAMaterialBuilder.colorOf(effect, COLLADAModel.TRANSPARENT);
        final double factor;
        final double offset;
        if (COLLADAMaterialBuilder.RGB_ZERO.equals(effect.opaque())) {
            factor = color == null ? 0.0 : -COLLADAMaterialBuilder.luminance(color);
            offset = 1.0;
        } else {
            factor = color == null ? 1.0 : color[ALPHA];
            offset = 0.0;
        }
        addOpacityTemplate(channel, curve(channel, target.count()),
                new Transform(null, List.of(factor), List.of(offset)), materials, templates);
    }

    /**
     * Adds the animation of the opacity that the transparent color gives, if the animated values are used by it.
     *
     * @param channel   channel.
     * @param target    animated values.
     * @param effect    effect.
     * @param materials materials that use the effect.
     * @param templates templates.
     * @throws GeometryDataException if keyframes are wrong or cannot be represented.
     */
    private void addTransparentTemplate(final Channel channel, final EffectTarget target, final Effect effect,
                                        final List<Integer> materials, final List<Template> templates)
            throws GeometryDataException {
        final var color = COLLADAMaterialBuilder.colorOf(effect, COLLADAModel.TRANSPARENT);
        if (color == null) {
            return;
        }
        final var transparency = COLLADAMaterialBuilder.floatOf(effect, COLLADAModel.TRANSPARENCY);
        final var amount = transparency != null ? transparency.doubleValue() : 1.0;
        final var first = target.first();
        final var count = target.count();
        final List<Integer> order;
        final double factor;
        final double offset;
        if (COLLADAMaterialBuilder.RGB_ZERO.equals(effect.opaque())) {
            if (first >= RGB_COMPONENTS) {
                return;
            }
            if (count > 1) {
                throw new GeometryDataException(ANIMATION_PREFIX + channel.animation() + TARGET_PREFIX
                        + channel.target() + " animates several members of a transparent color with RGB_ZERO, which "
                        + "cannot be represented");
            }
            final var weights = new float[RGB_COMPONENTS];
            weights[first] = 1.0f;
            final var others = color.clone();
            others[first] = 0.0f;
            order = null;
            factor = -amount * COLLADAMaterialBuilder.luminance(weights);
            offset = 1.0 - amount * COLLADAMaterialBuilder.luminance(others);
        } else {
            if (first + count <= ALPHA) {
                return;
            }
            order = count == 1 ? null : List.of(ALPHA - first);
            factor = amount;
            offset = 0.0;
        }
        addOpacityTemplate(channel, curve(channel, count),
                new Transform(order, List.of(factor), List.of(offset)), materials, templates);
    }

    /**
     * Adds an animation of the opacity of materials.
     *
     * @param channel   channel.
     * @param curve     curve of its keyframes.
     * @param transform transformation that gives the opacity.
     * @param materials materials.
     * @param templates templates.
     */
    private static void addOpacityTemplate(final Channel channel, final COLLADACurveBuilder.Curve curve,
                                           final Transform transform, final List<Integer> materials,
                                           final List<Template> templates) {
        final var base = AnimationTarget.of(AnimationChannel.Property.OPACITY, materials.getFirst());
        templates.add(new Template(channel, curve, transform, base, materials));
    }

    /**
     * Adds the animation of a value of a camera.
     *
     * @param channel   channel.
     * @param target    animated value.
     * @param templates templates.
     * @throws GeometryDataException if keyframes are wrong or cannot be represented.
     */
    private void addCameraTemplates(final Channel channel, final CameraTarget target, final List<Template> templates)
            throws GeometryDataException {
        final var index = hierarchy.getCameraIndex(target.camera());
        if (index == COLLADAHierarchy.NO_CAMERA) {
            return;
        }
        final var camera = model.getCameras().get(target.camera());
        final var element = target.element();
        final var perspective = camera.type() == CameraType.PERSPECTIVE;
        // a value of the other projection is not used by the camera
        if (perspective ? Camera.XMAG.equals(element) || Camera.YMAG.equals(element)
                : Camera.XFOV.equals(element) || Camera.YFOV.equals(element)) {
            return;
        }
        final var values = camera.values();
        final var bothFields = values.containsKey(Camera.XFOV) && values.containsKey(Camera.YFOV);
        final var fieldOfView = Camera.XFOV.equals(element) || Camera.YFOV.equals(element);
        final var aspectRatio = Camera.ASPECT_RATIO.equals(element);
        if (perspective ? bothFields && (fieldOfView || aspectRatio) : aspectRatio) {
            throw new GeometryDataException(ANIMATION_PREFIX + channel.animation() + TARGET_PREFIX + channel.target()
                    + " animates the " + element + " of a camera, which cannot be represented");
        }

        final var curve = curve(channel, 1);
        switch (element) {
            case Camera.XFOV -> addCameraTemplate(channel, curve, AnimationChannel.Property.HORIZONTAL_FIELD_OF_VIEW,
                    index, RADIANS_PER_DEGREE, templates);
            case Camera.YFOV -> addCameraTemplate(channel, curve, AnimationChannel.Property.VERTICAL_FIELD_OF_VIEW,
                    index, RADIANS_PER_DEGREE, templates);
            case Camera.ASPECT_RATIO -> addCameraTemplate(channel, curve, AnimationChannel.Property.ASPECT_RATIO,
                    index, 1.0, templates);
            case Camera.ZNEAR -> addCameraTemplate(channel, curve, AnimationChannel.Property.NEAR, index, 1.0,
                    templates);
            case Camera.ZFAR -> addCameraTemplate(channel, curve, AnimationChannel.Property.FAR, index, 1.0,
                    templates);
            default -> addMagnificationTemplates(channel, curve, camera, element, index, templates);
        }
    }

    /**
     * Adds the animation of a magnification of an orthographic camera. One that gives the other half extent animates
     * both.
     *
     * @param channel   channel.
     * @param curve     curve of its keyframes.
     * @param camera    camera.
     * @param element   {@link Camera#XMAG} or {@link Camera#YMAG}.
     * @param index     index of the camera in the scene.
     * @param templates templates.
     */
    private static void addMagnificationTemplates(final Channel channel, final COLLADACurveBuilder.Curve curve,
                                                  final Camera camera, final String element, final int index,
                                                  final List<Template> templates) {
        final var horizontal = Camera.XMAG.equals(element);
        final var values = camera.values();
        // the aspect ratio has been checked when the camera was added to the scene
        final var aspectRatio = values.containsKey(Camera.ASPECT_RATIO)
                ? values.get(Camera.ASPECT_RATIO).value() : 1.0;
        final var property = horizontal ? AnimationChannel.Property.HALF_WIDTH : AnimationChannel.Property.HALF_HEIGHT;
        addCameraTemplate(channel, curve, property, index, 1.0, templates);
        if (!values.containsKey(horizontal ? Camera.YMAG : Camera.XMAG)) {
            final var other = horizontal ? AnimationChannel.Property.HALF_HEIGHT
                    : AnimationChannel.Property.HALF_WIDTH;
            addCameraTemplate(channel, curve, other, index, horizontal ? 1.0 / aspectRatio : aspectRatio, templates);
        }
    }

    /**
     * Adds an animation of a property of a camera.
     *
     * @param channel   channel.
     * @param curve     curve of its keyframes.
     * @param property  property.
     * @param index     index of the camera in the scene.
     * @param factor    factor that converts the values of the document.
     * @param templates templates.
     */
    private static void addCameraTemplate(final Channel channel, final COLLADACurveBuilder.Curve curve,
                                          final AnimationChannel.Property property, final int index,
                                          final double factor, final List<Template> templates) {
        final var factors = factor == 1.0 ? null : List.of(factor);
        templates.add(new Template(channel, curve, new Transform(null, factors, null),
                AnimationTarget.of(property, index), List.of(index)));
    }

    /**
     * Gets the curve of the keyframes of a channel.
     *
     * @param channel channel.
     * @param count   number of values that the target has.
     * @return curve, which is shared by channels with equal samplers.
     * @throws GeometryDataException if keyframes are wrong or have another number of values.
     */
    private COLLADACurveBuilder.Curve curve(final Channel channel, final int count) throws GeometryDataException {
        final var keyframes = parser.getKeyframes(channel);
        var result = curves.get(keyframes);
        if (result == null) {
            result = COLLADACurveBuilder.build(channel.animation(), keyframes.times(), keyframes.outputs(),
                    keyframes.stride(), keyframes.interpolations(), keyframes.inTangents(), keyframes.outTangents());
            curves.put(keyframes, result);
            curveValues += (long) keyframes.times().length + keyframes.outputs().length;
        }
        if (result.getComponentCount() != count) {
            throw new GeometryDataException(ANIMATION_PREFIX + channel.animation() + TARGET_PREFIX + channel.target()
                    + " needs " + count + " values per keyframe, not " + result.getComponentCount());
        }
        return result;
    }

    /**
     * Collects the templates of an animation and of those that it contains, skipping the animations already visited.
     *
     * @param entry     animation.
     * @param visited   animations already visited.
     * @param templates templates.
     */
    private static void collect(final Entry entry, final Set<Entry> visited, final List<Template> templates) {
        if (visited.add(entry)) {
            templates.addAll(entry.templates);
        }
        for (final var child : entry.children) {
            collect(child, visited, templates);
        }
    }

    /**
     * An animation that has channels that can be used, or that contains some. Instances are compared by identity.
     */
    private static final class Entry {

        /**
         * What its own channels animate.
         */
        private final List<Template> templates;

        /**
         * Animations that it contains.
         */
        private final List<Entry> children;

        /**
         * Constructor.
         *
         * @param templates what its channels animate.
         * @param children  animations that it contains.
         */
        private Entry(final List<Template> templates, final List<Entry> children) {
            this.templates = templates;
            this.children = children;
        }
    }

    /**
     * What a channel of the document animates.
     *
     * @param source    channel of the document.
     * @param curve     curve of its keyframes.
     * @param transform transformation of the curve.
     * @param target    animated values of the first element.
     * @param indices   indices of the animated elements of the scene, which is not copied.
     */
    private record Template(Channel source, COLLADACurveBuilder.Curve curve, Transform transform,
                            AnimationTarget target, List<Integer> indices) {
    }

    /**
     * Transformation of the values of a curve.
     *
     * @param order   positions of the values that are kept, or null for all of them.
     * @param factors one factor for each kept value, or null for 1.
     * @param offsets one offset for each kept value, or null for 0.
     */
    private record Transform(List<Integer> order, List<Double> factors, List<Double> offsets) {

        /**
         * Applies this transformation.
         *
         * @param curve curve.
         * @return transformed curve.
         */
        private COLLADACurveBuilder.Curve apply(final COLLADACurveBuilder.Curve curve) {
            final var result = order == null
                    ? curve : curve.reorder(order.stream().mapToInt(Integer::intValue).toArray());
            if (factors == null) {
                return result;
            }
            final var scales = factors.stream().mapToDouble(Double::doubleValue).toArray();
            return offsets == null ? result.scale(scales)
                    : result.map(scales, offsets.stream().mapToDouble(Double::doubleValue).toArray());
        }
    }

    /**
     * What makes channels have the same keyframes.
     *
     * @param curve     curve, before transforming it.
     * @param transform transformation.
     * @param start     start of the range of a clip, or NaN.
     * @param end       end of the range of a clip, or NaN.
     */
    private record ChannelKey(COLLADACurveBuilder.Curve curve, Transform transform, double start, double end) {
    }

    /**
     * Element and operation whose values are animated.
     *
     * @param property  property.
     * @param index     index of the element.
     * @param operation position of the operation, or {@link AnimationTarget#NO_OPERATION}.
     */
    private record Animated(AnimationChannel.Property property, int index, int operation) {
    }

    /**
     * Channels of an animation of the scene that is being built.
     */
    private final class Content {

        /**
         * Channels.
         */
        private final List<AnimationChannel> result = new ArrayList<>();

        /**
         * Ranges of the animated values of each element or operation, which do not overlap: the end of each one,
         * excluded, by its first value. A node can have any number of morph weights.
         */
        private final Map<Animated, NavigableMap<Integer, Integer>> animated = new HashMap<>();

        /**
         * Adds the channels of a template.
         *
         * @param template template.
         * @param start    start of the range of a clip, or NaN without clip.
         * @param end      end of the range of a clip, or NaN without clip.
         * @throws GeometryDataException if there are too many channels or keyframes, or a value is already animated.
         */
        private void add(final Template template, final double start, final double end)
                throws GeometryDataException {
            if (template.indices().size() > maxChannels - channelCount) {
                throw new GeometryDataException("There are more than " + maxChannels + " channels of animations");
            }
            channelCount += template.indices().size();

            final var target = template.target();
            final var first = target.getFirstComponent();
            final var last = first + target.getComponentCount();
            final var key = new ChannelKey(template.curve(), template.transform(), start, end);
            var channel = channels.get(key);
            for (final var index : template.indices()) {
                final var indexed = target.withIndex(index);
                final var element = new Animated(indexed.getProperty(), index, indexed.getOperation());
                final var ranges = animated.computeIfAbsent(element, ignored -> new TreeMap<>());
                // ranges do not overlap, so the one that starts last before the end of this one also ends last
                final var previous = ranges.lowerEntry(last);
                if (previous != null && previous.getValue() > first) {
                    throw new GeometryDataException(ANIMATION_PREFIX + template.source().animation() + TARGET_PREFIX
                            + template.source().target() + " is animated by more than one channel");
                }
                ranges.put(first, last);

                if (channel == null) {
                    channel = create(template, indexed, start, end);
                    channels.put(key, channel);
                }
                result.add(channel.getTarget().equals(indexed) ? channel : channel.withTarget(indexed));
            }
        }

        /**
         * Creates a channel.
         *
         * @param template template.
         * @param target   what the channel animates.
         * @param start    start of the range of a clip, or NaN without clip.
         * @param end      end of the range of a clip, or NaN without clip.
         * @return channel.
         * @throws GeometryDataException if the keyframes are not valid, or those of all channels are too large.
         */
        private AnimationChannel create(final Template template, final AnimationTarget target, final double start,
                                        final double end) throws GeometryDataException {
            var curve = template.transform().apply(template.curve());
            if (!Double.isNaN(start)) {
                curve = curve.clip(start, end);
            }
            final var channel = curve.toChannel(target);
            channelValues += (long) channel.getKeyframeCount() * (channel.getComponentCount() + 1);
            if (channelValues > COLLADAAnimationParser.MIN_KEYFRAME_VALUES
                    + COLLADAAnimationParser.KEYFRAME_VALUES_FACTOR * curveValues) {
                throw new GeometryDataException("Keyframes of all channels are too large for the document");
            }
            return channel;
        }
    }
}
