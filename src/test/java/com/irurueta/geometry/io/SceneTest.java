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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Tests of {@link Scene}.
 */
class SceneTest {

    /**
     * Number of nodes of the sample scene.
     */
    private static final int NODE_COUNT = 5;

    /**
     * Index of the first root of the sample scene.
     */
    private static final int FIRST_ROOT = 0;

    /**
     * Index of the second root of the sample scene.
     */
    private static final int SECOND_ROOT = 2;

    /**
     * Number of nodes of the long chain.
     */
    private static final int CHAIN_LENGTH = 100_000;

    /**
     * Number of threads that read a scene.
     */
    private static final int THREADS = 4;

    /**
     * Times that each thread reads the scene.
     */
    private static final int REPETITIONS = 100;

    /**
     * Sum of the indices of the nodes of the sample scene.
     */
    private static final int INDEX_SUM = 10;

    /**
     * Negative parent index other than {@link Scene#NO_PARENT}.
     */
    private static final int NEGATIVE_PARENT = -2;

    /**
     * Number of nodes of the second scene built by a reused builder.
     */
    private static final int REUSED_NODE_COUNT = 3;

    /**
     * Time of the only keyframe of the sample channels.
     */
    private static final double KEYFRAME_TIME = 1.0;

    /**
     * Component of the translation of the only keyframe of the sample channels.
     */
    private static final double TRANSLATION_COMPONENT = 2.0;

    /**
     * The builder returns consecutive indices.
     */
    @Test
    void addNode_whenNodesAreAdded_returnsConsecutiveIndices() {
        final var builder = new Scene.Builder();

        final var first = builder.addNode(null, Scene.NO_PARENT, NodeTransform.IDENTITY);
        final var second = builder.addNode(null, first, NodeTransform.IDENTITY);

        assertEquals(0, first);
        assertEquals(1, second);
    }

    /**
     * A parent that has not been added is rejected and no node is added.
     *
     * @param parent invalid parent of the second node.
     */
    @ParameterizedTest
    @ValueSource(ints = {NEGATIVE_PARENT, 1, 2, Integer.MIN_VALUE, Integer.MAX_VALUE})
    void addNode_whenParentIsNotAdded_throwsIllegalArgumentException(final int parent) {
        final var builder = new Scene.Builder();
        builder.addNode(null, Scene.NO_PARENT, NodeTransform.IDENTITY);

        assertThrows(IllegalArgumentException.class,
                () -> builder.addNode(null, parent, NodeTransform.IDENTITY));
        assertEquals(1, builder.build().getNodeCount());
    }

    /**
     * A null transform is rejected and no node is added.
     */
    @Test
    void addNode_whenLocalTransformIsNull_throwsIllegalArgumentException() {
        final var builder = new Scene.Builder();

        assertThrows(IllegalArgumentException.class, () -> builder.addNode(null, Scene.NO_PARENT, null));
        assertEquals(0, builder.build().getNodeCount());
    }

    /**
     * A builder without nodes gives an empty scene.
     */
    @Test
    void build_whenNoNodes_returnsEmptyScene() {
        final var scene = new Scene.Builder().build();

        assertEquals(0, scene.getNodeCount());
        assertEquals(List.of(), scene.getNodes());
        assertEquals(List.of(), scene.getRootNodes());
    }

    /**
     * Using a builder again does not change the scenes it has built.
     */
    @Test
    void build_whenBuilderIsReused_keepsPreviousScene() {
        final var builder = new Scene.Builder();
        final var root = builder.addNode(null, Scene.NO_PARENT, NodeTransform.IDENTITY);
        final var first = builder.build();

        builder.addNode(null, root, NodeTransform.IDENTITY);
        builder.addNode(null, Scene.NO_PARENT, NodeTransform.IDENTITY);
        final var second = builder.build();

        assertEquals(1, first.getNodeCount());
        assertEquals(1, first.getRootNodes().size());
        assertEquals(List.of(), first.getNode(root).getChildren());
        assertEquals(REUSED_NODE_COUNT, second.getNodeCount());
        assertEquals(2, second.getRootNodes().size());
        assertEquals(1, second.getNode(root).getChildren().size());
        assertNotSame(first.getNode(root), second.getNode(root));
    }

    /**
     * A chain of many nodes can be built and walked.
     */
    @Test
    void build_whenHierarchyIsVeryDeep_returnsAllNodes() {
        final var builder = new Scene.Builder();
        var parent = Scene.NO_PARENT;
        for (var i = 0; i < CHAIN_LENGTH; i++) {
            parent = builder.addNode(null, parent, NodeTransform.IDENTITY);
        }

        final var scene = builder.build();

        assertEquals(CHAIN_LENGTH, scene.getNodeCount());
        assertEquals(1, scene.getRootNodes().size());
        var depth = 1;
        for (var node = scene.getNode(CHAIN_LENGTH - 1); node.getParent() != null; node = node.getParent()) {
            assertSame(node, node.getParent().getChildren().getFirst());
            depth++;
        }
        assertEquals(CHAIN_LENGTH, depth);
    }

    /**
     * Nodes are sorted by index.
     */
    @Test
    void getNodes_whenSceneHasNodes_returnsThemSortedByIndex() {
        final var scene = createScene();

        final var nodes = scene.getNodes();

        assertEquals(NODE_COUNT, scene.getNodeCount());
        assertEquals(NODE_COUNT, nodes.size());
        for (var i = 0; i < NODE_COUNT; i++) {
            assertEquals(i, nodes.get(i).getIndex());
            assertSame(nodes.get(i), scene.getNode(i));
        }
    }

    /**
     * The list of nodes cannot be changed.
     */
    @Test
    void getNodes_whenListIsChanged_throwsUnsupportedOperationException() {
        final var nodes = createScene().getNodes();

        assertThrows(UnsupportedOperationException.class, nodes::removeFirst);
    }

    /**
     * Roots are the nodes without a parent, in order.
     */
    @Test
    void getRootNodes_whenSeveralRoots_returnsThemSortedByIndex() {
        final var scene = createScene();

        final var roots = scene.getRootNodes();

        assertEquals(List.of(scene.getNode(FIRST_ROOT), scene.getNode(SECOND_ROOT)), roots);
    }

    /**
     * The list of roots cannot be changed.
     */
    @Test
    void getRootNodes_whenListIsChanged_throwsUnsupportedOperationException() {
        final var roots = createScene().getRootNodes();

        assertThrows(UnsupportedOperationException.class, roots::removeFirst);
    }

    /**
     * There is no node out of the range of indices.
     *
     * @param index invalid index.
     */
    @ParameterizedTest
    @ValueSource(ints = {-1, NODE_COUNT, Integer.MIN_VALUE, Integer.MAX_VALUE})
    void getNode_whenIndexIsInvalid_throwsIllegalArgumentException(final int index) {
        final var scene = createScene();

        assertThrows(IllegalArgumentException.class, () -> scene.getNode(index));
    }

    /**
     * Several threads see the same hierarchy.
     *
     * @throws InterruptedException if the test is interrupted.
     * @throws ExecutionException   if a thread fails.
     */
    @Test
    void getNode_whenSeveralThreadsRead_allSeeTheSameScene() throws InterruptedException, ExecutionException {
        final var scene = createScene();
        final Callable<Integer> task = () -> {
            var sum = 0;
            for (var i = 0; i < REPETITIONS; i++) {
                for (final var root : scene.getRootNodes()) {
                    sum += root.getIndex();
                    for (final var child : root.getChildren()) {
                        sum += child.getIndex();
                        for (final var grandChild : child.getChildren()) {
                            sum += grandChild.getIndex();
                        }
                    }
                }
            }
            return sum;
        };
        final var tasks = new ArrayList<Callable<Integer>>();
        for (var i = 0; i < THREADS; i++) {
            tasks.add(task);
        }

        try (final var executor = Executors.newFixedThreadPool(THREADS)) {
            for (final var result : executor.invokeAll(tasks)) {
                assertEquals(INDEX_SUM * REPETITIONS, result.get());
            }
        }
        assertNull(scene.getNode(FIRST_ROOT).getParent());
    }

    /**
     * A scene has no animations unless they are added.
     */
    @Test
    void getAnimations_whenNoneIsAdded_returnsEmptyList() {
        final var scene = createScene();

        assertEquals(List.of(), scene.getAnimations());
    }

    /**
     * Animations are returned in the order in which they were added, with consecutive indices.
     */
    @Test
    void getAnimations_whenSeveralAreAdded_returnsThemInOrderOfAddition() {
        final var builder = new Scene.Builder();
        final var root = builder.addNode(null, Scene.NO_PARENT, NodeTransform.IDENTITY);
        final var child = builder.addNode(null, root, NodeTransform.IDENTITY);
        final var first = createAnimation("second by name", child);
        final var second = createAnimation("first by name", root);

        final var firstIndex = builder.addAnimation(first);
        final var secondIndex = builder.addAnimation(second);
        final var scene = builder.build();

        assertEquals(0, firstIndex);
        assertEquals(1, secondIndex);
        assertEquals(List.of(first, second), scene.getAnimations());
    }

    /**
     * An animation without channels can be added to a scene without nodes.
     */
    @Test
    void addAnimation_whenAnimationHasNoChannels_addsIt() {
        final var builder = new Scene.Builder();
        final var animation = new Animation(null, List.of());

        builder.addAnimation(animation);

        assertEquals(List.of(animation), builder.build().getAnimations());
    }

    /**
     * The list of animations cannot be changed.
     */
    @Test
    void getAnimations_whenListIsChanged_throwsUnsupportedOperationException() {
        final var builder = new Scene.Builder();
        builder.addAnimation(new Animation(null, List.of()));
        final var animations = builder.build().getAnimations();

        assertThrows(UnsupportedOperationException.class, animations::removeFirst);
    }

    /**
     * A null animation is rejected and nothing is added.
     */
    @Test
    void addAnimation_whenAnimationIsNull_throwsIllegalArgumentException() {
        final var builder = new Scene.Builder();

        assertThrows(IllegalArgumentException.class, () -> builder.addAnimation(null));
        assertEquals(List.of(), builder.build().getAnimations());
    }

    /**
     * An animation with a channel of a node that has not been added is rejected and nothing is added.
     *
     * @param node index of a node that does not exist.
     */
    @ParameterizedTest
    @ValueSource(ints = {1, 2, Integer.MAX_VALUE})
    void addAnimation_whenNodeIsNotAdded_throwsIllegalArgumentException(final int node) {
        final var builder = new Scene.Builder();
        final var root = builder.addNode(null, Scene.NO_PARENT, NodeTransform.IDENTITY);
        final var animation = new Animation(null, List.of(createChannel(root), createChannel(node)));

        assertThrows(IllegalArgumentException.class, () -> builder.addAnimation(animation));
        assertEquals(List.of(), builder.build().getAnimations());
    }

    /**
     * Adding animations to a builder again does not change the scenes it has built.
     */
    @Test
    void build_whenAnimationsAreAddedAfterBuilding_keepsPreviousAnimations() {
        final var builder = new Scene.Builder();
        final var root = builder.addNode(null, Scene.NO_PARENT, NodeTransform.IDENTITY);
        final var firstAnimation = createAnimation(null, root);
        builder.addAnimation(firstAnimation);
        final var first = builder.build();

        final var secondAnimation = createAnimation(null, root);
        builder.addAnimation(secondAnimation);
        final var second = builder.build();

        assertEquals(List.of(firstAnimation), first.getAnimations());
        assertEquals(List.of(firstAnimation, secondAnimation), second.getAnimations());
    }

    /**
     * Creates a scene with two roots. Node 1 is a child of node 0, node 3 of node 2 and node 4 of node 1.
     *
     * @return the scene.
     */
    private static Scene createScene() {
        final var builder = new Scene.Builder();
        final var first = builder.addNode("first", Scene.NO_PARENT, NodeTransform.IDENTITY);
        final var child = builder.addNode("child", first, NodeTransform.IDENTITY);
        final var second = builder.addNode("second", Scene.NO_PARENT, NodeTransform.IDENTITY);
        builder.addNode(null, second, NodeTransform.IDENTITY);
        builder.addNode("grandChild", child, NodeTransform.IDENTITY);
        return builder.build();
    }

    /**
     * Creates an animation with one channel.
     *
     * @param name name of the animation, or null.
     * @param node index of the animated node.
     * @return the animation.
     */
    private static Animation createAnimation(final String name, final int node) {
        return new Animation(name, List.of(createChannel(node)));
    }

    /**
     * Creates a channel that translates a node.
     *
     * @param node index of the animated node.
     * @return the channel.
     */
    private static AnimationChannel createChannel(final int node) {
        return AnimationChannel.step(node, AnimationChannel.Property.TRANSLATION, new double[]{KEYFRAME_TIME},
                new double[]{TRANSLATION_COMPONENT, TRANSLATION_COMPONENT, TRANSLATION_COMPONENT});
    }
}
