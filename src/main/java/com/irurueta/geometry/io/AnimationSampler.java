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

import com.irurueta.geometry.Transform4x4;
import java.util.LinkedHashMap;

/**
 * Plays an {@link Animation} of a {@link Scene}: it evaluates the channels at a time in seconds and writes the result
 * into a {@link ScenePose}.
 * <p>
 * Only the nodes that have a channel are written, so the other nodes keep the local transform that they have in the
 * pose, although their global matrices change if one of their ancestors moves. A node that has a channel gets all of
 * its translation, rotation and scale: the properties without a channel take the value of the rest transform of the
 * scene, whatever the pose had. A rest transform given as a matrix or as a list of operations is decomposed into
 * those three properties.
 * <p>
 * Because nodes without channels are not written, call {@link ScenePose#reset()} before using a pose with the sampler
 * of another animation. Otherwise the nodes that only the previous animation moves stay where it left them.
 * <p>
 * Times given to a sampler are times of the animation. To play it over and over, turn the elapsed time into one of
 * them with {@link PlaybackMode}:
 * <pre>{@code
 * final var time = PlaybackMode.LOOP.toAnimationTime(elapsedSeconds, animation.getDuration());
 * sampler.sample(time, pose);
 * pose.getGlobalMatrices(matrices, 0);
 * }</pre>
 * <p>
 * All memory is allocated by the constructor, and no other method allocates any, except to report an error. The time
 * taken to sample depends on the number of channels, not on the number of nodes of the scene.
 * <p>
 * A sampler remembers where each channel was last evaluated, so instances are not safe for several threads: use one
 * sampler and one pose for each thread. The scene and the animation can be shared by all of them.
 * <p>
 * Matrices are 4x4 with their 16 values in column-major order, and quaternions are (a, b, c, d), scalar first.
 */
public final class AnimationSampler {

    /**
     * Number of values of the translation, rotation and scale of a node, stored in that order.
     */
    private static final int COMPONENTS_LENGTH = 10;

    /**
     * Position of the rotation in the components of a node.
     */
    private static final int ROTATION_OFFSET = 3;

    /**
     * Position of the scale in the components of a node.
     */
    private static final int SCALE_OFFSET = 7;

    /**
     * Bits of all the animated properties of a node, one per property.
     */
    private static final int ALL_PROPERTIES = (1 << AnimationChannel.Property.values().length) - 1;

    /**
     * Scene that is animated.
     */
    private final Scene scene;

    /**
     * Animation that is played.
     */
    private final Animation animation;

    /**
     * Evaluator of each channel.
     */
    private final AnimationChannel.Evaluator[] evaluators;

    /**
     * Position in {@link #values} where each channel writes its value.
     */
    private final int[] positions;

    /**
     * Indices of the animated nodes, without repetitions.
     */
    private final int[] nodes;

    /**
     * Translation (x, y, z), rotation quaternion (a, b, c, d), scalar first, and scale (x, y, z) of the animated
     * nodes, 10 values per node in the order of {@link #nodes}. Properties without a channel keep the rest value.
     */
    private final double[] values;

    /**
     * Creates a sampler of an animation of a scene. The animation does not need to be one of
     * {@link Scene#getAnimations()}, but the nodes of its channels must exist in the scene.
     *
     * @param scene     scene that is animated.
     * @param animation animation to play.
     * @throws IllegalArgumentException if an argument is null, a channel animates a node that the scene does not have,
     *                                  or the rest transform of an animated node cannot be decomposed into a
     *                                  translation, a rotation and a scale (for example, because it has shear or a
     *                                  scale is 0) and one of these three properties has no channel.
     */
    public AnimationSampler(final Scene scene, final Animation animation) {
        if (scene == null || animation == null) {
            throw new IllegalArgumentException("scene and animation must not be null");
        }
        this.scene = scene;
        this.animation = animation;

        final var channels = animation.getChannels();
        final var count = channels.size();
        evaluators = new AnimationChannel.Evaluator[count];
        positions = new int[count];

        // position of each animated node in the list of animated nodes, and properties that have a channel
        final var slots = new LinkedHashMap<Integer, Integer>();
        final var animated = new int[count];
        for (var i = 0; i < count; i++) {
            final var channel = channels.get(i);
            final var node = scene.getNode(channel.getTargetIndex()).getIndex();
            final int slot = slots.computeIfAbsent(node, key -> slots.size());
            final var property = channel.getProperty();
            animated[slot] |= 1 << property.ordinal();
            positions[i] = slot * COMPONENTS_LENGTH + offsetOf(property);
            evaluators[i] = channel.createEvaluator();
        }

        nodes = slots.keySet().stream().mapToInt(Integer::intValue).toArray();
        values = new double[nodes.length * COMPONENTS_LENGTH];
        for (var i = 0; i < nodes.length; i++) {
            loadRestTransform(nodes[i], animated[i], i * COMPONENTS_LENGTH);
        }
    }

    /**
     * Gets the scene that is animated.
     *
     * @return the scene.
     */
    public Scene getScene() {
        return scene;
    }

    /**
     * Gets the animation that is played.
     *
     * @return the animation.
     */
    public Animation getAnimation() {
        return animation;
    }

    /**
     * Sets in a pose the local transforms that the animated nodes have at a time. Channels hold their first value
     * before their first keyframe and their last value after their last keyframe.
     * <p>
     * Times can be given in any order: the result only depends on the time.
     *
     * @param time time of the animation in seconds. Infinite values are allowed.
     * @param pose pose of the scene of this sampler.
     * @throws IllegalArgumentException if the time is NaN, or the pose is null or belongs to another scene. The pose
     *                                  is not changed in that case.
     */
    public void sample(final double time, final ScenePose pose) {
        checkTime(time);
        // compared by identity, as ScenePose does
        if (pose == null || pose.getScene() != scene) {
            throw new IllegalArgumentException("pose must be a pose of the scene of this sampler");
        }

        for (var i = 0; i < evaluators.length; i++) {
            evaluators[i].evaluate(time, values, positions[i]);
        }
        for (var i = 0; i < nodes.length; i++) {
            final var position = i * COMPONENTS_LENGTH;
            pose.setLocalTransform(nodes[i], values, position, values, position + ROTATION_OFFSET,
                    values, position + SCALE_OFFSET);
        }
    }

    /**
     * Evaluates one channel of the animation, without changing any pose.
     *
     * @param channel index of the channel in {@link Animation#getChannels()}.
     * @param time    time of the animation in seconds. Infinite values are allowed.
     * @param result  array where the 3 values (x, y, z) of a translation or a scale, or the 4 values (a, b, c, d),
     *                scalar first, of a rotation are written.
     * @param offset  position of the array where the first value is written.
     * @throws IllegalArgumentException if there is no channel with the given index, the time is NaN, the array is
     *                                  null or the values do not fit in it. Nothing is written in that case.
     */
    public void sampleChannel(final int channel, final double time, final double[] result, final int offset) {
        if (channel < 0 || channel >= evaluators.length) {
            throw new IllegalArgumentException("there is no channel with index " + channel);
        }
        checkTime(time);
        final var length = animation.getChannels().get(channel).getProperty().getComponentCount();
        if (result == null || offset < 0 || offset > result.length - length) {
            throw new IllegalArgumentException(length + " values do not fit in the result at offset " + offset);
        }
        evaluators[channel].evaluate(time, result, offset);
    }

    /**
     * Writes into {@link #values} the translation, rotation and scale of the rest transform of a node.
     *
     * @param node     index of the node.
     * @param animated bits of the properties of the node that have a channel.
     * @param position position of the node in {@link #values}.
     * @throws IllegalArgumentException if the transform cannot be decomposed and a property has no channel.
     */
    private void loadRestTransform(final int node, final int animated, final int position) {
        final var transform = scene.getNode(node).getLocalTransform();
        if (transform.getComponents(values, position)) {
            return;
        }
        final var matrix = new double[Transform4x4.MATRIX_LENGTH];
        transform.getMatrix(matrix, 0);
        // nothing is written if the matrix cannot be decomposed, and then channels must give all the values
        if (!Transform4x4.decompose(matrix, 0, values, position, values, position + ROTATION_OFFSET,
                values, position + SCALE_OFFSET) && animated != ALL_PROPERTIES) {
            throw new IllegalArgumentException("the rest transform of node " + node
                    + " cannot be decomposed, so its translation, rotation and scale need a channel each");
        }
    }

    /**
     * Gets the position of a property in the components of a node.
     *
     * @param property the property.
     * @return position of its first value.
     */
    private static int offsetOf(final AnimationChannel.Property property) {
        return switch (property) {
            case TRANSLATION -> 0;
            case ROTATION -> ROTATION_OFFSET;
            case SCALE -> SCALE_OFFSET;
        };
    }

    /**
     * Checks that a time can be evaluated.
     *
     * @param time time in seconds.
     * @throws IllegalArgumentException if the time is NaN.
     */
    private static void checkTime(final double time) {
        if (Double.isNaN(time)) {
            throw new IllegalArgumentException("time must not be NaN");
        }
    }
}
