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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.irurueta.geometry.Transform4x4;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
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
     * Vertical field of view of the sample perspective camera in radians.
     */
    private static final double FIELD_OF_VIEW = 1.0;

    /**
     * Half size of the sample orthographic camera.
     */
    private static final double HALF_SIZE = 2.0;

    /**
     * Near plane of the sample cameras.
     */
    private static final double NEAR = 0.1;

    /**
     * Far plane of the sample cameras.
     */
    private static final double FAR = 10.0;

    /**
     * Base colour of a material, as red, green, blue and opacity.
     */
    private static final float[] MATERIAL_BASE_COLOR = {0.125f, 0.25f, 0.5f, 0.75f};

    /**
     * Emissive colour of a material.
     */
    private static final float[] MATERIAL_EMISSIVE_COLOR = {2.0f, 3.0f, 4.0f};

    /**
     * Ambient colour of a material.
     */
    private static final short[] MATERIAL_AMBIENT_COLOR = {0, 51, 102};

    /**
     * Diffuse colour of a material.
     */
    private static final short[] MATERIAL_DIFFUSE_COLOR = {153, 204, 255};

    /**
     * Specular colour of a material, with a component over the maximum.
     */
    private static final short[] MATERIAL_SPECULAR_COLOR = {255, 0, 510};

    /**
     * Index of a node that has not been added to a builder of two nodes.
     */
    private static final int MISSING_NODE = 2;

    /**
     * A number of morph targets larger than the number of weights of the test channels.
     */
    private static final int MORE_TARGETS = 3;

    /**
     * Morph weights of a node with two morph targets.
     */
    private static final double[] MORPH_WEIGHTS = {0.25, -1.5};

    /**
     * Other morph weights of a node with two morph targets.
     */
    private static final double[] OTHER_MORPH_WEIGHTS = {0.5, 0.75};

    /**
     * Transparency of a material.
     */
    private static final short TRANSPARENCY = 25;

    /**
     * Opacity of a material with {@link #TRANSPARENCY}.
     */
    private static final double OPACITY = 0.75;

    /**
     * Index of the node with operations of the builder with operations.
     */
    private static final int OPERATIONS_NODE = 0;

    /**
     * Number of times that a scene is closed.
     */
    private static final int CLOSE_COUNT = 2;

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
     * A scene has no cameras nor materials unless they are added.
     */
    @Test
    void getCameras_whenNoneIsAdded_returnsEmptyLists() {
        final var scene = createScene();

        assertEquals(List.of(), scene.getCameras());
        assertEquals(List.of(), scene.getMaterials());
    }

    /**
     * Cameras are returned in order of addition, and the same instance can be added twice.
     */
    @Test
    void getCameras_whenSeveralAreAdded_returnsThemInOrderOfAddition() {
        final var builder = new Scene.Builder();
        final var perspective = createPerspectiveCamera();
        final var orthographic = createOrthographicCamera();

        assertEquals(0, builder.addCamera(orthographic));
        assertEquals(1, builder.addCamera(perspective));
        assertEquals(2, builder.addCamera(orthographic));

        assertEquals(List.of(orthographic, perspective, orthographic), builder.build().getCameras());
    }

    /**
     * The list of cameras cannot be changed.
     */
    @Test
    void getCameras_whenListIsChanged_throwsUnsupportedOperationException() {
        final var builder = new Scene.Builder();
        builder.addCamera(createPerspectiveCamera());
        final var cameras = builder.build().getCameras();

        assertThrows(UnsupportedOperationException.class, cameras::removeFirst);
    }

    /**
     * A null camera is rejected and nothing is added.
     */
    @Test
    void addCamera_whenCameraIsNull_throwsIllegalArgumentException() {
        final var builder = new Scene.Builder();

        assertThrows(IllegalArgumentException.class, () -> builder.addCamera(null));
        assertEquals(List.of(), builder.build().getCameras());
    }

    /**
     * Materials are returned in order of addition and are the instances given.
     */
    @Test
    void getMaterials_whenSeveralAreAdded_returnsSameInstancesInOrderOfAddition() {
        final var builder = new Scene.Builder();
        final var first = new Material();
        final var second = new Material();

        assertEquals(0, builder.addMaterial(first));
        assertEquals(1, builder.addMaterial(second));
        final var materials = builder.build().getMaterials();

        assertSame(first, materials.get(0));
        assertSame(second, materials.get(1));
    }

    /**
     * The list of materials cannot be changed.
     */
    @Test
    void getMaterials_whenListIsChanged_throwsUnsupportedOperationException() {
        final var builder = new Scene.Builder();
        builder.addMaterial(new Material());
        final var materials = builder.build().getMaterials();

        assertThrows(UnsupportedOperationException.class, materials::removeFirst);
    }

    /**
     * Materials with the same contents are different materials.
     */
    @Test
    void getMaterialIndex_whenMaterialsAreEqual_comparesByIdentity() {
        final var builder = new Scene.Builder();
        final var first = new Material();
        final var second = new Material();
        builder.addMaterial(first);
        builder.addMaterial(second);

        final var scene = builder.build();

        assertEquals(0, scene.getMaterialIndex(first));
        assertEquals(1, scene.getMaterialIndex(second));
        assertEquals(-1, scene.getMaterialIndex(new Material()));
        assertEquals(-1, scene.getMaterialIndex(null));
    }

    /**
     * A null material and an instance added twice are rejected and nothing is added.
     */
    @Test
    void addMaterial_whenNullOrAlreadyAdded_throwsIllegalArgumentException() {
        final var builder = new Scene.Builder();
        final var material = new Material();
        builder.addMaterial(material);

        assertThrows(IllegalArgumentException.class, () -> builder.addMaterial(null));
        assertThrows(IllegalArgumentException.class, () -> builder.addMaterial(material));
        assertEquals(1, builder.build().getMaterials().size());
    }

    /**
     * The camera of a node can be removed.
     */
    @Test
    void setNodeCamera_whenNoCamera_removesCamera() {
        final var builder = new Scene.Builder();
        final var node = builder.addNode(null, Scene.NO_PARENT, NodeTransform.IDENTITY);
        builder.setNodeCamera(node, builder.addCamera(createPerspectiveCamera()));

        builder.setNodeCamera(node, Scene.NO_CAMERA);

        assertNull(builder.build().getNode(node).getCamera());
    }

    /**
     * Cameras can only be set to nodes that exist, and only cameras that exist can be set.
     *
     * @param index index that is neither a node nor a camera.
     */
    @ParameterizedTest
    @ValueSource(ints = {NEGATIVE_PARENT, 1, Integer.MIN_VALUE, Integer.MAX_VALUE})
    void setNodeCamera_whenIndexIsInvalid_throwsIllegalArgumentException(final int index) {
        final var builder = new Scene.Builder();
        final var node = builder.addNode(null, Scene.NO_PARENT, NodeTransform.IDENTITY);
        final var camera = builder.addCamera(createPerspectiveCamera());

        assertThrows(IllegalArgumentException.class, () -> builder.setNodeCamera(index, camera));
        assertThrows(IllegalArgumentException.class, () -> builder.setNodeCamera(node, index));
        assertEquals(Scene.NO_CAMERA, builder.build().getNode(node).getCameraIndex());
    }

    /**
     * Visibility can only be set to nodes that exist.
     *
     * @param node index of a node that does not exist.
     */
    @ParameterizedTest
    @ValueSource(ints = {-1, 1, Integer.MIN_VALUE, Integer.MAX_VALUE})
    void setNodeVisible_whenNodeIsNotAdded_throwsIllegalArgumentException(final int node) {
        final var builder = new Scene.Builder();
        builder.addNode(null, Scene.NO_PARENT, NodeTransform.IDENTITY);

        assertThrows(IllegalArgumentException.class, () -> builder.setNodeVisible(node, false));
    }

    /**
     * Cameras, materials and properties of nodes set after building do not change the scenes already built.
     */
    @Test
    void build_whenCamerasAndMaterialsChangeAfterBuilding_keepsPreviousScene() {
        final var builder = new Scene.Builder();
        final var node = builder.addNode(null, Scene.NO_PARENT, NodeTransform.IDENTITY);
        final var first = builder.build();

        final var material = new Material();
        builder.addMaterial(material);
        builder.setNodeCamera(node, builder.addCamera(createPerspectiveCamera()));
        builder.setNodeVisible(node, false);
        final var second = builder.build();

        assertEquals(List.of(), first.getCameras());
        assertEquals(List.of(), first.getMaterials());
        assertEquals(-1, first.getMaterialIndex(material));
        assertTrue(first.getNode(node).isVisible());
        assertNull(first.getNode(node).getCamera());
        assertFalse(second.getNode(node).isVisible());
        assertEquals(0, second.getNode(node).getCameraIndex());
        assertEquals(0, second.getMaterialIndex(material));
    }

    /**
     * Channels of nodes, materials and cameras that exist are accepted.
     *
     * @param property animated property.
     */
    @ParameterizedTest
    @EnumSource(value = AnimationChannel.Property.class, mode = EnumSource.Mode.EXCLUDE,
            names = {"MORPH_WEIGHTS", "OPERATION"})
    void addAnimation_whenTargetExists_addsAnimation(final AnimationChannel.Property property) {
        final var builder = createBuilderWithTargets();
        // only a horizontal camera has a horizontal field of view
        final var target = property == AnimationChannel.Property.HORIZONTAL_FIELD_OF_VIEW
                ? builder.addCamera(createHorizontalCamera()) : cameraTarget(property);
        final var animation = new Animation(null, List.of(createChannel(target, property)));

        builder.addAnimation(animation);

        assertEquals(List.of(animation), builder.build().getAnimations());
    }

    /**
     * Channels of nodes, materials and cameras that do not exist are rejected.
     *
     * @param property animated property.
     */
    @ParameterizedTest
    @EnumSource(value = AnimationChannel.Property.class, mode = EnumSource.Mode.EXCLUDE,
            names = {"MORPH_WEIGHTS", "OPERATION"})
    void addAnimation_whenTargetDoesNotExist_throwsIllegalArgumentException(
            final AnimationChannel.Property property) {
        final var builder = createBuilderWithTargets();
        final var animation = new Animation(null, List.of(createChannel(2, property)));

        assertThrows(IllegalArgumentException.class, () -> builder.addAnimation(animation));
        assertEquals(List.of(), builder.build().getAnimations());
    }

    /**
     * A property of the other type of camera is rejected.
     *
     * @param property property of one type of camera only.
     */
    @ParameterizedTest
    @EnumSource(value = AnimationChannel.Property.class,
            names = {"VERTICAL_FIELD_OF_VIEW", "ASPECT_RATIO", "HALF_WIDTH", "HALF_HEIGHT"})
    void addAnimation_whenCameraIsOfOtherType_throwsIllegalArgumentException(
            final AnimationChannel.Property property) {
        final var builder = createBuilderWithTargets();
        final var animation = new Animation(null,
                List.of(createChannel(1 - cameraTarget(property), property)));

        assertThrows(IllegalArgumentException.class, () -> builder.addAnimation(animation));
    }

    /**
     * Colours that are not available are zeros, except the base colour, which is opaque white.
     */
    @Test
    void copyRestColors_whenColorsAreNotAvailable_returnsDefaults() {
        final var builder = new Scene.Builder();
        builder.addMaterial(new Material());
        final var colors = new double[Scene.MATERIAL_COLOR_VALUES];
        final var available = new boolean[Scene.MATERIAL_COLORS];

        builder.build().copyRestColors(colors, available);

        assertArrayEquals(new double[]{1.0, 1.0, 1.0, 1.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0,
                0.0}, colors);
        assertArrayEquals(new boolean[Scene.MATERIAL_COLORS], available);
    }

    /**
     * Rest colours are those of each material when the scene is built, with Phong colours divided by 255, and changing
     * a material afterwards does not change them.
     */
    @Test
    void copyRestColors_whenMaterialChangesAfterBuilding_returnsColorsAtBuildTime() {
        final var builder = new Scene.Builder();
        builder.addMaterial(new Material());
        final var material = new Material();
        builder.addMaterial(material);
        material.setBaseColor(MATERIAL_BASE_COLOR[0], MATERIAL_BASE_COLOR[1], MATERIAL_BASE_COLOR[2],
                MATERIAL_BASE_COLOR[3]);
        material.setEmissiveColor(MATERIAL_EMISSIVE_COLOR[0], MATERIAL_EMISSIVE_COLOR[1], MATERIAL_EMISSIVE_COLOR[2]);
        material.setAmbientColor(MATERIAL_AMBIENT_COLOR[0], MATERIAL_AMBIENT_COLOR[1], MATERIAL_AMBIENT_COLOR[2]);
        material.setDiffuseColor(MATERIAL_DIFFUSE_COLOR[0], MATERIAL_DIFFUSE_COLOR[1], MATERIAL_DIFFUSE_COLOR[2]);
        material.setSpecularColor(MATERIAL_SPECULAR_COLOR[0], MATERIAL_SPECULAR_COLOR[1], MATERIAL_SPECULAR_COLOR[2]);
        final var scene = builder.build();

        material.setBaseColor(1.0f, 1.0f, 1.0f, 1.0f);
        material.setDiffuseColor((short) 1, (short) 1, (short) 1);
        final var colors = new double[2 * Scene.MATERIAL_COLOR_VALUES];
        final var available = new boolean[2 * Scene.MATERIAL_COLORS];
        scene.copyRestColors(colors, available);

        assertArrayEquals(new double[]{
                1.0, 1.0, 1.0, 1.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0,
                0.125, 0.25, 0.5, 0.75, 2.0, 3.0, 4.0, 0.0, 0.2, 0.4, 0.6, 0.8, 1.0, 1.0, 0.0, 2.0}, colors);
        assertArrayEquals(new boolean[]{false, false, false, false, false, true, true, true, true, true}, available);
    }

    /**
     * The opacity at rest is the complement of the transparency of a material, and 1 and not available without one.
     */
    @Test
    void copyRestOpacities_whenMaterialHasTransparency_returnsItsOpacity() {
        final var builder = new Scene.Builder();
        final var material = new Material();
        material.setTransparency(TRANSPARENCY);
        builder.addMaterial(material);
        builder.addMaterial(new Material());
        final var scene = builder.build();
        final var opacities = new double[2];
        final var opacitiesAvailable = new boolean[2];
        final var colors = new double[2 * Scene.MATERIAL_COLOR_VALUES];
        final var available = new boolean[2 * Scene.MATERIAL_COLORS];

        scene.copyRestOpacities(opacities, opacitiesAvailable);
        scene.copyRestColors(colors, available);

        assertArrayEquals(new double[]{OPACITY, 1.0}, opacities);
        assertArrayEquals(new boolean[]{true, false}, opacitiesAvailable);
        // the transparency does not change the base colour
        assertEquals(1.0, colors[Scene.BASE_COLOR_OFFSET + 3]);
        assertFalse(available[0]);
    }

    /**
     * Horizontal cameras only have the horizontal field of view, and the other cameras do not have it.
     *
     * @param camera   index of a camera of the builder with targets, where 2 is a horizontal camera.
     * @param property a property that the camera does not have.
     */
    @ParameterizedTest
    @CsvSource({"2,VERTICAL_FIELD_OF_VIEW", "2,HALF_WIDTH", "2,HALF_HEIGHT", "0,HORIZONTAL_FIELD_OF_VIEW",
        "1,HORIZONTAL_FIELD_OF_VIEW"})
    void addAnimation_whenCameraDoesNotHaveTheFieldOfView_throwsIllegalArgumentException(
            final int camera, final AnimationChannel.Property property) {
        final var builder = createBuilderWithTargets();
        builder.addCamera(createHorizontalCamera());
        final var animation = new Animation(null, List.of(createChannel(camera, property)));

        assertThrows(IllegalArgumentException.class, () -> builder.addAnimation(animation));
        assertEquals(List.of(), builder.build().getAnimations());
    }

    /**
     * A horizontal camera has an aspect ratio and near and far planes, as other perspective cameras.
     *
     * @param property a property of perspective cameras of both types.
     */
    @ParameterizedTest
    @EnumSource(value = AnimationChannel.Property.class, names = {"ASPECT_RATIO", "NEAR", "FAR"})
    void addAnimation_whenHorizontalCameraHasProperty_addsAnimation(final AnimationChannel.Property property) {
        final var builder = createBuilderWithTargets();
        final var camera = builder.addCamera(createHorizontalCamera());
        final var animation = new Animation(null, List.of(createChannel(camera, property)));

        builder.addAnimation(animation);

        assertEquals(List.of(animation), builder.build().getAnimations());
    }

    /**
     * All the values of an operation, or its last one, can be animated, and a sampler accepts the animation.
     *
     * @param first first animated value.
     * @param count number of animated values.
     */
    @ParameterizedTest
    @CsvSource({"0,3", "2,1"})
    void addAnimation_whenOperationHasTheValues_addsAnimation(final int first, final int count) {
        final var builder = createBuilderWithOperations();
        final var animation = createOperationAnimation(OPERATIONS_NODE, 0, first, count);

        builder.addAnimation(animation);

        final var scene = builder.build();
        assertEquals(List.of(animation), scene.getAnimations());
        assertSame(animation, new AnimationSampler(scene, animation).getAnimation());
    }

    /**
     * Operations that do not exist, values that they do not have and nodes without operations are rejected, both by
     * the builder and by a sampler.
     *
     * @param node      index of the node.
     * @param operation position of the operation.
     * @param first     first animated value.
     * @param count     number of animated values.
     */
    @ParameterizedTest
    @CsvSource({"0,1,0,1", "0,0,3,1", "0,0,2,2", "0,0,0,4", "1,0,0,1", "2,0,0,1", "3,0,0,1"})
    void addAnimation_whenOperationTargetIsWrong_throwsIllegalArgumentException(
            final int node, final int operation, final int first, final int count) {
        final var builder = createBuilderWithOperations();
        final var animation = createOperationAnimation(node, operation, first, count);
        final var scene = builder.build();

        assertThrows(IllegalArgumentException.class, () -> builder.addAnimation(animation));
        assertThrows(IllegalArgumentException.class, () -> new AnimationSampler(scene, animation));
        assertEquals(List.of(), builder.build().getAnimations());
    }

    /**
     * A scene has no skins unless they are added.
     */
    @Test
    void getSkins_whenNoneIsAdded_returnsEmptyList() {
        final var scene = createScene();

        assertEquals(List.of(), scene.getSkins());
    }

    /**
     * Skins are returned in order of addition with consecutive indices, and the same instance can be added twice.
     */
    @Test
    void getSkins_whenSeveralAreAdded_returnsThemInOrderOfAddition() {
        final var builder = new Scene.Builder();
        final var root = builder.addNode(null, Scene.NO_PARENT, NodeTransform.IDENTITY);
        final var child = builder.addNode(null, root, NodeTransform.IDENTITY);
        final var first = createSkin(SceneSkin.NO_SKELETON_ROOT, child);
        final var second = createSkin(root, root, child);

        assertEquals(0, builder.addSkin(first));
        assertEquals(1, builder.addSkin(second));
        assertEquals(2, builder.addSkin(first));

        assertEquals(List.of(first, second, first), builder.build().getSkins());
    }

    /**
     * The list of skins cannot be changed.
     */
    @Test
    void getSkins_whenListIsChanged_throwsUnsupportedOperationException() {
        final var builder = new Scene.Builder();
        final var root = builder.addNode(null, Scene.NO_PARENT, NodeTransform.IDENTITY);
        builder.addSkin(createSkin(root, root));
        final var skins = builder.build().getSkins();

        assertThrows(UnsupportedOperationException.class, skins::removeFirst);
    }

    /**
     * A null skin is rejected and nothing is added.
     */
    @Test
    void addSkin_whenSkinIsNull_throwsIllegalArgumentException() {
        final var builder = new Scene.Builder();

        assertThrows(IllegalArgumentException.class, () -> builder.addSkin(null));
        assertEquals(List.of(), builder.build().getSkins());
    }

    /**
     * A skin with a joint that is a node that has not been added is rejected and nothing is added.
     *
     * @param node index of a node that does not exist.
     */
    @ParameterizedTest
    @ValueSource(ints = {MISSING_NODE, Integer.MAX_VALUE})
    void addSkin_whenJointIsNotAdded_throwsIllegalArgumentException(final int node) {
        final var builder = new Scene.Builder();
        final var root = builder.addNode(null, Scene.NO_PARENT, NodeTransform.IDENTITY);
        builder.addNode(null, root, NodeTransform.IDENTITY);
        final var skin = createSkin(root, root, node);

        assertThrows(IllegalArgumentException.class, () -> builder.addSkin(skin));
        assertEquals(List.of(), builder.build().getSkins());
    }

    /**
     * A skin whose skeleton root has not been added is rejected and nothing is added.
     *
     * @param skeletonRoot index of a node that does not exist.
     */
    @ParameterizedTest
    @ValueSource(ints = {MISSING_NODE, Integer.MAX_VALUE})
    void addSkin_whenSkeletonRootIsNotAdded_throwsIllegalArgumentException(final int skeletonRoot) {
        final var builder = new Scene.Builder();
        final var root = builder.addNode(null, Scene.NO_PARENT, NodeTransform.IDENTITY);
        builder.addNode(null, root, NodeTransform.IDENTITY);
        final var skin = createSkin(skeletonRoot, root);

        assertThrows(IllegalArgumentException.class, () -> builder.addSkin(skin));
        assertEquals(List.of(), builder.build().getSkins());
    }

    /**
     * Adding skins to a builder again does not change the scenes it has built.
     */
    @Test
    void build_whenSkinsAreAddedAfterBuilding_keepsPreviousSkins() {
        final var builder = new Scene.Builder();
        final var root = builder.addNode(null, Scene.NO_PARENT, NodeTransform.IDENTITY);
        final var firstSkin = createSkin(root, root);
        builder.addSkin(firstSkin);
        final var first = builder.build();

        final var secondSkin = createSkin(SceneSkin.NO_SKELETON_ROOT, root);
        builder.addSkin(secondSkin);
        final var second = builder.build();

        assertEquals(List.of(firstSkin), first.getSkins());
        assertEquals(List.of(firstSkin, secondSkin), second.getSkins());
    }

    /**
     * A node has no morph targets unless its weights are set.
     */
    @Test
    void setNodeMorphWeights_whenNotCalled_nodeHasNoMorphTargets() {
        final var node = createBuilderWithTargets().build().getNode(0);

        assertEquals(0, node.getMorphTargetCount());
        assertArrayEquals(new double[0], node.getMorphWeights());
    }

    /**
     * Weights are copied when they are set and when they are got.
     */
    @Test
    void setNodeMorphWeights_whenArraysAreChanged_keepsWeights() {
        final var builder = createBuilderWithTargets();
        final var weights = MORPH_WEIGHTS.clone();
        builder.setNodeMorphWeights(0, weights);
        weights[0] = 1.0;
        final var node = builder.build().getNode(0);

        node.getMorphWeights()[1] = 1.0;

        assertEquals(MORPH_WEIGHTS.length, node.getMorphTargetCount());
        assertArrayEquals(MORPH_WEIGHTS, node.getMorphWeights());
    }

    /**
     * Null and empty weights remove the morph targets of a node.
     */
    @Test
    void setNodeMorphWeights_whenNullOrEmpty_removesMorphTargets() {
        final var builder = createBuilderWithTargets();
        builder.setNodeMorphWeights(0, MORPH_WEIGHTS);
        builder.setNodeMorphWeights(0, null);
        final var first = builder.build();
        builder.setNodeMorphWeights(0, MORPH_WEIGHTS);
        builder.setNodeMorphWeights(0, new double[0]);
        final var second = builder.build();

        assertEquals(0, first.getNode(0).getMorphTargetCount());
        assertEquals(0, second.getNode(0).getMorphTargetCount());
    }

    /**
     * Setting weights again does not change the scenes already built.
     */
    @Test
    void build_whenMorphWeightsChangeAfterBuilding_keepsPreviousWeights() {
        final var builder = createBuilderWithTargets();
        builder.setNodeMorphWeights(0, MORPH_WEIGHTS);
        final var first = builder.build();
        builder.setNodeMorphWeights(0, OTHER_MORPH_WEIGHTS);
        final var second = builder.build();

        assertArrayEquals(MORPH_WEIGHTS, first.getNode(0).getMorphWeights());
        assertArrayEquals(OTHER_MORPH_WEIGHTS, second.getNode(0).getMorphWeights());
    }

    /**
     * Weights of a node that has not been added are rejected.
     *
     * @param node index of a node that does not exist.
     */
    @ParameterizedTest
    @ValueSource(ints = {-1, MISSING_NODE, Integer.MAX_VALUE})
    void setNodeMorphWeights_whenNodeIsNotAdded_throwsIllegalArgumentException(final int node) {
        final var builder = createBuilderWithTargets();

        assertThrows(IllegalArgumentException.class, () -> builder.setNodeMorphWeights(node, MORPH_WEIGHTS));
    }

    /**
     * A weight that is not finite is rejected and the previous weights are kept.
     *
     * @param weight a value that is not finite.
     */
    @ParameterizedTest
    @ValueSource(doubles = {Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY})
    void setNodeMorphWeights_whenWeightIsNotFinite_throwsIllegalArgumentException(final double weight) {
        final var builder = createBuilderWithTargets();
        builder.setNodeMorphWeights(0, MORPH_WEIGHTS);
        final var weights = new double[]{0.0, weight};

        assertThrows(IllegalArgumentException.class, () -> builder.setNodeMorphWeights(0, weights));
        assertArrayEquals(MORPH_WEIGHTS, builder.build().getNode(0).getMorphWeights());
    }

    /**
     * Setting the camera or the visibility of a node keeps its weights, and setting its weights keeps its camera and
     * visibility.
     */
    @Test
    void setNodeMorphWeights_whenCameraAndVisibilityAreSet_keepsAll() {
        final var builder = createBuilderWithTargets();
        builder.setNodeMorphWeights(0, MORPH_WEIGHTS);
        builder.setNodeCamera(0, 1);
        builder.setNodeVisible(0, false);
        final var first = builder.build().getNode(0);
        builder.setNodeMorphWeights(0, OTHER_MORPH_WEIGHTS);
        final var second = builder.build().getNode(0);

        assertArrayEquals(MORPH_WEIGHTS, first.getMorphWeights());
        assertEquals(1, second.getCameraIndex());
        assertFalse(second.isVisible());
        assertArrayEquals(OTHER_MORPH_WEIGHTS, second.getMorphWeights());
    }

    /**
     * A channel with one weight per morph target of its node is accepted.
     */
    @Test
    void addAnimation_whenMorphWeightsMatchTargets_addsAnimation() {
        final var builder = createBuilderWithTargets();
        builder.setNodeMorphWeights(0, MORPH_WEIGHTS);
        final var animation = createMorphAnimation(0, MORPH_WEIGHTS.length);

        builder.addAnimation(animation);

        assertEquals(List.of(animation), builder.build().getAnimations());
    }

    /**
     * A channel with a number of weights other than the number of morph targets of its node is rejected, also for a
     * node without morph targets.
     *
     * @param targets number of morph targets of the node.
     */
    @ParameterizedTest
    @ValueSource(ints = {0, 1, MORE_TARGETS})
    void addAnimation_whenMorphWeightsDoNotMatchTargets_throwsIllegalArgumentException(final int targets) {
        final var builder = createBuilderWithTargets();
        builder.setNodeMorphWeights(0, new double[targets]);
        final var animation = createMorphAnimation(0, MORPH_WEIGHTS.length);

        assertThrows(IllegalArgumentException.class, () -> builder.addAnimation(animation));
        assertEquals(List.of(), builder.build().getAnimations());
    }

    /**
     * A channel of weights of a node that has not been added is rejected.
     */
    @Test
    void addAnimation_whenMorphNodeIsNotAdded_throwsIllegalArgumentException() {
        final var builder = createBuilderWithTargets();
        final var animation = createMorphAnimation(MISSING_NODE, MORPH_WEIGHTS.length);

        assertThrows(IllegalArgumentException.class, () -> builder.addAnimation(animation));
        assertEquals(List.of(), builder.build().getAnimations());
    }

    /**
     * The number of weights of an animated node cannot be changed, and the previous weights are kept.
     *
     * @param targets new number of morph targets of the node.
     */
    @ParameterizedTest
    @ValueSource(ints = {0, 1, MORE_TARGETS})
    void setNodeMorphWeights_whenAnimatedCountChanges_throwsIllegalArgumentException(final int targets) {
        final var builder = createBuilderWithTargets();
        builder.setNodeMorphWeights(0, MORPH_WEIGHTS);
        builder.addAnimation(createMorphAnimation(0, MORPH_WEIGHTS.length));
        final var weights = new double[targets];

        assertThrows(IllegalArgumentException.class, () -> builder.setNodeMorphWeights(0, weights));
        assertArrayEquals(MORPH_WEIGHTS, builder.build().getNode(0).getMorphWeights());
    }

    /**
     * The values of the weights of an animated node can be changed, and so can the weights of other nodes.
     */
    @Test
    void setNodeMorphWeights_whenAnimatedCountIsKept_setsWeights() {
        final var builder = createBuilderWithTargets();
        final var other = builder.addNode(null, 0, NodeTransform.IDENTITY);
        builder.setNodeMorphWeights(0, MORPH_WEIGHTS);
        builder.addAnimation(createAnimation(null, 0));
        builder.addAnimation(createMorphAnimation(0, MORPH_WEIGHTS.length));

        builder.setNodeMorphWeights(0, OTHER_MORPH_WEIGHTS);
        builder.setNodeMorphWeights(other, new double[1]);
        final var scene = builder.build();

        assertArrayEquals(OTHER_MORPH_WEIGHTS, scene.getNode(0).getMorphWeights());
        assertEquals(1, scene.getNode(other).getMorphTargetCount());
    }

    /**
     * A channel of some weights of a node that are in it is accepted.
     */
    @Test
    void addAnimation_whenSomeMorphWeightsAreInTheNode_addsAnimation() {
        final var builder = createBuilderWithTargets();
        builder.setNodeMorphWeights(0, MORPH_WEIGHTS);
        final var animation = createPartialMorphAnimation(0, 1, MORPH_WEIGHTS.length - 1);

        builder.addAnimation(animation);

        assertEquals(List.of(animation), builder.build().getAnimations());
    }

    /**
     * A channel of weights that are not in its node is rejected, also for a node without morph targets.
     *
     * @param first first animated weight.
     * @param count number of animated weights.
     */
    @ParameterizedTest
    @CsvSource({"0, 3", "1, 2", "2, 1", "2147483646, 1"})
    void addAnimation_whenSomeMorphWeightsAreNotInTheNode_throwsIllegalArgumentException(final int first,
                                                                                         final int count) {
        final var builder = createBuilderWithTargets();
        builder.setNodeMorphWeights(0, MORPH_WEIGHTS);
        final var animation = createPartialMorphAnimation(0, first, count);
        final var withoutTargets = createPartialMorphAnimation(1, 0, 1);

        assertThrows(IllegalArgumentException.class, () -> builder.addAnimation(animation));
        assertThrows(IllegalArgumentException.class, () -> builder.addAnimation(withoutTargets));
    }

    /**
     * Weights of a node can change while the weights that are animated stay in it, and not otherwise.
     */
    @Test
    void setNodeMorphWeights_whenSomeWeightsAreAnimated_requiresThemToStay() {
        final var builder = createBuilderWithTargets();
        builder.setNodeMorphWeights(0, MORPH_WEIGHTS);
        builder.addAnimation(createPartialMorphAnimation(0, 1, 1));
        final var more = new double[MORE_TARGETS];
        final var fewer = new double[1];

        builder.setNodeMorphWeights(0, more);

        assertThrows(IllegalArgumentException.class, () -> builder.setNodeMorphWeights(0, fewer));
        assertEquals(MORE_TARGETS, builder.build().getNode(0).getMorphTargetCount());
    }

    /**
     * Vertex animations are returned with the indices of their order of addition, in a list that cannot be changed.
     */
    @Test
    void getVertexAnimations_whenAdded_returnsThemInOrder() {
        final var first = createVertexAnimation(createFrames());
        final var second = createVertexAnimation(createFrames());
        final var builder = new Scene.Builder();

        assertEquals(0, builder.addVertexAnimation(first));
        assertEquals(1, builder.addVertexAnimation(second));
        final var animations = builder.build().getVertexAnimations();

        assertEquals(List.of(first, second), animations);
        assertThrows(UnsupportedOperationException.class, () -> animations.add(first));
    }

    /**
     * A null vertex animation is rejected and nothing is added.
     */
    @Test
    void addVertexAnimation_whenNull_throwsIllegalArgumentException() {
        final var builder = new Scene.Builder();

        assertThrows(IllegalArgumentException.class, () -> builder.addVertexAnimation(null));
        assertEquals(List.of(), builder.build().getVertexAnimations());
    }

    /**
     * Closing the scene closes every vertex animation, and the getters still work.
     */
    @Test
    void close_whenVertexAnimations_closesAllOfThem() {
        final var firstFrames = createFrames();
        final var secondFrames = createFrames();
        final var builder = new Scene.Builder();
        builder.addVertexAnimation(createVertexAnimation(firstFrames));
        builder.addVertexAnimation(createVertexAnimation(secondFrames));
        final var scene = builder.build();

        scene.close();

        verify(firstFrames).close();
        verify(secondFrames).close();
        assertEquals(CLOSE_COUNT, scene.getVertexAnimations().size());
        assertEquals(1, scene.getVertexAnimations().get(0).getPositionFrameCount());
    }

    /**
     * A scene can be closed twice, as its frames allow it.
     */
    @Test
    void close_whenCalledTwice_doesNotFail() {
        final var frames = createFrames();
        final var builder = new Scene.Builder();
        builder.addVertexAnimation(createVertexAnimation(frames));
        final var scene = builder.build();

        scene.close();
        scene.close();

        verify(frames, times(CLOSE_COUNT)).close();
    }

    /**
     * Closing a scene without vertex animations changes nothing.
     */
    @Test
    void close_whenNoVertexAnimations_keepsScene() {
        final var scene = createScene();

        scene.close();

        assertEquals(List.of(), scene.getVertexAnimations());
        assertEquals(NODE_COUNT, scene.getNodeCount());
    }

    /**
     * A failure closing a vertex animation does not stop closing the others, and it is thrown afterwards with the
     * later failures as suppressed ones.
     */
    @Test
    void close_whenSomeFramesFail_closesAllAndThrowsFirstFailure() {
        final var firstFailure = new IllegalStateException();
        final var secondFailure = new IllegalStateException();
        final var firstFrames = createFrames();
        final var secondFrames = createFrames();
        final var lastFrames = createFrames();
        doThrow(firstFailure).when(firstFrames).close();
        doThrow(secondFailure).when(secondFrames).close();
        final var builder = new Scene.Builder();
        builder.addVertexAnimation(createVertexAnimation(firstFrames));
        builder.addVertexAnimation(createVertexAnimation(secondFrames));
        builder.addVertexAnimation(createVertexAnimation(lastFrames));
        final var scene = builder.build();

        final var failure = assertThrows(IllegalStateException.class, scene::close);

        assertSame(firstFailure, failure);
        assertArrayEquals(new Throwable[]{secondFailure}, failure.getSuppressed());
        verify(lastFrames).close();
    }

    /**
     * The same failure thrown twice is not suppressed by itself.
     */
    @Test
    void close_whenSameFailureIsRepeated_throwsIt() {
        final var expected = new IllegalStateException();
        final var frames = createFrames();
        doThrow(expected).when(frames).close();
        final var builder = new Scene.Builder();
        builder.addVertexAnimation(createVertexAnimation(frames));
        builder.addVertexAnimation(createVertexAnimation(frames));
        final var scene = builder.build();

        final var failure = assertThrows(IllegalStateException.class, scene::close);

        assertSame(expected, failure);
        assertEquals(0, failure.getSuppressed().length);
    }

    /**
     * Creates a builder with one node, one material, a perspective camera (index 0) and an orthographic one
     * (index 1). There is nothing with index 2.
     *
     * @return the builder.
     */
    private static Scene.Builder createBuilderWithTargets() {
        final var builder = new Scene.Builder();
        builder.addNode(null, Scene.NO_PARENT, NodeTransform.IDENTITY);
        builder.addMaterial(new Material());
        builder.addCamera(createPerspectiveCamera());
        builder.addCamera(createOrthographicCamera());
        return builder;
    }

    /**
     * Gets the index of the target of a property in the builder with targets.
     *
     * @param property the property.
     * @return 1 for the properties of orthographic cameras only, 0 otherwise.
     */
    private static int cameraTarget(final AnimationChannel.Property property) {
        return property == AnimationChannel.Property.HALF_WIDTH
                || property == AnimationChannel.Property.HALF_HEIGHT ? 1 : 0;
    }

    /**
     * Creates a builder whose node {@link #OPERATIONS_NODE} has a list with one translation, followed by a node with
     * a translation, rotation and scale, one with a matrix and one with an empty list of operations.
     *
     * @return the builder.
     */
    private static Scene.Builder createBuilderWithOperations() {
        final var builder = new Scene.Builder();
        final var translation = TransformOperation.translation(null, TRANSLATION_COMPONENT, TRANSLATION_COMPONENT,
                TRANSLATION_COMPONENT);
        builder.addNode(null, Scene.NO_PARENT, NodeTransform.ofOperations(List.of(translation)));
        builder.addNode(null, Scene.NO_PARENT, NodeTransform.IDENTITY);
        final var matrix = new double[Transform4x4.MATRIX_LENGTH];
        NodeTransform.IDENTITY.getMatrix(matrix, 0);
        builder.addNode(null, Scene.NO_PARENT, NodeTransform.ofMatrix(matrix));
        builder.addNode(null, Scene.NO_PARENT, NodeTransform.ofOperations(List.of()));
        return builder;
    }

    /**
     * Creates an animation with one channel of one keyframe of an operation.
     *
     * @param node      index of the node.
     * @param operation position of the operation.
     * @param first     first animated value.
     * @param count     number of animated values.
     * @return the animation.
     */
    private static Animation createOperationAnimation(final int node, final int operation, final int first,
                                                      final int count) {
        return new Animation(null, List.of(AnimationChannel.step(
                AnimationTarget.ofOperation(node, operation, first, count), new double[]{KEYFRAME_TIME},
                new double[count])));
    }

    /**
     * Creates a horizontal perspective camera.
     *
     * @return the camera.
     */
    private static SceneCamera createHorizontalCamera() {
        return SceneCamera.perspectiveHorizontal(null, FIELD_OF_VIEW, NEAR, FAR);
    }

    /**
     * Creates a perspective camera.
     *
     * @return the camera.
     */
    private static SceneCamera createPerspectiveCamera() {
        return SceneCamera.perspective(null, FIELD_OF_VIEW, NEAR, FAR);
    }

    /**
     * Creates an orthographic camera.
     *
     * @return the camera.
     */
    private static SceneCamera createOrthographicCamera() {
        return SceneCamera.orthographic(null, HALF_SIZE, HALF_SIZE, NEAR, FAR);
    }

    /**
     * Creates a skin whose inverse bind matrices are the identity.
     *
     * @param skeletonRoot index of the skeleton root, or {@link SceneSkin#NO_SKELETON_ROOT}.
     * @param joints       index of the node of each joint.
     * @return the skin.
     */
    private static SceneSkin createSkin(final int skeletonRoot, final int... joints) {
        return new SceneSkin(null, joints, null, skeletonRoot);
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

    /**
     * Creates a channel of one keyframe whose values are all 1.
     *
     * @param target   index of the target.
     * @param property animated property.
     * @return the channel.
     */
    private static AnimationChannel createChannel(final int target, final AnimationChannel.Property property) {
        final var values = new double[property.getComponentCount()];
        Arrays.fill(values, 1.0);
        return AnimationChannel.step(target, property, new double[]{KEYFRAME_TIME}, values);
    }

    /**
     * Creates an animation with one channel of morph weights of one keyframe.
     *
     * @param node    index of the animated node.
     * @param targets number of weights.
     * @return the animation.
     */
    private static Animation createMorphAnimation(final int node, final int targets) {
        return new Animation(null, List.of(AnimationChannel.step(node, AnimationChannel.Property.MORPH_WEIGHTS,
                new double[]{KEYFRAME_TIME}, new double[targets])));
    }

    /**
     * Creates an animation with one channel of some morph weights of one keyframe.
     *
     * @param node  index of the animated node.
     * @param first first animated weight.
     * @param count number of animated weights.
     * @return the animation.
     */
    private static Animation createPartialMorphAnimation(final int node, final int first, final int count) {
        return new Animation(null, List.of(AnimationChannel.step(AnimationTarget.ofMorphWeights(node, first, count),
                new double[]{KEYFRAME_TIME}, new double[count])));
    }

    /**
     * Creates mocked frames of one frame of one element.
     *
     * @return the frames.
     */
    private static VertexFrames createFrames() {
        final var frames = mock(VertexFrames.class);
        when(frames.getFrameCount()).thenReturn(1);
        when(frames.getElementCount()).thenReturn(1L);
        return frames;
    }

    /**
     * Creates a vertex animation of positions with one frame.
     *
     * @param frames frames of the positions.
     * @return the vertex animation.
     */
    private static VertexAnimation createVertexAnimation(final VertexFrames frames) {
        return new VertexAnimation(null, new double[]{KEYFRAME_TIME}, frames, null, null);
    }
}
