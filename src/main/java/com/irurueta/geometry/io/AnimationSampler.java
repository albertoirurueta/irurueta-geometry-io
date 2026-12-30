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
import java.util.List;

/**
 * Plays an {@link Animation} of a {@link Scene}: it evaluates the channels at a time in seconds and writes the result
 * into a {@link ScenePose}: transforms, visibility and morph target weights of nodes, colours of materials and
 * parameters of cameras.
 * <p>
 * Only what has a channel is written, so everything else keeps the value that it has in the pose.
 * <ul>
 * <li>A node that has a channel of translation, rotation or scale gets all three of them: those without a channel
 * take the value of the rest transform of the scene, whatever the pose had. A rest transform given as a matrix or as
 * a list of operations is decomposed into those three properties. Global matrices of the descendants of a node change
 * when it moves.</li>
 * <li>A node that has a channel of an operation of its rest transform, which must be a list of operations, gets the
 * local matrix given by that list, where the values without a channel are those of the rest transform, whatever the
 * pose had. Operations are not decomposed, so a rotation can turn more than half a turn between two keyframes. A node
 * cannot have channels of operations and of translation, rotation or scale in the same animation.</li>
 * <li>A channel of the visibility or of the morph target weights of a node does not touch its transform, which does
 * not need to be decomposed. A channel of weights sets those of its target: all the morph targets of its node, or some
 * of them, and then the others keep the value that they have in the pose.</li>
 * <li>A material only gets the colours and the opacity that have a channel, and a channel of some values of a colour
 * only changes those. A camera only gets the parameters that have a channel.</li>
 * </ul>
 * <p>
 * Values are not clamped. Cameras whose parameters stop being valid have no projection, see
 * {@link ScenePose#getProjectionMatrix(int, float[], int)}. A sampler never fails because of the values of a colour
 * or of a camera: if the interpolation of huge keyframes overflows, an infinite colour value is replaced by the
 * largest finite one, and a colour value that is not a number by 0, while a camera parameter that is not a number is
 * set to negative infinity, which gives no projection. Opacities, morph target weights and the values of operations
 * are made finite as colour values are. An operation whose values do not give a matrix, such as a rotation around a
 * null axis, is the identity.
 * <p>
 * Because what has no channel is not written, call {@link ScenePose#reset()} before using a pose with the sampler of
 * another animation. Otherwise whatever only the previous animation changes stays as it left it.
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
 * taken to sample depends on the number of channels, not on the size of the scene.
 * <p>
 * A sampler remembers where each channel was last evaluated, so instances are not safe for several threads: use one
 * sampler and one pose for each thread. The scene and the animation can be shared by all of them.
 * <p>
 * Matrices are 4x4 with their 16 values in column-major order, quaternions are (a, b, c, d), scalar first, and angles
 * are in radians.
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
     * Bits of the properties of the local transform of a node, one per property.
     */
    private static final int ALL_PROPERTIES = 1 << AnimationChannel.Property.TRANSLATION.ordinal()
            | 1 << AnimationChannel.Property.ROTATION.ordinal()
            | 1 << AnimationChannel.Property.SCALE.ordinal();

    /**
     * Offset of a property that is not part of the local transform of a node.
     */
    private static final int NOT_TRANSFORM = -1;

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
     * Indices of the nodes whose transform is animated, without repetitions.
     */
    private final int[] nodes;

    /**
     * Channels that do not animate the translation, rotation or scale of a node.
     */
    private final Output[] outputs;

    /**
     * Nodes whose operations are animated, without repetitions.
     */
    private final OperationNode[] operationNodes;

    /**
     * Matrix of the node with animated operations that is being computed.
     */
    private final double[] nodeMatrix = new double[Transform4x4.MATRIX_LENGTH];

    /**
     * Matrix of the animated operation that is being computed.
     */
    private final double[] operationMatrix = new double[Transform4x4.MATRIX_LENGTH];

    /**
     * Working array to compute the matrix of an operation.
     */
    private final double[] scratch = new double[TransformOperation.SCRATCH_LENGTH];

    /**
     * Translation (x, y, z), rotation quaternion (a, b, c, d), scalar first, and scale (x, y, z) of the nodes whose
     * transform is animated, 10 values per node in the order of {@link #nodes}, where properties without a channel keep
     * the rest value. They are followed by the values of all the operations of the nodes of {@link #operationNodes},
     * where values without a channel keep the rest value, and then by those of the channels of {@link #outputs} that
     * do not animate operations.
     */
    private final double[] values;

    /**
     * Creates a sampler of an animation of a scene. The animation does not need to be one of
     * {@link Scene#getAnimations()}, but the targets of its channels must exist in the scene.
     *
     * @param scene     scene that is animated.
     * @param animation animation to play.
     * @throws IllegalArgumentException if an argument is null, a channel animates a node, material or camera that the
     *                                  scene does not have, a property of another type of camera, a number of
     *                                  morph weights that is not the number of morph targets of its node, morph
     *                                  weights that are not in its node or an
     *                                  operation that the rest transform of its node does not have, a node has
     *                                  channels of operations and of translation, rotation or scale, or the rest
     *                                  transform of a node cannot be decomposed into a translation, a rotation and a
     *                                  scale (for example, because it has shear or a scale is 0), some of these three
     *                                  properties have a channel and some do not.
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

        // position of each node in the list of nodes with an animated transform, and properties that have a channel
        final var slots = new LinkedHashMap<Integer, Integer>();
        final var animated = new int[count];
        // position of each node in the list of nodes with animated operations
        final var operationSlots = new LinkedHashMap<Integer, Integer>();
        var otherCount = 0;
        for (var i = 0; i < count; i++) {
            final var channel = channels.get(i);
            Scene.checkTarget(channel, scene.getNodeCount(), scene.getMaterials().size(), scene.getCameras(),
                    node -> scene.getNode(node).getMorphTargetCount(),
                    node -> scene.getNode(node).getLocalTransform());
            final var property = channel.getProperty();
            final var offset = transformOffsetOf(property);
            if (offset == NOT_TRANSFORM) {
                otherCount++;
                if (property == AnimationChannel.Property.OPERATION) {
                    operationSlots.computeIfAbsent(channel.getTargetIndex(), key -> operationSlots.size());
                }
            } else {
                final int slot = slots.computeIfAbsent(channel.getTargetIndex(), key -> slots.size());
                animated[slot] |= 1 << property.ordinal();
                positions[i] = slot * COMPONENTS_LENGTH + offset;
            }
            evaluators[i] = channel.createEvaluator();
        }

        nodes = slots.keySet().stream().mapToInt(Integer::intValue).toArray();
        outputs = new Output[otherCount];
        operationNodes = new OperationNode[operationSlots.size()];
        var length = nodes.length * COMPONENTS_LENGTH;
        for (final var entry : operationSlots.entrySet()) {
            final int node = entry.getKey();
            if (slots.containsKey(node)) {
                throw new IllegalArgumentException("node " + node
                        + " cannot have channels of operations and of translation, rotation or scale");
            }
            final var operationNode = new OperationNode(node,
                    scene.getNode(node).getLocalTransform().getOperations(), length);
            operationNodes[entry.getValue()] = operationNode;
            length += operationNode.getLength();
        }
        var output = 0;
        for (var i = 0; i < count; i++) {
            final var channel = channels.get(i);
            final var property = channel.getProperty();
            if (transformOffsetOf(property) == NOT_TRANSFORM) {
                final var target = channel.getTarget();
                final var componentCount = channel.getComponentCount();
                if (property == AnimationChannel.Property.OPERATION) {
                    positions[i] = operationNodes[operationSlots.get(target.getIndex())]
                            .animate(target.getOperation(), target.getFirstComponent());
                } else {
                    positions[i] = length;
                    length += componentCount;
                }
                outputs[output] = new Output(target, positions[i], componentCount);
                output++;
            }
        }

        values = new double[length];
        for (var i = 0; i < nodes.length; i++) {
            loadRestTransform(nodes[i], animated[i], i * COMPONENTS_LENGTH);
        }
        for (final var operationNode : operationNodes) {
            operationNode.load(values);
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
     * Sets in a pose the values that the animated nodes, materials and cameras have at a time. Channels hold their first
     * value before their first keyframe and their last value after their last keyframe.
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
        for (var i = 0; i < outputs.length; i++) {
            apply(outputs[i], pose);
        }
        // after the outputs, which make the values of the operations finite
        for (var i = 0; i < operationNodes.length; i++) {
            apply(operationNodes[i], pose);
        }
    }

    /**
     * Evaluates one channel of the animation, without changing any pose.
     *
     * @param channel index of the channel in {@link Animation#getChannels()}.
     * @param time    time of the animation in seconds. Infinite values are allowed.
     * @param result  array where the {@link AnimationChannel#getComponentCount()} values of the channel are written:
     *                for example, (x, y, z) for a translation or a scale, (a, b, c, d), scalar first, for a rotation,
     *                or one weight for each morph target.
     * @param offset  position of the array where the first value is written.
     * @throws IllegalArgumentException if there is no channel with the given index, the time is NaN, the array is
     *                                  null or the values do not fit in it. Nothing is written in that case.
     */
    public void sampleChannel(final int channel, final double time, final double[] result, final int offset) {
        if (channel < 0 || channel >= evaluators.length) {
            throw new IllegalArgumentException("there is no channel with index " + channel);
        }
        checkTime(time);
        final var length = animation.getChannels().get(channel).getComponentCount();
        if (result == null || offset < 0 || offset > result.length - length) {
            throw new IllegalArgumentException(length + " values do not fit in the result at offset " + offset);
        }
        evaluators[channel].evaluate(time, result, offset);
    }

    /**
     * Writes into a pose the value of a channel that does not animate the translation, rotation or scale of a node.
     * The values of an operation are only made finite, because the matrix of its node is computed afterwards.
     *
     * @param output what the channel animates and where its value is.
     * @param pose   pose of the scene of this sampler.
     */
    private void apply(final Output output, final ScenePose pose) {
        final var target = output.target();
        final var property = target.getProperty();
        final var position = output.position();
        switch (property.getTargetType()) {
            case NODE -> {
                if (property == AnimationChannel.Property.VISIBILITY) {
                    pose.setLocalVisible(target.getIndex(), values[position] != 0.0);
                } else {
                    makeFinite(position, output.length());
                    if (property == AnimationChannel.Property.MORPH_WEIGHTS) {
                        if (target.getComponentCount() == 0) {
                            pose.setMorphWeights(target.getIndex(), values, position);
                        } else {
                            pose.setMorphWeightRange(target.getIndex(), target.getFirstComponent(), output.length(),
                                    values, position);
                        }
                    }
                }
            }
            case MATERIAL -> {
                makeFinite(position, output.length());
                pose.setMaterialColorComponents(target.getIndex(), property, target.getFirstComponent(),
                        output.length(), values, position);
            }
            // a camera
            default -> {
                final var value = values[position];
                pose.setCameraParameter(target.getIndex(), property,
                        Double.isNaN(value) ? Double.NEGATIVE_INFINITY : value);
            }
        }
    }

    /**
     * Computes the local matrix of a node with animated operations and writes it into a pose.
     *
     * @param operationNode the node.
     * @param pose          pose of the scene of this sampler.
     */
    private void apply(final OperationNode operationNode, final ScenePose pose) {
        NodeTransform.IDENTITY.getMatrix(nodeMatrix, 0);
        final var operations = operationNode.operations;
        for (var i = 0; i < operations.size(); i++) {
            var matrix = operationNode.matrices;
            var offset = i * Transform4x4.MATRIX_LENGTH;
            if (operationNode.animated[i]) {
                TransformOperation.computeMatrix(operations.get(i).getType(), values, operationNode.positions[i],
                        operationMatrix, 0, scratch);
                matrix = operationMatrix;
                offset = 0;
            }
            Transform4x4.multiply(nodeMatrix, 0, matrix, offset, nodeMatrix, 0);
        }
        pose.setLocalMatrix(operationNode.node, nodeMatrix, 0);
    }

    /**
     * Replaces the values of a range of {@link #values} that are not finite.
     *
     * @param position position of the first value.
     * @param length   number of values.
     */
    private void makeFinite(final int position, final int length) {
        final var end = position + length;
        for (var i = position; i < end; i++) {
            values[i] = toFinite(values[i]);
        }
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
     * @return position of its first value, or {@link #NOT_TRANSFORM} if the property is not a translation, a rotation
     * or a scale.
     */
    private static int transformOffsetOf(final AnimationChannel.Property property) {
        return switch (property) {
            case TRANSLATION -> 0;
            case ROTATION -> ROTATION_OFFSET;
            case SCALE -> SCALE_OFFSET;
            default -> NOT_TRANSFORM;
        };
    }

    /**
     * Replaces a value that is not finite.
     *
     * @param value the value.
     * @return the value, the largest finite value with the same sign if it is infinite, or 0 if it is not a number.
     */
    private static double toFinite(final double value) {
        return Double.isNaN(value) ? 0.0 : Math.clamp(value, -Double.MAX_VALUE, Double.MAX_VALUE);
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

    /**
     * A channel that does not animate the translation, rotation or scale of a node.
     *
     * @param target   what the channel animates.
     * @param position position of the value of the channel in {@link #values}.
     * @param length   number of values of the channel.
     */
    private record Output(AnimationTarget target, int position, int length) {
    }

    /**
     * A node whose operations are animated.
     */
    private static final class OperationNode {

        /**
         * Index of the node.
         */
        private final int node;

        /**
         * Operations of the rest transform of the node.
         */
        private final List<TransformOperation> operations;

        /**
         * Position in {@link #values} of the first value of each operation.
         */
        private final int[] positions;

        /**
         * Whether each operation has a channel.
         */
        private final boolean[] animated;

        /**
         * Matrices of the operations at rest, 16 values each, which are used by those without a channel.
         */
        private final double[] matrices;

        /**
         * Number of values of all the operations.
         */
        private final int length;

        /**
         * Constructor.
         *
         * @param node       index of the node.
         * @param operations operations of the rest transform of the node.
         * @param position   position in {@link #values} of the first value of the first operation.
         */
        private OperationNode(final int node, final List<TransformOperation> operations, final int position) {
            this.node = node;
            this.operations = operations;
            final var count = operations.size();
            positions = new int[count];
            animated = new boolean[count];
            matrices = new double[count * Transform4x4.MATRIX_LENGTH];
            var next = position;
            for (var i = 0; i < count; i++) {
                final var operation = operations.get(i);
                positions[i] = next;
                operation.getMatrix(matrices, i * Transform4x4.MATRIX_LENGTH);
                next += TransformOperation.getValueCount(operation.getType());
            }
            length = next - position;
        }

        /**
         * Gets the number of values of all the operations.
         *
         * @return number of values.
         */
        private int getLength() {
            return length;
        }

        /**
         * Marks an operation as animated by a channel.
         *
         * @param operation      position of the operation in the list.
         * @param firstComponent first value of the operation that the channel animates.
         * @return position in {@link #values} where the channel writes its first value.
         */
        private int animate(final int operation, final int firstComponent) {
            animated[operation] = true;
            return positions[operation] + firstComponent;
        }

        /**
         * Writes the rest values of all the operations.
         *
         * @param values array where values are written.
         */
        private void load(final double[] values) {
            for (var i = 0; i < positions.length; i++) {
                operations.get(i).copyValues(values, positions[i]);
            }
        }
    }
}
