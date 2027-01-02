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

import com.irurueta.geometry.Transform4x4;
import com.irurueta.geometry.io.Animation;
import com.irurueta.geometry.io.AnimationChannel;
import com.irurueta.geometry.io.AnimationTarget;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.Material;
import com.irurueta.geometry.io.NodeTransform;
import com.irurueta.geometry.io.Scene;
import com.irurueta.geometry.io.SceneSkin;
import com.irurueta.geometry.io.VertexAnimation;
import com.irurueta.geometry.io.VertexFrames;
import com.irurueta.geometry.io.internal.core.ChunkStaging;
import com.irurueta.geometry.io.internal.core.HeapVertexFrames;
import com.irurueta.geometry.io.internal.core.StagedDeformation;
import com.irurueta.geometry.io.internal.core.StagedVertexFrames;
import com.irurueta.geometry.io.internal.core.VertexFrameStore;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.DoubleStream;

/**
 * Builds the {@link Scene} of a layer that {@link USDASceneReader} read with animation, and keeps it in its
 * {@link USDAModel} together with how each primitive belongs to it.
 * <p>
 * Each {@code Xform}, {@code Scope}, {@code SkelRoot}, {@code Skeleton}, {@code Camera}, geometry and typeless prim
 * gives a node. A prim that resets the transform stack gives a root node, which has the visibility of its ancestors
 * folded into its own. Everything that is animated goes into a single {@link Animation}, whose duration is that of the
 * layer; a layer without anything animated has none.
 * <p>
 * The joints of each {@code Skeleton} are nodes, children of its node, which its {@code SkelAnimation} animates. A
 * geometry prim inside a {@code SkelRoot} is skinned if it has joint influences and is bound to a skeleton, and it has
 * the morph targets of its blend shapes. Outside a {@code SkelRoot} it is rigid. The influences and offsets are staged
 * in temporary files.
 * <p>
 * A geometry prim with time samples of its points or normals has a {@link VertexAnimation}, named as its node. The
 * animations are held in the heap, in the order of the layer, while the sum of their sizes (12 bytes for each element
 * of each frame) fits in a limit and each of their frames fits in an array. The others are read from the file of the
 * frames through a cache, which is deleted when the scene is closed. A layer whose only animations are those of
 * vertices has an {@link Animation} without channels, which gives its duration.
 */
public final class USDASceneBuilder {

    /**
     * Maximum number of joints of all the skins of a scene.
     */
    static final int MAX_SKIN_JOINTS = 1048576;

    /**
     * Largest length of an array.
     */
    private static final int MAX_ARRAY_LENGTH = Integer.MAX_VALUE - 8;

    /**
     * Number of components of a point or a normal.
     */
    private static final int COMPONENTS = 3;

    /**
     * Value of {@code visibility} that hides a prim and its descendants.
     */
    private static final String INVISIBLE = "invisible";

    /**
     * Number of components of a color without alpha, which is also the position of the alpha.
     */
    private static final int RGB = 3;

    /**
     * Position of the translation in a matrix in column-major order.
     */
    private static final int TRANSLATION_OFFSET = 12;

    /**
     * Start of the messages about a joint.
     */
    private static final String JOINT_PREFIX = "The joint ";

    /**
     * Identity matrix.
     */
    private static final double[] IDENTITY_MATRIX = {
        1.0, 0.0, 0.0, 0.0,
        0.0, 1.0, 0.0, 0.0,
        0.0, 0.0, 1.0, 0.0,
        0.0, 0.0, 0.0, 1.0};

    /**
     * Model whose scene is built.
     */
    private final USDAModel model;

    /**
     * What the animated reading kept.
     */
    private final USDAStructure structure;

    /**
     * Times of the layer.
     */
    private final USDATimeline timeline;

    /**
     * Builder of the scene.
     */
    private final Scene.Builder scene = new Scene.Builder();

    /**
     * Index of the node of each prim that has one.
     */
    private final Map<USDAPrim, Integer> nodes = new IdentityHashMap<>();

    /**
     * Channels of the animation.
     */
    private final List<AnimationChannel> channels = new ArrayList<>();

    /**
     * Prims of the layer by their path.
     */
    private final Map<String, USDAPrim> prims = new HashMap<>();

    /**
     * Skeletons by their prim.
     */
    private final Map<USDAPrim, Rig> rigs = new IdentityHashMap<>();

    /**
     * Influences that have been staged.
     */
    private final Map<InfluencesKey, USDAInfluences.Result> stagedInfluences = new HashMap<>();

    /**
     * Deltas of blend shapes that have been staged.
     */
    private final Map<ShapeKey, USDABlendShape.Result> stagedShapes = new HashMap<>();

    /**
     * Skeletal animations that have been read, by their prim.
     */
    private final Map<USDAPrim, USDASkelAnimation> animations = new IdentityHashMap<>();

    /**
     * Maximum number of joints of all the skins.
     */
    private final int maxSkinJoints;

    /**
     * Largest number of bytes of the frames of all the vertex animations that are held in the heap.
     */
    private final long maxVertexAnimationMemory;

    /**
     * Largest size in bytes of the cache of the frames that are not held in the heap.
     */
    private final long vertexAnimationCacheSize;

    /**
     * Vertex animation of each prim that has one.
     */
    private final Map<USDAPrim, VertexAnimation> vertexAnimations = new IdentityHashMap<>();

    /**
     * Store of the frames that are not held in the heap, or null if there are none.
     */
    private VertexFrameStore store;

    /**
     * Number of joints of the skins of the scene.
     */
    private long skinJoints;

    /**
     * Constructor.
     *
     * @param model                    model of an animated reading.
     * @param maxSkinJoints            maximum number of joints of all the skins.
     * @param maxVertexAnimationMemory largest number of bytes of the frames held in the heap.
     * @param vertexAnimationCacheSize largest size in bytes of the cache of the other frames.
     */
    private USDASceneBuilder(final USDAModel model, final int maxSkinJoints, final long maxVertexAnimationMemory,
                             final long vertexAnimationCacheSize) {
        this.maxSkinJoints = maxSkinJoints;
        this.maxVertexAnimationMemory = maxVertexAnimationMemory;
        this.vertexAnimationCacheSize = vertexAnimationCacheSize;
        this.model = model;
        structure = model.getStructure();
        if (structure == null) {
            throw new IllegalStateException("the layer was not read with animation");
        }
        timeline = structure.timeline();
    }

    /**
     * Builds the scene of a model, which {@link USDAModel#getScene()} gives afterwards, with a limit to the memory of
     * its vertex animations.
     * <p>
     * Temporary files of the deformations belong to the model, which must be closed, also when this method fails. The
     * file of the frames that are not held in the heap belongs to the vertex animations of the scene instead: closing
     * the model does not delete it, closing the scene does. So a caller that does not keep the scene, for instance
     * because something else fails afterwards, has to close it. If this method fails, the model has no scene and
     * nothing of it has to be closed apart from the model.
     *
     * @param model                    model of an animated reading.
     * @param maxVertexAnimationMemory largest number of bytes of the frames of all the vertex animations that are held
     *                                 in the heap, 0 to read all of them from the file.
     * @param vertexAnimationCacheSize largest size in bytes of the cache of the frames that are read from the file, of
     *                                 at least {@link VertexFrameStore#PAGE_SIZE}.
     * @throws IllegalArgumentException if the limit of memory is negative or the cache is smaller than a page.
     * @throws IllegalStateException    if the model was read without animation, or its frames have already been used.
     * @throws IOException              if the temporary files cannot be read or written.
     * @throws GeometryDataException    if a prim cannot be turned into a part of the scene.
     */
    public static void build(final USDAModel model, final long maxVertexAnimationMemory,
                             final long vertexAnimationCacheSize) throws IOException, GeometryDataException {
        if (maxVertexAnimationMemory < 0) {
            throw new IllegalArgumentException("the limit of memory must not be negative");
        }
        if (vertexAnimationCacheSize < VertexFrameStore.PAGE_SIZE) {
            throw new IllegalArgumentException("the cache must have at least " + VertexFrameStore.PAGE_SIZE
                    + " bytes");
        }
        new USDASceneBuilder(model, MAX_SKIN_JOINTS, maxVertexAnimationMemory, vertexAnimationCacheSize).run();
    }

    /**
     * Builds the scene of a model, which {@link USDAModel#getScene()} gives afterwards, holding in the heap every
     * vertex animation whose frames fit in arrays. Temporary files of the deformations belong to the model, which must
     * be closed, also when this method fails. A scene with vertex animations has to be closed.
     *
     * @param model model of an animated reading.
     * @throws IllegalStateException if the model was read without animation, or its frames have already been used.
     * @throws IOException           if the temporary files cannot be read or written.
     * @throws GeometryDataException if a prim cannot be turned into a part of the scene.
     */
    static void build(final USDAModel model) throws IOException, GeometryDataException {
        build(model, Long.MAX_VALUE, VertexFrameStore.PAGE_SIZE);
    }

    /**
     * Builds the scene of a model with a given limit of joints.
     *
     * @param model         model of an animated reading.
     * @param maxSkinJoints maximum number of joints of all the skins.
     * @throws IOException           if the temporary files cannot be read or written.
     * @throws GeometryDataException if a prim cannot be turned into a part of the scene.
     */
    static void build(final USDAModel model, final int maxSkinJoints) throws IOException, GeometryDataException {
        new USDASceneBuilder(model, maxSkinJoints, Long.MAX_VALUE, VertexFrameStore.PAGE_SIZE).run();
    }

    /**
     * Gets the memory that the frames of a vertex animation take in the heap.
     *
     * @param points  frames of the points, which have the same number of elements, or empty.
     * @param normals frames of the normals, which have the same number of elements, or empty.
     * @return number of bytes, or -1 if a frame does not fit in an array.
     * @throws ArithmeticException if the number of bytes does not fit in a {@code long}.
     */
    static long memoryOf(final List<USDAModel.Frame> points, final List<USDAModel.Frame> normals) {
        var result = 0L;
        for (final var frames : List.of(points, normals)) {
            if (!frames.isEmpty()) {
                final var elements = frames.getFirst().elements();
                if (elements > MAX_ARRAY_LENGTH / COMPONENTS) {
                    return -1L;
                }
                final var frameBytes = Math.multiplyExact(elements, (long) COMPONENTS * Float.BYTES);
                result = Math.addExact(result, Math.multiplyExact(frameBytes, (long) frames.size()));
            }
        }
        return result;
    }

    /**
     * Builds the scene. The file of the frames that has been handed over is deleted if it fails.
     *
     * @throws IOException           if the temporary files cannot be read or written.
     * @throws GeometryDataException if a prim cannot be turned into a part of the scene.
     */
    private void run() throws IOException, GeometryDataException {
        var built = false;
        try {
            for (final var prim : structure.prims()) {
                prims.put(prim.path(), prim);
                if (prim.type() != USDAPrim.Type.SKEL_ANIMATION && prim.type() != USDAPrim.Type.BLEND_SHAPE) {
                    addNode(prim);
                }
            }
            addSkeletons();
            addVertexAnimations();
            final var bindings = new USDAModel.Binding[model.getPrimitives().size()];
            for (final var prim : structure.prims()) {
                if (prim.primitive() >= 0) {
                    bindings[prim.primitive()] = bind(prim);
                }
            }
            addMaterials();
            if (!channels.isEmpty() || !vertexAnimations.isEmpty()) {
                scene.addAnimation(new Animation(null, channels, timeline.duration()));
            }
            model.setScene(scene.build(), Arrays.asList(bindings));
            built = true;
        } finally {
            if (!built && store != null) {
                store.close();
            }
        }
    }

    /**
     * Adds to the scene the vertex animation of each prim with frames, in the order of the layer. The file of the
     * frames is deleted if all of them are held in the heap, and otherwise handed over to a store.
     *
     * @throws IllegalStateException if the file of the frames has already been used.
     * @throws IOException           if the file of the frames cannot be read.
     * @throws GeometryDataException if the times of some frames are wrong.
     */
    private void addVertexAnimations() throws IOException, GeometryDataException {
        final var animated = structure.prims().stream().filter(USDAPrim::hasFrames).toList();
        final var staging = model.getFrames();
        if (!animated.isEmpty() && staging == null) {
            throw new IllegalStateException("the frames of the layer have already been used");
        }

        // everything is checked and decided before loading any frame
        final var positionTimes = new ArrayList<double[]>(animated.size());
        final var normalTimes = new ArrayList<double[]>(animated.size());
        final var inMemory = new boolean[animated.size()];
        var left = maxVertexAnimationMemory;
        var onDisk = false;
        for (var i = 0; i < inMemory.length; i++) {
            final var prim = animated.get(i);
            positionTimes.add(secondsOf(prim, USDFormat.ATTR_POINTS, prim.pointFrames()));
            normalTimes.add(secondsOf(prim, USDFormat.ATTR_NORMALS, prim.normalFrames()));
            final var size = memoryOf(prim.pointFrames(), prim.normalFrames());
            inMemory[i] = size >= 0 && size <= left;
            if (inMemory[i]) {
                left -= size;
            } else {
                onDisk = true;
            }
        }

        final var positions = new VertexFrames[inMemory.length];
        final var normals = new VertexFrames[inMemory.length];
        loadFrames(staging, animated, inMemory, positions, normals);
        if (onDisk) {
            // the model keeps the file until the store has it
            store = new VertexFrameStore(staging, vertexAnimationCacheSize);
            model.takeFrames();
            for (var i = 0; i < inMemory.length; i++) {
                if (!inMemory[i]) {
                    positions[i] = stagedFrames(animated.get(i).pointFrames());
                    normals[i] = stagedFrames(animated.get(i).normalFrames());
                }
            }
        } else if (staging != null) {
            model.takeFrames().close();
        }

        for (var i = 0; i < inMemory.length; i++) {
            final var prim = animated.get(i);
            final var animation = new VertexAnimation(prim.name(), positionTimes.get(i), positions[i],
                    normalTimes.get(i), normals[i]);
            scene.addVertexAnimation(animation);
            vertexAnimations.put(prim, animation);
        }
    }

    /**
     * Loads in the heap the frames of the animations that are held in it.
     *
     * @param staging   file of the frames, or null if no prim has them.
     * @param animated  prims with frames.
     * @param inMemory  whether the frames of each prim are held in the heap.
     * @param positions receives the frames of the points of each of those prims.
     * @param normals   receives the frames of the normals of each of those prims.
     * @throws IOException           if the file cannot be read.
     * @throws GeometryDataException if the file ends before a frame.
     */
    private static void loadFrames(final ChunkStaging staging, final List<USDAPrim> animated,
                                   final boolean[] inMemory, final VertexFrames[] positions,
                                   final VertexFrames[] normals) throws IOException, GeometryDataException {
        for (var i = 0; i < inMemory.length; i++) {
            if (inMemory[i]) {
                staging.openFileAccess();
                try {
                    positions[i] = heapFrames(staging, animated.get(i).pointFrames());
                    normals[i] = heapFrames(staging, animated.get(i).normalFrames());
                } finally {
                    staging.closeFileAccess();
                }
            }
        }
    }

    /**
     * Gets the times in seconds of some frames.
     *
     * @param prim      prim of the frames.
     * @param attribute name of the attribute of the frames.
     * @param frames    frames, in ascending order of time code.
     * @return the times, or null if there are no frames.
     * @throws GeometryDataException if the times are not finite and strictly ascending in seconds, which very close
     *                               time codes might not be.
     */
    private double[] secondsOf(final USDAPrim prim, final String attribute, final List<USDAModel.Frame> frames)
            throws GeometryDataException {
        if (frames.isEmpty()) {
            return null;
        }
        final var result = new double[frames.size()];
        for (var i = 0; i < result.length; i++) {
            result[i] = timeline.seconds(frames.get(i).time());
            if (!Double.isFinite(result[i]) || i > 0 && result[i] <= result[i - 1]) {
                throw prim.error(attribute + " has times that are not finite and increasing in seconds");
            }
        }
        return result;
    }

    /**
     * Loads some frames in the heap, using the file access of their staging, which must be open.
     *
     * @param staging file of the frames.
     * @param frames  frames, which fit in arrays.
     * @return the frames, or null if there are none.
     * @throws IOException           if the file cannot be read.
     * @throws GeometryDataException if the file ends before a frame.
     */
    private static VertexFrames heapFrames(final ChunkStaging staging, final List<USDAModel.Frame> frames)
            throws IOException, GeometryDataException {
        if (frames.isEmpty()) {
            return null;
        }
        final var values = new float[frames.size()][];
        for (var i = 0; i < values.length; i++) {
            final var frame = frames.get(i);
            values[i] = staging.readFloats(frame.offset(), Math.toIntExact(frame.elements() * COMPONENTS));
        }
        return new HeapVertexFrames(values);
    }

    /**
     * Gets the frames that the store reads.
     *
     * @param frames frames.
     * @return the frames, or null if there are none.
     */
    private VertexFrames stagedFrames(final List<USDAModel.Frame> frames) {
        return frames.isEmpty() ? null : new StagedVertexFrames(store, frames.getFirst().elements(),
                frames.stream().mapToLong(USDAModel.Frame::offset).toArray());
    }

    /**
     * Adds the node of a prim, with its camera and the animation of its transform and visibility.
     *
     * @param prim prim.
     * @throws GeometryDataException if the transform, the visibility or the camera are wrong.
     */
    private void addNode(final USDAPrim prim) throws GeometryDataException {
        final var transform = prim.transform();
        final var animated = transform.animate(timeline);
        final var reset = transform.resetsStack();
        final var node = scene.addNode(prim.name(), reset ? Scene.NO_PARENT : parentOf(prim), animated.transform());
        nodes.put(prim, node);
        for (final var curve : animated.curves()) {
            channels.add(curve.curve().toChannel(curve.target(node)));
        }
        addVisibility(prim, node, reset);
        if (prim.camera() != null) {
            addCamera(prim, node);
        }
    }

    /**
     * Gets the node of the nearest ancestor of a prim that has one.
     *
     * @param prim prim.
     * @return index of the node, or {@link Scene#NO_PARENT}.
     */
    private int parentOf(final USDAPrim prim) {
        for (var parent = prim.parent(); parent != null; parent = parent.parent()) {
            final var node = nodes.get(parent);
            if (node != null) {
                return node;
            }
        }
        return Scene.NO_PARENT;
    }

    /**
     * Sets the visibility of a node and adds its channel, which holds each value until the next one.
     *
     * @param prim  prim of the node.
     * @param node  index of the node.
     * @param reset true if the node does not inherit the visibility of the ancestors of the prim, which hence is folded
     *              into its own.
     * @throws GeometryDataException if the samples are wrong.
     */
    private void addVisibility(final USDAPrim prim, final int node, final boolean reset)
            throws GeometryDataException {
        var visible = true;
        var hidden = false;
        final var curves = new ArrayList<USDACurve>();
        for (var current = prim; current != null; current = reset ? current.parent() : null) {
            final var value = current.value(USDFormat.ATTR_VISIBILITY);
            final var samples = current.samples(USDFormat.ATTR_VISIBILITY);
            if (samples == null) {
                hidden |= INVISIBLE.equals(value);
                visible &= !INVISIBLE.equals(value);
            } else {
                visible &= !INVISIBLE.equals(value != null ? value : samples.tokenAt(0));
                curves.add(USDACurve.ofTokens(samples, timeline,
                        token -> INVISIBLE.equals(token) ? 0.0 : 1.0, current::error));
            }
        }
        scene.setNodeVisible(node, visible);
        // a prim that is always hidden has nothing to animate
        if (!hidden && !curves.isEmpty()) {
            final var curve = curves.size() == 1 ? curves.getFirst() : allVisible(curves, prim);
            channels.add(curve.toChannel(AnimationTarget.of(AnimationChannel.Property.VISIBILITY, node)));
        }
    }

    /**
     * Combines the visibility of a prim with that of its ancestors: it is visible when all of them are.
     *
     * @param curves held visibility of the prims that animate it.
     * @param prim   prim.
     * @return held visibility with the times of all the curves.
     * @throws GeometryDataException if the curve cannot be created.
     */
    private static USDACurve allVisible(final List<USDACurve> curves, final USDAPrim prim)
            throws GeometryDataException {
        final var times = curves.stream().flatMapToDouble(curve -> Arrays.stream(curve.times())).sorted().distinct()
                .toArray();
        final var values = DoubleStream.of(times)
                .map(time -> curves.stream().mapToDouble(curve -> curve.valuesAt(time)[0]).min().orElse(1.0))
                .toArray();
        return USDACurve.step(USDFormat.ATTR_VISIBILITY, times, values, prim::error);
    }

    /**
     * Adds the camera of a node and the channels of its animated properties.
     *
     * @param prim {@code Camera} prim.
     * @param node index of its node.
     * @throws GeometryDataException if the values do not make a camera.
     */
    private void addCamera(final USDAPrim prim, final int node) throws GeometryDataException {
        final var index = scene.addCamera(prim.camera().camera(prim.name()));
        scene.setNodeCamera(node, index);
        for (final var entry : prim.camera().curves(timeline).entrySet()) {
            channels.add(entry.getValue().toChannel(AnimationTarget.of(entry.getKey(), index)));
        }
    }

    /**
     * Reads the skeletons, finds the animation of each one and adds the nodes of their joints.
     *
     * @throws GeometryDataException if a skeleton, a binding or an animation is wrong.
     */
    private void addSkeletons() throws GeometryDataException {
        final var sources = meshSources();
        for (final var prim : structure.prims()) {
            if (prim.type() == USDAPrim.Type.SKELETON) {
                final var path = prim.animationSource();
                final var source = path != null ? target(prim, path, USDAPrim.Type.SKEL_ANIMATION)
                        : sources.get(prim);
                addSkeleton(prim, source);
            }
        }
    }

    /**
     * Gets the animation that the prims bound to each skeleton give to it, which is used when the skeleton does not
     * have its own one.
     *
     * @return {@code SkelAnimation} prims by {@code Skeleton} prim.
     * @throws GeometryDataException if a binding is wrong, or the prims of a skeleton that has no animation of its own
     *                               are bound to different animations.
     */
    private Map<USDAPrim, USDAPrim> meshSources() throws GeometryDataException {
        final var result = new IdentityHashMap<USDAPrim, USDAPrim>();
        for (final var prim : structure.prims()) {
            final var path = prim.animationSource();
            if (isDeformable(prim) && path != null && prim.skeleton() != null) {
                final var skeleton = target(prim, prim.skeleton(), USDAPrim.Type.SKELETON);
                final var source = target(prim, path, USDAPrim.Type.SKEL_ANIMATION);
                final var previous = result.putIfAbsent(skeleton, source);
                if (previous != null && previous != source && skeleton.animationSource() == null) {
                    throw prim.error("The prims of the skeleton " + skeleton.path()
                            + " are bound to different animations");
                }
            }
        }
        return result;
    }

    /**
     * Adds the nodes of the joints of a skeleton and the channels of its animation.
     *
     * @param prim   {@code Skeleton} prim.
     * @param source {@code SkelAnimation} prim that animates it, or null.
     * @throws GeometryDataException if the skeleton or the animation are wrong.
     */
    private void addSkeleton(final USDAPrim prim, final USDAPrim source) throws GeometryDataException {
        final var skeleton = USDASkeleton.of(prim);
        final var animation = source != null ? animationOf(source) : null;

        // position in the animation of each joint of the skeleton, or -1
        final var animated = new int[skeleton.size()];
        Arrays.fill(animated, USDASkeleton.NO_JOINT);
        if (animation != null) {
            final var joints = animation.joints();
            for (var i = 0; i < joints.size(); i++) {
                final var joint = skeleton.indexOf(joints.get(i));
                if (joint == USDASkeleton.NO_JOINT) {
                    throw source.error(JOINT_PREFIX + joints.get(i) + " does not exist in the skeleton "
                            + prim.path());
                }
                if (animation.animatesJoints()) {
                    animated[joint] = i;
                }
            }
        }

        final var root = nodes.get(prim);
        final var jointNodes = new int[skeleton.size()];
        for (final var joint : skeleton.parentsFirst()) {
            final var parent = skeleton.parent(joint);
            final var parentNode = parent == USDASkeleton.NO_JOINT ? root : jointNodes[parent];
            final var rest = skeleton.restTransform(joint);
            final var index = animated[joint];
            jointNodes[joint] = scene.addNode(skeleton.name(joint), parentNode,
                    index < 0 ? NodeTransform.ofMatrix(rest) : decompose(prim, rest));
            if (index >= 0) {
                addJointChannel(animation.translation(index), AnimationChannel.Property.TRANSLATION,
                        jointNodes[joint]);
                addJointChannel(animation.rotation(index), AnimationChannel.Property.ROTATION, jointNodes[joint]);
                addJointChannel(animation.scale(index), AnimationChannel.Property.SCALE, jointNodes[joint]);
            }
        }
        rigs.put(prim, new Rig(skeleton, jointNodes, source));
    }

    /**
     * Adds the channel of a joint.
     *
     * @param curve    curve, or null if the property is not animated.
     * @param property property that it animates.
     * @param node     node of the joint.
     * @throws GeometryDataException if the values are wrong.
     */
    private void addJointChannel(final USDACurve curve, final AnimationChannel.Property property, final int node)
            throws GeometryDataException {
        if (curve != null) {
            channels.add(curve.toChannel(AnimationTarget.of(property, node)));
        }
    }

    /**
     * Gets a skeletal animation, which is read once.
     *
     * @param prim {@code SkelAnimation} prim.
     * @return the animation.
     * @throws GeometryDataException if it is wrong.
     */
    private USDASkelAnimation animationOf(final USDAPrim prim) throws GeometryDataException {
        var result = animations.get(prim);
        if (result == null) {
            result = new USDASkelAnimation(prim, timeline);
            animations.put(prim, result);
        }
        return result;
    }

    /**
     * Gets the binding of the primitive of a geometry prim, with its skin and morph targets, or its vertex animation.
     *
     * @param prim geometry prim.
     * @return the binding.
     * @throws IOException           if the temporary files cannot be read or written.
     * @throws GeometryDataException if the skin or the blend shapes are wrong, or the prim has any of them and also a
     *                               vertex animation.
     */
    private USDAModel.Binding bind(final USDAPrim prim) throws IOException, GeometryDataException {
        final var node = nodes.get(prim);
        final var animation = vertexAnimations.get(prim);
        if (!isDeformable(prim)) {
            return new USDAModel.Binding(node, animation == null ? null
                    : new StagedDeformation(null, null, null, animation));
        }
        final var path = prim.skeleton();
        final var rig = path != null ? rigs.get(target(prim, path, USDAPrim.Type.SKELETON)) : null;
        final var points = model.getPrimitives().get(prim.primitive()).points().elements();

        SceneSkin skin = null;
        StagedDeformation.Influences influences = null;
        if (rig != null && prim.influences() != null) {
            final var staged = influencesOf(prim, rig.skeleton, points);
            influences = staged.influences();
            model.retain(influences.joints());
            model.retain(influences.weights());
            skin = skinOf(prim, rig, staged.usesAdditionalJoint());
        }
        final var targets = targetsOf(prim, rig, points);
        final var deformed = skin != null || !targets.isEmpty();
        if (deformed && animation != null) {
            throw prim.error("A mesh with a vertex animation cannot have a skin or blend shapes");
        }
        final var deformation = !deformed && animation == null ? null
                : new StagedDeformation(skin, influences, targets, animation);
        return new USDAModel.Binding(node, deformation);
    }

    /**
     * Gets the influences of a mesh, which are staged once for all the meshes with the same arrays and joints.
     *
     * @param prim     geometry prim.
     * @param skeleton skeleton that it is bound to.
     * @param points   number of points of the mesh.
     * @return the influences.
     * @throws IOException           if the temporary files cannot be read or written.
     * @throws GeometryDataException if the influences are wrong.
     */
    private USDAInfluences.Result influencesOf(final USDAPrim prim, final USDASkeleton skeleton, final long points)
            throws IOException, GeometryDataException {
        final var joints = jointMap(prim, skeleton);
        final var key = new InfluencesKey(prim.influences(), points, skeleton.size(),
                joints != null ? Arrays.stream(joints).boxed().toList() : null);
        var result = stagedInfluences.get(key);
        if (result == null) {
            result = USDAInfluences.stage(prim.path(), model.getStaging(), prim.influences(), points,
                    skeleton.size(), joints, structure.influencesPerVertex());
            model.addResource(result::close);
            stagedInfluences.put(key, result);
        }
        return result;
    }

    /**
     * Gets the deltas of a blend shape, which are staged once for all the meshes that use the same arrays.
     *
     * @param path path of the prim of the shape.
     * @param key  arrays of the shape and number of points of the mesh.
     * @return the deltas.
     * @throws IOException           if the temporary files cannot be read or written.
     * @throws GeometryDataException if the arrays are wrong.
     */
    private USDABlendShape.Result deltasOf(final String path, final ShapeKey key)
            throws IOException, GeometryDataException {
        var result = stagedShapes.get(key);
        if (result == null) {
            result = USDABlendShape.stage(path, model.getStaging(), key.shape(), key.points());
            model.addResource(result::close);
            stagedShapes.put(key, result);
        }
        return result;
    }

    /**
     * Gets the joint of the skeleton of each joint of the {@code skel:joints} of a mesh, or of its nearest ancestor that
     * declares them.
     *
     * @param prim     geometry prim.
     * @param skeleton skeleton that it is bound to.
     * @return positions of the joints, or null if the mesh uses the joints of the skeleton.
     * @throws GeometryDataException if a joint does not exist.
     */
    private static int[] jointMap(final USDAPrim prim, final USDASkeleton skeleton) throws GeometryDataException {
        final var joints = prim.inheritedTokens(USDFormat.ATTR_SKEL_JOINTS);
        if (joints == null) {
            return null;
        }
        final var result = new int[joints.size()];
        for (var i = 0; i < result.length; i++) {
            result[i] = skeleton.indexOf(joints.get(i));
            if (result[i] == USDASkeleton.NO_JOINT) {
                throw prim.error(JOINT_PREFIX + joints.get(i) + " does not exist in the skeleton");
            }
        }
        return result;
    }

    /**
     * Gets the skin of a mesh. The geometry bind transform of the mesh is part of the inverse bind matrices, so the
     * data of the mesh stays in its own space. The meshes of a skeleton with the same geometry bind transform share
     * the skin unless they need the additional joint: that of the node of the mesh, which the vertices without weights
     * follow.
     *
     * @param prim       geometry prim.
     * @param rig        skeleton that it is bound to.
     * @param additional true if the additional joint is needed.
     * @return the skin, already in the scene.
     * @throws GeometryDataException if there are too many joints or the geometry bind transform has no inverse.
     */
    private SceneSkin skinOf(final USDAPrim prim, final Rig rig, final boolean additional)
            throws GeometryDataException {
        final var declared = prim.geomBindTransform();
        final var geometry = declared == null || Arrays.equals(declared, IDENTITY_MATRIX) ? null : declared;
        final var key = Arrays.toString(geometry);
        final var shared = additional ? null : rig.skins.get(key);
        if (shared != null) {
            return shared;
        }
        final var product = new double[Transform4x4.MATRIX_LENGTH];
        if (geometry != null && !Transform4x4.invert(geometry, 0, product, 0)) {
            throw prim.error(USDFormat.PRIMVAR_GEOM_BIND_TRANSFORM + " has no inverse");
        }
        final var joints = rig.skeleton.size();
        final var count = additional ? joints + 1 : joints;
        skinJoints += count;
        if (skinJoints > maxSkinJoints) {
            throw prim.error("The skins of a scene cannot have more than " + maxSkinJoints + " joints");
        }
        final var skinNodes = Arrays.copyOf(rig.jointNodes, count);
        final var inverseBind = new double[count * Transform4x4.MATRIX_LENGTH];
        for (var joint = 0; joint < joints; joint++) {
            final var offset = joint * Transform4x4.MATRIX_LENGTH;
            rig.skeleton.copyInverseBindTransform(joint, inverseBind, offset);
            if (geometry != null) {
                Transform4x4.multiply(inverseBind, offset, geometry, 0, product, 0);
                System.arraycopy(product, 0, inverseBind, offset, Transform4x4.MATRIX_LENGTH);
            }
        }
        if (additional) {
            // a vertex without weights stays where the node of its mesh puts it
            skinNodes[joints] = nodes.get(prim);
            System.arraycopy(IDENTITY_MATRIX, 0, inverseBind, joints * Transform4x4.MATRIX_LENGTH,
                    Transform4x4.MATRIX_LENGTH);
        }
        // bind transforms with very small or very large values give inverses or products that overflow
        if (!Arrays.stream(inverseBind).allMatch(Double::isFinite)) {
            throw prim.error("The inverse bind matrices of the skin are not finite");
        }
        final var skeletonPrim = prims.get(prim.skeleton());
        final var result = new SceneSkin(skeletonPrim.name(), skinNodes, inverseBind, nodes.get(skeletonPrim));
        scene.addSkin(result);
        if (!additional) {
            rig.skins.put(key, result);
        }
        return result;
    }

    /**
     * Stages the blend shapes of a mesh, sets their weights in its node to 0 and adds the channel of the animation of
     * the weights.
     *
     * @param prim   geometry prim.
     * @param rig    skeleton that it is bound to, or null.
     * @param points number of points of the mesh.
     * @return the morph targets, empty if the prim has no blend shapes.
     * @throws IOException           if the temporary files cannot be read or written.
     * @throws GeometryDataException if the blend shapes or the animation are wrong.
     */
    private List<StagedDeformation.Target> targetsOf(final USDAPrim prim, final Rig rig, final long points)
            throws IOException, GeometryDataException {
        final var declared = prim.tokens(USDFormat.ATTR_SKEL_BLEND_SHAPES);
        final var names = declared != null ? declared : List.<String>of();
        final var relationship = prim.tokens(USDFormat.REL_BLEND_SHAPE_TARGETS);
        final var shapes = relationship != null ? relationship : List.<String>of();
        if (names.size() != shapes.size()) {
            throw prim.error("There are " + names.size() + " blend shapes and " + shapes.size()
                    + " blend shape targets");
        }
        final var result = new ArrayList<StagedDeformation.Target>(names.size());
        for (var i = 0; i < names.size(); i++) {
            final var shape = target(prim, shapes.get(i), USDAPrim.Type.BLEND_SHAPE);
            final var offsets = shape.stagedArray(USDFormat.ATTR_OFFSETS);
            if (offsets == null) {
                throw shape.error("Missing " + USDFormat.ATTR_OFFSETS);
            }
            final var staged = deltasOf(shape.path(), new ShapeKey(new USDABlendShape.Shape(offsets,
                    shape.stagedArray(USDFormat.ATTR_NORMAL_OFFSETS),
                    shape.stagedArray(USDFormat.ATTR_POINT_INDICES)), points));
            model.retain(staged.positions().staging());
            if (staged.normals() != null) {
                model.retain(staged.normals().staging());
            }
            result.add(new StagedDeformation.Target(names.get(i), 0.0, staged.positions(), true, staged.normals()));
        }
        if (!result.isEmpty()) {
            addWeights(prim, rig, names);
        }
        return result;
    }

    /**
     * Sets the rest weights of the node of a mesh and adds the channel that animates them.
     *
     * @param prim  geometry prim.
     * @param rig   skeleton that it is bound to, or null.
     * @param names names of its blend shapes.
     * @throws GeometryDataException if the animation is wrong.
     */
    private void addWeights(final USDAPrim prim, final Rig rig, final List<String> names)
            throws GeometryDataException {
        final var node = nodes.get(prim);
        scene.setNodeMorphWeights(node, new double[names.size()]);
        // the animation is bound to the skeleton, so that of the mesh is only used without one
        USDAPrim source = null;
        if (rig != null) {
            source = rig.animation;
        } else if (prim.animationSource() != null) {
            source = target(prim, prim.animationSource(), USDAPrim.Type.SKEL_ANIMATION);
        }
        final var curve = source != null ? animationOf(source).weights(names) : null;
        if (curve != null) {
            channels.add(curve.toChannel(AnimationTarget.ofMorphWeights(node, 0, names.size())));
        }
    }

    /**
     * Gets the prim that a binding refers to.
     *
     * @param prim prim with the binding.
     * @param path path of the target.
     * @param type type that the target must have.
     * @return the target.
     * @throws GeometryDataException if there is no prim of that type with that path.
     */
    private USDAPrim target(final USDAPrim prim, final String path, final USDAPrim.Type type)
            throws GeometryDataException {
        final var result = prims.get(path);
        if (result == null || result.type() != type) {
            final var kind = switch (type) {
                case SKELETON -> USDFormat.TYPE_SKELETON;
                case SKEL_ANIMATION -> USDFormat.TYPE_SKEL_ANIMATION;
                default -> USDFormat.TYPE_BLEND_SHAPE;
            };
            throw prim.error("There is no " + kind + " at " + path);
        }
        return result;
    }

    /**
     * Tells whether a prim can be deformed: a geometry prim with a primitive inside a {@code SkelRoot}.
     *
     * @param prim prim.
     * @return true if it can.
     */
    private static boolean isDeformable(final USDAPrim prim) {
        return prim.primitive() >= 0 && prim.isInSkelRoot();
    }

    /**
     * Gets the transform of an animated joint, whose translation, rotation and scale are apart.
     *
     * @param prim   {@code Skeleton} prim.
     * @param matrix local rest matrix of the joint.
     * @return the transform.
     * @throws GeometryDataException if the matrix has shear or a scale of zero.
     */
    private static NodeTransform decompose(final USDAPrim prim, final double[] matrix) throws GeometryDataException {
        final var translation = new double[Transform4x4.VECTOR_LENGTH];
        final var rotation = new double[Transform4x4.VECTOR_LENGTH + 1];
        final var scale = new double[Transform4x4.VECTOR_LENGTH];
        if (!Transform4x4.decompose(matrix, 0, translation, 0, rotation, 0, scale, 0)) {
            // files often have matrices with the precision of float values
            final var rounded = new float[Transform4x4.MATRIX_LENGTH];
            for (var i = 0; i < rounded.length; i++) {
                rounded[i] = (float) matrix[i];
            }
            final var t = new float[Transform4x4.VECTOR_LENGTH];
            final var r = new float[Transform4x4.VECTOR_LENGTH + 1];
            final var s = new float[Transform4x4.VECTOR_LENGTH];
            if (!Transform4x4.decompose(rounded, 0, t, 0, r, 0, s, 0)) {
                throw prim.error("The rest transform of an animated joint has shear or a zero scale");
            }
            for (var i = 0; i < Transform4x4.VECTOR_LENGTH; i++) {
                translation[i] = matrix[TRANSLATION_OFFSET + i];
                scale[i] = s[i];
            }
            for (var i = 0; i < rotation.length; i++) {
                rotation[i] = r[i];
            }
        }
        return NodeTransform.ofTranslationRotationScale(translation, rotation, scale);
    }

    /**
     * Adds the materials that the primitives use, in the order of their first use, and the channels of their animated
     * colors.
     *
     * @throws GeometryDataException if the samples of a color are wrong.
     */
    private void addMaterials() throws GeometryDataException {
        final var used = new LinkedHashMap<String, Material>();
        for (final var primitive : model.getPrimitives()) {
            use(primitive.materialPath(), used);
            if (primitive.topology() != null) {
                primitive.topology().subsets().forEach(subset -> use(subset.materialPath(), used));
            }
        }
        for (final var entry : used.entrySet()) {
            final var index = scene.addMaterial(entry.getValue());
            final var colors = structure.materials().get(entry.getKey());
            if (colors != null) {
                final var path = entry.getKey();
                addColor(path, colors.baseColor(), AnimationTarget.ofColor(
                        AnimationChannel.Property.BASE_COLOR, index, 0, RGB));
                addColor(path, colors.opacity(), AnimationTarget.ofColor(
                        AnimationChannel.Property.BASE_COLOR, index, RGB, 1));
                addColor(path, colors.emissiveColor(), AnimationTarget.ofColor(
                        AnimationChannel.Property.EMISSIVE_COLOR, index, 0, RGB));
            }
        }
    }

    /**
     * Keeps a material to be added to the scene, if it exists.
     *
     * @param path path of the material, or null.
     * @param used materials to be added, by path.
     */
    private void use(final String path, final Map<String, Material> used) {
        final var material = path != null ? model.getMaterials().get(path) : null;
        if (material != null) {
            used.putIfAbsent(path, material);
        }
    }

    /**
     * Adds the channel of an animated color of a material.
     *
     * @param path    path of the material.
     * @param samples samples of the input, or null if it is not animated.
     * @param target  values of the material that they animate.
     * @throws GeometryDataException if the samples are blocked or are not numbers.
     */
    private void addColor(final String path, final USDASamples samples, final AnimationTarget target)
            throws GeometryDataException {
        if (samples != null) {
            final var curve = USDACurve.of(samples, timeline,
                    message -> new GeometryDataException("Prim " + path + ": " + message));
            channels.add(curve.toChannel(target));
        }
    }

    /**
     * A skeleton of the scene.
     */
    private static final class Rig {

        /**
         * Joints.
         */
        private final USDASkeleton skeleton;

        /**
         * Node of each joint.
         */
        private final int[] jointNodes;

        /**
         * {@code SkelAnimation} prim that animates the skeleton, or null.
         */
        private final USDAPrim animation;

        /**
         * Skin shared by the meshes that do not need the additional joint, by the text of their geometry bind
         * transform.
         */
        private final Map<String, SceneSkin> skins = new HashMap<>();

        /**
         * Constructor.
         *
         * @param skeleton   joints.
         * @param jointNodes node of each joint.
         * @param animation  animation of the skeleton, or null.
         */
        private Rig(final USDASkeleton skeleton, final int[] jointNodes, final USDAPrim animation) {
            this.skeleton = skeleton;
            this.jointNodes = jointNodes;
            this.animation = animation;
        }
    }

    /**
     * What the staged influences of a mesh depend on.
     *
     * @param primvars primvars of the influences.
     * @param points   number of points of the mesh.
     * @param joints   number of joints of the skeleton.
     * @param jointMap joint of the skeleton of each joint of the mesh, or null if they are the same.
     */
    private record InfluencesKey(USDAInfluences.Primvars primvars, long points, int joints, List<Integer> jointMap) {
    }

    /**
     * What the staged deltas of a blend shape depend on.
     *
     * @param shape  arrays of the shape.
     * @param points number of points of the mesh.
     */
    private record ShapeKey(USDABlendShape.Shape shape, long points) {
    }
}
