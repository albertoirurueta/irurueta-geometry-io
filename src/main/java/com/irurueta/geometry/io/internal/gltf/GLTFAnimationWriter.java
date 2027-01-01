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
package com.irurueta.geometry.io.internal.gltf;

import com.irurueta.geometry.io.Animation;
import com.irurueta.geometry.io.AnimationChannel;
import com.irurueta.geometry.io.AnimationSampler;
import com.irurueta.geometry.io.GeometryFeature;
import com.irurueta.geometry.io.Material;
import com.irurueta.geometry.io.Scene;
import com.irurueta.geometry.io.internal.core.SceneReferences;
import java.io.IOException;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;

/**
 * Writes the animations of a {@link Scene} as the animations of a glTF document.
 * <p>
 * The channels of each animation are grouped by target and property and converted with
 * {@link GLTFTrackConverter}, {@link GLTFNodeTrackConverter}, {@link GLTFColorTrackConverter} and
 * {@link GLTFCameraWriter}. Translations, rotations, scales and morph weights use the paths of the core
 * specification, the weights being written for every node of the file that has a morphed mesh of the node.
 * Visibilities, colours and cameras use {@code KHR_animation_pointer}. Times that are equal share one accessor.
 * <p>
 * Animations only play from 0 to their duration, which glTF gives by the last keyframe: when all the channels of an
 * animation end before, the first one gets a final keyframe that holds its value. An animation without channels is
 * left out, because glTF does not allow it. What cannot be written is added to a set of lost features.
 * <p>
 * The keyframes of one animation are kept in the heap while it is written.
 */
public final class GLTFAnimationWriter {

    /**
     * Number of samples of each segment between keyframes where the range of an animated value is measured.
     */
    private static final int SEGMENT_SAMPLES = 16;

    /**
     * Number of values of the emissive colour.
     */
    private static final int RGB_LENGTH = 3;

    /**
     * Position of the alpha of a base colour.
     */
    private static final int ALPHA = 3;

    /**
     * Number of elements of each keyframe of a cubic spline: in-tangent, value and out-tangent.
     */
    private static final int CUBIC_ELEMENTS = 3;

    /**
     * Separator of the items of a JSON array or object.
     */
    private static final String COMMA = ",";

    /**
     * Start of a JSON object.
     */
    private static final String OPEN_BRACE = "{";

    /**
     * End of a JSON object.
     */
    private static final String CLOSE_BRACE = "}";

    /**
     * Separator of the tokens of a pointer.
     */
    private static final String SLASH = "/";

    /**
     * End of a string that is the last member of a nested object.
     */
    private static final String END_OF_STRING_OBJECT = "\"}";

    /**
     * Prefix of the pointers to nodes.
     */
    private static final String NODES_POINTER = SLASH + GLTFFormat.KEY_NODES + SLASH;

    /**
     * Prefix of the pointers to materials.
     */
    private static final String MATERIALS_POINTER = SLASH + GLTFFormat.KEY_MATERIALS + SLASH;

    /**
     * Prefix of the pointers to cameras.
     */
    private static final String CAMERAS_POINTER = SLASH + GLTFFormat.KEY_CAMERAS + SLASH;

    /**
     * Property of the pointers to the visibility of a node.
     */
    private static final String VISIBILITY_PROPERTY = SLASH + GLTFFormat.KEY_EXTENSIONS + SLASH
            + GLTFFormat.EXT_NODE_VISIBILITY + SLASH + GLTFFormat.KEY_VISIBLE;

    /**
     * Property of the pointers to the base colour of a material.
     */
    private static final String BASE_COLOR_PROPERTY = SLASH + GLTFFormat.KEY_PBR_METALLIC_ROUGHNESS + SLASH
            + GLTFFormat.KEY_BASE_COLOR_FACTOR;

    /**
     * Property of the pointers to the emissive colour of a material.
     */
    private static final String EMISSIVE_PROPERTY = SLASH + GLTFFormat.KEY_EMISSIVE_FACTOR;

    /**
     * The scene.
     */
    private final Scene scene;

    /**
     * Nodes of the file.
     */
    private final GLTFSceneNodes nodes;

    /**
     * Materials of the file.
     */
    private final GLTFMaterialWriter materials;

    /**
     * Destination of the data.
     */
    private final Accessors accessors;

    /**
     * Converter of the operations of nodes.
     */
    private final GLTFNodeTrackConverter nodeConverter;

    /**
     * Accessor of each array of times that has been written.
     */
    private final Map<FloatBuffer, Integer> inputs = new HashMap<>();

    /**
     * Indicates that a channel with a pointer has been written.
     */
    private boolean pointers;

    /**
     * Constructor.
     *
     * @param scene     scene whose animations are written.
     * @param nodes     nodes of the file, to which all the chunks have been added.
     * @param materials materials of the file, whose scene materials have been finished.
     * @param accessors destination of the data.
     * @throws IllegalArgumentException if an argument is null.
     */
    public GLTFAnimationWriter(final Scene scene, final GLTFSceneNodes nodes, final GLTFMaterialWriter materials,
                               final Accessors accessors) {
        if (scene == null || nodes == null || materials == null || accessors == null) {
            throw new IllegalArgumentException("scene, nodes, materials and accessors must not be null");
        }
        this.scene = scene;
        this.nodes = nodes;
        this.materials = materials;
        this.accessors = accessors;
        nodeConverter = new GLTFNodeTrackConverter(scene);
    }

    /**
     * Sets the materials of a scene in the writer of materials, with what their animations need: the largest emissive
     * value, to set the emissive strength, whether an animated opacity goes below 1, to blend the material, and which
     * factors are animated, so that they are written.
     *
     * @param materials  writer of materials, which must not have any material yet.
     * @param references references of the chunks to the scene that is written.
     * @param scene      scene that is written.
     * @throws IllegalArgumentException if an animation cannot be played.
     */
    public static void setSceneMaterials(final GLTFMaterialWriter materials, final SceneReferences references,
                                         final Scene scene) {
        final var sceneMaterials = references.materials();
        final var shared = IntStream.range(0, sceneMaterials.size()).mapToObj(references::sharedMaterial).toList();
        final var ranges = new MaterialRanges();
        for (final var animation : scene.getAnimations()) {
            ranges.add(scene, animation);
        }
        materials.setSceneMaterials(sceneMaterials, shared, ranges.peaks, ranges.translucent);
        materials.setAnimatedFactors(ranges.baseColors, ranges.emissiveColors);
    }

    /**
     * Writes the animations of the scene. An animation without channels is left out, and it is only reported as lost
     * if the scene has no vertex animations, whose duration it gives otherwise.
     *
     * @param lost set where {@link GeometryFeature#ANIMATIONS} is added for what is changed or left out and
     *             {@link GeometryFeature#MORPH_TARGETS} for weights of nodes without morphed meshes.
     * @return the animations.
     * @throws IOException              if the data cannot be written.
     * @throws IllegalArgumentException if an animation cannot be played or a value does not fit in a {@code float}.
     */
    public Result write(final Set<GeometryFeature> lost) throws IOException {
        final var result = new ArrayList<String>();
        for (final var animation : scene.getAnimations()) {
            // without channels it only gives the duration of the vertex animations, which are reported by the writer,
            // and a valid glTF animation needs channels
            if (animation.getChannels().isEmpty() && !scene.getVertexAnimations().isEmpty()) {
                continue;
            }
            final var entries = convert(animation, lost);
            if (entries.isEmpty()) {
                lost.add(GeometryFeature.ANIMATIONS);
            } else {
                hold(entries, (float) animation.getDuration());
                result.add(toJson(animation.getName(), entries));
            }
        }
        return new Result(List.copyOf(result), pointers);
    }

    /**
     * Converts the channels of an animation.
     *
     * @param animation animation.
     * @param lost      receives the features that cannot be written.
     * @return the tracks and their targets.
     */
    private List<Entry> convert(final Animation animation, final Set<GeometryFeature> lost) {
        final var sampler = new AnimationSampler(scene, animation);
        final var groups = new LinkedHashMap<Group, List<Integer>>();
        final var channels = animation.getChannels();
        for (var i = 0; i < channels.size(); i++) {
            final var channel = channels.get(i);
            final var type = channel.getTargetType();
            final var property = type == AnimationChannel.TargetType.NODE ? channel.getProperty() : null;
            groups.computeIfAbsent(new Group(type, channel.getTargetIndex(), property), key -> new ArrayList<>())
                    .add(i);
        }

        final var result = new ArrayList<Entry>();
        for (final var entry : groups.entrySet()) {
            final var index = entry.getKey().index();
            final var indices = entry.getValue().stream().mapToInt(Integer::intValue).toArray();
            switch (entry.getKey().type()) {
                case NODE -> addNode(result, sampler, entry.getKey().property(), index, indices, lost);
                case MATERIAL -> addMaterial(result, sampler, index, lost);
                default -> addCamera(result, sampler, index, lost);
            }
        }
        return result;
    }

    /**
     * Adds the tracks of one property of a node.
     *
     * @param result   tracks where they are added.
     * @param sampler  sampler of the animation.
     * @param property animated property.
     * @param node     index of the node.
     * @param indices  indices of the channels.
     * @param lost     receives the features that cannot be written.
     */
    private void addNode(final List<Entry> result, final AnimationSampler sampler,
                         final AnimationChannel.Property property, final int node, final int[] indices,
                         final Set<GeometryFeature> lost) {
        final var animation = sampler.getAnimation();
        final var duration = animation.getDuration();
        switch (property) {
            case OPERATION -> {
                final var tracks = nodeConverter.convert(animation, node, duration, lost);
                addNodeTrack(result, tracks.translation(), node, GLTFFormat.KEY_TRANSLATION);
                addNodeTrack(result, tracks.rotation(), node, GLTFFormat.KEY_ROTATION);
                addNodeTrack(result, tracks.scale(), node, GLTFFormat.KEY_SCALE);
            }
            case MORPH_WEIGHTS -> {
                final var targets = nodes.morphedNodesOf(node).stream()
                        .map(i -> nodeTarget(i, GLTFFormat.KEY_WEIGHTS)).toList();
                if (targets.isEmpty()) {
                    lost.add(GeometryFeature.MORPH_TARGETS);
                } else {
                    final var track = GLTFTrackConverter.convert(sampler, indices,
                            scene.getNode(node).getMorphWeights(), duration);
                    result.add(new Entry(track, targets, Data.WEIGHTS));
                }
            }
            case VISIBILITY -> {
                final var rest = new double[]{scene.getNode(node).isVisible() ? 1.0 : 0.0};
                result.add(new Entry(GLTFTrackConverter.convert(sampler, indices, rest, duration),
                        List.of(pointerTarget(NODES_POINTER + node + VISIBILITY_PROPERTY)), Data.VISIBILITY));
            }
            default -> {
                // a translation, a rotation or a scale, whose single channel gives all the values
                final var rest = new double[property.getComponentCount()];
                final var path = switch (property) {
                    case TRANSLATION -> GLTFFormat.KEY_TRANSLATION;
                    case ROTATION -> GLTFFormat.KEY_ROTATION;
                    default -> GLTFFormat.KEY_SCALE;
                };
                addNodeTrack(result, GLTFTrackConverter.convert(sampler, indices, rest, duration), node, path);
            }
        }
    }

    /**
     * Adds the tracks of the colours of a material, which animate all of its entries in the file.
     *
     * @param result  tracks where they are added.
     * @param sampler sampler of the animation.
     * @param index   index of the material in the scene.
     * @param lost    receives the features that cannot be written.
     */
    private void addMaterial(final List<Entry> result, final AnimationSampler sampler, final int index,
                             final Set<GeometryFeature> lost) {
        final var tracks = GLTFColorTrackConverter.convert(sampler, index, scene.getMaterials().get(index),
                materials.emissiveStrengthOf(index), lost);
        final var indices = materials.indicesOf(index);
        addPointerTrack(result, tracks.baseColor(),
                indices.stream().map(i -> MATERIALS_POINTER + i + BASE_COLOR_PROPERTY).toList());
        addPointerTrack(result, tracks.emissiveColor(),
                indices.stream().map(i -> MATERIALS_POINTER + i + EMISSIVE_PROPERTY).toList());
    }

    /**
     * Adds the tracks of a camera.
     *
     * @param result  tracks where they are added.
     * @param sampler sampler of the animation.
     * @param index   index of the camera.
     * @param lost    receives the features that cannot be written.
     */
    private void addCamera(final List<Entry> result, final AnimationSampler sampler, final int index,
                           final Set<GeometryFeature> lost) {
        for (final var camera : GLTFCameraWriter.tracks(sampler, index, scene.getCameras().get(index), lost)) {
            addPointerTrack(result, camera.track(),
                    List.of(CAMERAS_POINTER + index + SLASH + camera.property()));
        }
    }

    /**
     * Gives the first track a final keyframe at the duration, if all of them end before it.
     *
     * @param entries  tracks of an animation, which are not empty.
     * @param duration duration of the animation.
     */
    private static void hold(final List<Entry> entries, final float duration) {
        for (final var entry : entries) {
            final var times = entry.track().getTimes();
            if (times[times.length - 1] >= duration) {
                return;
            }
        }
        final var first = entries.getFirst();
        entries.set(0, new Entry(held(first.track(), duration), first.targets(), first.data()));
    }

    /**
     * Adds a keyframe that holds the last value of a track.
     *
     * @param track    track.
     * @param duration time of the new keyframe, after the last one.
     * @return the new track.
     */
    private static GLTFTrack held(final GLTFTrack track, final float duration) {
        final var components = track.getComponentCount();
        final var count = track.getKeyframeCount();
        final var times = Arrays.copyOf(track.getTimes(), count + 1);
        times[count] = duration;
        final var values = Arrays.copyOf(track.getValues(), (count + 1) * components);
        System.arraycopy(values, (count - 1) * components, values, count * components, components);
        float[] in = null;
        float[] out = null;
        if (track.getInterpolation() == GLTFTrack.Interpolation.CUBICSPLINE) {
            in = Arrays.copyOf(track.getInTangents(), values.length);
            out = Arrays.copyOf(track.getOutTangents(), values.length);
            // the tangent after the last keyframe was not used, and the new segment is constant
            Arrays.fill(out, (count - 1) * components, count * components, 0.0f);
        }
        return new GLTFTrack(track.getInterpolation(), components, track.isRotation(), times, values, in, out);
    }

    /**
     * Writes the data of the tracks of an animation and creates its JSON.
     *
     * @param name    name of the animation, or null.
     * @param entries tracks, which are not empty.
     * @return JSON of the animation.
     * @throws IOException if the data cannot be written.
     */
    private String toJson(final String name, final List<Entry> entries) throws IOException {
        final var channels = new ArrayList<String>();
        final var samplers = new ArrayList<String>();
        for (final var entry : entries) {
            final var input = input(entry.track().getTimes());
            final var output = output(entry);
            for (final var target : entry.targets()) {
                channels.add("{\"sampler\":" + samplers.size() + ",\"target\":" + target + CLOSE_BRACE);
            }
            samplers.add("{\"input\":" + input + ",\"output\":" + output + ",\"interpolation\":\""
                    + entry.track().getInterpolation().name() + END_OF_STRING_OBJECT);
        }
        final var json = new StringBuilder(OPEN_BRACE);
        if (name != null) {
            json.append("\"name\":").append(GLTFMaterialWriter.quote(name)).append(COMMA);
        }
        return json.append("\"channels\":[").append(String.join(COMMA, channels))
                .append("],\"samplers\":[").append(String.join(COMMA, samplers)).append("]}").toString();
    }

    /**
     * Gets the accessor of the times of a track, writing it the first time.
     *
     * @param times times of the keyframes.
     * @return index of the accessor.
     * @throws IOException if the data cannot be written.
     */
    private int input(final float[] times) throws IOException {
        final var key = FloatBuffer.wrap(times);
        var result = inputs.get(key);
        if (result == null) {
            result = accessors.floats(times, GLTFFormat.TYPE_SCALAR, times.length,
                    new float[]{times[0]}, new float[]{times[times.length - 1]});
            inputs.put(key, result);
        }
        return result;
    }

    /**
     * Writes the values of a track.
     *
     * @param entry the track.
     * @return index of the accessor.
     * @throws IOException if the data cannot be written.
     */
    private int output(final Entry entry) throws IOException {
        final var track = entry.track();
        final var values = interleaved(track);
        if (entry.data() == Data.VISIBILITY) {
            final var bytes = new byte[values.length];
            for (var i = 0; i < bytes.length; i++) {
                bytes[i] = (byte) values[i];
            }
            return accessors.bytes(bytes);
        }
        final var components = entry.data() == Data.WEIGHTS ? 1 : track.getComponentCount();
        final var type = switch (components) {
            case 1 -> GLTFFormat.TYPE_SCALAR;
            case RGB_LENGTH -> GLTFFormat.TYPE_VEC3;
            default -> GLTFFormat.TYPE_VEC4;
        };
        return accessors.floats(values, type, values.length / components, null, null);
    }

    /**
     * Gets the values of a track as glTF stores them: a cubic spline has the in-tangents, the values and the
     * out-tangents of each keyframe together.
     *
     * @param track the track.
     * @return the values.
     */
    private static float[] interleaved(final GLTFTrack track) {
        final var values = track.getValues();
        if (track.getInterpolation() != GLTFTrack.Interpolation.CUBICSPLINE) {
            return values;
        }
        final var in = track.getInTangents();
        final var out = track.getOutTangents();
        final var components = track.getComponentCount();
        final var result = new float[values.length * CUBIC_ELEMENTS];
        for (var offset = 0; offset < values.length; offset += components) {
            final var target = offset * CUBIC_ELEMENTS;
            System.arraycopy(in, offset, result, target, components);
            System.arraycopy(values, offset, result, target + components, components);
            System.arraycopy(out, offset, result, target + 2 * components, components);
        }
        return result;
    }

    /**
     * Adds a track of a property of a node that uses a path of the core specification.
     *
     * @param result tracks where it is added.
     * @param track  track, or null if nothing changes.
     * @param node   index of the node.
     * @param path   path.
     */
    private static void addNodeTrack(final List<Entry> result, final GLTFTrack track, final int node,
                                     final String path) {
        if (track != null) {
            result.add(new Entry(track, List.of(nodeTarget(node, path)), Data.VALUES));
        }
    }

    /**
     * Adds a track that uses pointers.
     *
     * @param result tracks where it is added.
     * @param track  track, or null if nothing changes.
     * @param paths  pointers of the properties that the track animates.
     */
    private void addPointerTrack(final List<Entry> result, final GLTFTrack track, final List<String> paths) {
        if (track != null) {
            result.add(new Entry(track, paths.stream().map(this::pointerTarget).toList(), Data.VALUES));
        }
    }

    /**
     * Creates the target of a channel of a pointer.
     *
     * @param pointer pointer.
     * @return JSON of the target.
     */
    private String pointerTarget(final String pointer) {
        pointers = true;
        return "{\"path\":\"" + GLTFFormat.PATH_POINTER + "\",\"extensions\":{\"" + GLTFFormat.EXT_ANIMATION_POINTER
                + "\":{\"pointer\":\"" + pointer + END_OF_STRING_OBJECT + "}}";
    }

    /**
     * Creates the target of a channel of a node.
     *
     * @param node index of the node in the file.
     * @param path path.
     * @return JSON of the target.
     */
    private static String nodeTarget(final int node, final String path) {
        return "{\"node\":" + node + ",\"path\":\"" + path + END_OF_STRING_OBJECT;
    }

    /**
     * Destination of the data of the animations.
     */
    public interface Accessors {

        /**
         * Writes floats and describes them with an accessor.
         *
         * @param values values.
         * @param type   type of the elements.
         * @param count  number of elements.
         * @param min    minimum of each component, or null.
         * @param max    maximum of each component, or null.
         * @return index of the accessor.
         * @throws IOException if the data cannot be written.
         */
        int floats(float[] values, String type, int count, float[] min, float[] max) throws IOException;

        /**
         * Writes unsigned bytes and describes them with a scalar accessor.
         *
         * @param values values.
         * @return index of the accessor.
         * @throws IOException if the data cannot be written.
         */
        int bytes(byte[] values) throws IOException;
    }

    /**
     * The animations of a document.
     *
     * @param animations JSON of each animation.
     * @param pointers   whether a channel uses {@code KHR_animation_pointer}.
     */
    public record Result(List<String> animations, boolean pointers) {
    }

    /**
     * Kind of the values of a track.
     */
    private enum Data {
        /**
         * One element of the type of the property for each value.
         */
        VALUES,
        /**
         * Morph weights, one scalar for each weight.
         */
        WEIGHTS,
        /**
         * Visibility, as bytes.
         */
        VISIBILITY
    }

    /**
     * Channels that are converted together.
     *
     * @param type     type of the target.
     * @param index    index of the target.
     * @param property property of a node, or null for materials and cameras.
     */
    private record Group(AnimationChannel.TargetType type, int index, AnimationChannel.Property property) {
    }

    /**
     * A track and what it animates.
     *
     * @param track   track.
     * @param targets JSON of the targets of its channels.
     * @param data    kind of its values.
     */
    private record Entry(GLTFTrack track, List<String> targets, Data data) {
    }

    /**
     * Ranges of the animated values of the materials.
     */
    private static final class MaterialRanges {

        /**
         * Largest animated emissive value of each material.
         */
        private final Map<Integer, Float> peaks = new HashMap<>();

        /**
         * Materials whose animated opacity goes below 1.
         */
        private final Set<Integer> translucent = new HashSet<>();

        /**
         * Materials whose base colour is animated.
         */
        private final Set<Integer> baseColors = new HashSet<>();

        /**
         * Materials whose emissive colour is animated.
         */
        private final Set<Integer> emissiveColors = new HashSet<>();

        /**
         * Adds the values of an animation.
         *
         * @param scene     scene.
         * @param animation animation.
         */
        private void add(final Scene scene, final Animation animation) {
            final var channels = animation.getChannels();
            final var materialChannels = channels.stream()
                    .filter(channel -> channel.getTargetType() == AnimationChannel.TargetType.MATERIAL).toList();
            if (materialChannels.isEmpty()) {
                return;
            }
            final var sampler = new AnimationSampler(scene, animation);
            // materials whose alpha comes from their base colour in this animation
            final var animatedAlpha = new HashSet<Integer>();
            for (var i = 0; i < channels.size(); i++) {
                final var channel = channels.get(i);
                final var index = channel.getTargetIndex();
                if (channel.getTargetType() != AnimationChannel.TargetType.MATERIAL) {
                    continue;
                }
                switch (channel.getProperty()) {
                    case EMISSIVE_COLOR -> {
                        emissiveColors.add(index);
                        peaks.merge(index, (float) range(sampler, i, 0, RGB_LENGTH)[1], Math::max);
                    }
                    case BASE_COLOR -> {
                        baseColors.add(index);
                        final var position = ALPHA - channel.getTarget().getFirstComponent();
                        if (position < channel.getComponentCount()) {
                            animatedAlpha.add(index);
                            addAlpha(index, range(sampler, i, position, 1)[0]);
                        }
                    }
                    // these can animate the base colour
                    case DIFFUSE_COLOR, OPACITY -> baseColors.add(index);
                    default -> {
                        // the other colours are not written
                    }
                }
            }
            for (var i = 0; i < channels.size(); i++) {
                final var channel = channels.get(i);
                if (channel.getProperty() == AnimationChannel.Property.OPACITY
                        && !animatedAlpha.contains(channel.getTargetIndex())
                        && usesOpacity(scene.getMaterials().get(channel.getTargetIndex()))) {
                    addAlpha(channel.getTargetIndex(), range(sampler, i, 0, 1)[0]);
                }
            }
        }

        /**
         * Records an animated alpha.
         *
         * @param material index of the material.
         * @param minimum  smallest alpha.
         */
        private void addAlpha(final int material, final double minimum) {
            if (minimum < 1.0) {
                translucent.add(material);
            }
        }

        /**
         * Indicates whether the alpha of the base colour of a material comes from its opacity.
         *
         * @param material material.
         * @return true if it does.
         */
        private static boolean usesOpacity(final Material material) {
            return !material.isBaseColorAlphaAvailable();
        }

        /**
         * Gets the smallest and largest values of some components of a channel while the animation plays.
         *
         * @param sampler sampler of the animation.
         * @param channel index of the channel.
         * @param first   first component.
         * @param count   number of components.
         * @return the minimum and the maximum.
         */
        private static double[] range(final AnimationSampler sampler, final int channel, final int first,
                                      final int count) {
            final var animation = sampler.getAnimation();
            final var duration = animation.getDuration();
            final var times = animation.getChannels().get(channel).getTimes();
            final var values = new double[animation.getChannels().get(channel).getComponentCount()];
            final var result = new double[]{Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY};
            for (var k = 0; k < times.length; k++) {
                final var from = times[k];
                final var to = times[Math.min(k + 1, times.length - 1)];
                for (var j = 0; j < SEGMENT_SAMPLES; j++) {
                    sampler.sampleChannel(channel,
                            Math.clamp(from + (to - from) * j / SEGMENT_SAMPLES, 0.0, duration), values, 0);
                    for (var c = first; c < Math.min(first + count, values.length); c++) {
                        result[0] = Math.min(result[0], values[c]);
                        result[1] = Math.max(result[1], values[c]);
                    }
                }
            }
            return result;
        }
    }
}
