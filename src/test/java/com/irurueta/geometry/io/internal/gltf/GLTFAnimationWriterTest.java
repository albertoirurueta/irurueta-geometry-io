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

import com.irurueta.geometry.io.AlphaMode;
import com.irurueta.geometry.io.Animation;
import com.irurueta.geometry.io.AnimationChannel;
import com.irurueta.geometry.io.AnimationTarget;
import com.irurueta.geometry.io.GeometryFeature;
import com.irurueta.geometry.io.Material;
import com.irurueta.geometry.io.MorphTarget;
import com.irurueta.geometry.io.NodeTransform;
import com.irurueta.geometry.io.Scene;
import com.irurueta.geometry.io.SceneCamera;
import com.irurueta.geometry.io.TransformOperation;
import com.irurueta.geometry.io.internal.core.SceneReferences;
import java.io.IOException;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import com.irurueta.geometry.io.VertexAnimation;
import com.irurueta.geometry.io.VertexFrames;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link GLTFAnimationWriter}.
 */
class GLTFAnimationWriterTest {

    /**
     * Vertical field of view, aspect ratio, near and far of a camera.
     */
    private static final double[] CAMERA_VALUES = {0.8, 1.5, 0.1, 100.0};

    /**
     * Times of two keyframes.
     */
    private static final double[] TIMES = {0.0, 1.0};

    /**
     * Duration longer than the keyframes.
     */
    private static final double DURATION = 3.0;

    /**
     * Translations of two keyframes.
     */
    private static final double[] TRANSLATIONS = {0.0, 0.0, 0.0, 1.0, 2.0, 3.0};

    /**
     * Values of the float accessors that have been written.
     */
    private final List<float[]> floats = new ArrayList<>();

    /**
     * Types of the float accessors that have been written.
     */
    private final List<String> types = new ArrayList<>();

    /**
     * Values of the byte accessors that have been written.
     */
    private final List<byte[]> bytes = new ArrayList<>();

    /**
     * Features lost by the last writing.
     */
    private final Set<GeometryFeature> lost = EnumSet.noneOf(GeometryFeature.class);

    /**
     * Writer of the materials of the last writing.
     */
    private GLTFMaterialWriter materials;

    /**
     * Checks that arguments are required.
     *
     * @throws IOException if the mock cannot be created.
     */
    @Test
    void constructor_whenArgumentIsNull_throwsIllegalArgumentException() throws IOException {
        final var scene = builder().build();
        final var nodes = new GLTFSceneNodes(scene, lost);
        final var writer = new GLTFMaterialWriter();
        final var accessors = accessors();

        assertThrows(IllegalArgumentException.class,
                () -> new GLTFAnimationWriter(null, nodes, writer, accessors));
        assertThrows(IllegalArgumentException.class,
                () -> new GLTFAnimationWriter(scene, null, writer, accessors));
        assertThrows(IllegalArgumentException.class,
                () -> new GLTFAnimationWriter(scene, nodes, null, accessors));
        assertThrows(IllegalArgumentException.class, () -> new GLTFAnimationWriter(scene, nodes, writer, null));
    }

    /**
     * Checks that a scene without animations has none.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenNoAnimations_writesNothing() throws Exception {
        final var result = write(builder().build());

        assertTrue(result.animations().isEmpty());
        assertFalse(result.pointers());
        assertTrue(lost.isEmpty());
    }

    /**
     * Checks that an animation without channels is left out.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenAnimationHasNoChannels_leavesItOutAndReportsIt() throws Exception {
        final var builder = builder();
        builder.addAnimation(new Animation("empty", List.of(), 1.0));

        final var result = write(builder.build());

        assertTrue(result.animations().isEmpty());
        assertEquals(EnumSet.of(GeometryFeature.ANIMATIONS), lost);
    }

    /**
     * Checks that the first channel holds its value up to the duration, and that channels use core paths.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenChannelsEndBeforeDuration_holdsFirstOne() throws Exception {
        final var builder = builder();
        builder.addAnimation(new Animation("walk", List.of(
                AnimationChannel.linear(AnimationTarget.of(AnimationChannel.Property.TRANSLATION, 0), TIMES,
                        TRANSLATIONS),
                AnimationChannel.step(AnimationTarget.of(AnimationChannel.Property.SCALE, 0), TIMES,
                        TRANSLATIONS)), DURATION));

        final var result = write(builder.build());

        assertArrayEquals(new float[]{0.0f, 1.0f, 3.0f}, floats.get(0));
        assertArrayEquals(new float[]{0.0f, 0.0f, 0.0f, 1.0f, 2.0f, 3.0f, 1.0f, 2.0f, 3.0f}, floats.get(1));
        assertArrayEquals(new float[]{0.0f, 1.0f}, floats.get(2));
        assertEquals("{\"name\":\"walk\",\"channels\":[{\"sampler\":0,\"target\":{\"node\":0,\"path\":"
                + "\"translation\"}},{\"sampler\":1,\"target\":{\"node\":0,\"path\":\"scale\"}}],\"samplers\":["
                + "{\"input\":0,\"output\":1,\"interpolation\":\"LINEAR\"},{\"input\":2,\"output\":3,"
                + "\"interpolation\":\"STEP\"}]}", result.animations().getFirst());
        assertFalse(result.pointers());
    }

    /**
     * Checks that a held cubic spline has a constant final segment.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenCubicChannelEndsBeforeDuration_holdsItWithZeroTangents() throws Exception {
        final var builder = builder();
        builder.addAnimation(new Animation(null, List.of(AnimationChannel.cubicSpline(
                AnimationTarget.of(AnimationChannel.Property.TRANSLATION, 0), TIMES, TRANSLATIONS,
                new double[]{1.0, 1.0, 1.0, 2.0, 2.0, 2.0}, new double[]{3.0, 3.0, 3.0, 4.0, 4.0, 4.0})),
                DURATION));

        final var result = write(builder.build());

        assertArrayEquals(new float[]{0.0f, 1.0f, 3.0f}, floats.get(0));
        assertArrayEquals(new float[]{
            1.0f, 1.0f, 1.0f, 0.0f, 0.0f, 0.0f, 3.0f, 3.0f, 3.0f,
            2.0f, 2.0f, 2.0f, 1.0f, 2.0f, 3.0f, 0.0f, 0.0f, 0.0f,
            0.0f, 0.0f, 0.0f, 1.0f, 2.0f, 3.0f, 0.0f, 0.0f, 0.0f}, floats.get(1));
        assertTrue(result.animations().getFirst().startsWith("{\"channels\":"));
    }

    /**
     * Checks that nothing is added when a channel reaches the duration, and that equal times share their accessor.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenTimesAreEqual_sharesAccessor() throws Exception {
        final var builder = builder();
        builder.addAnimation(new Animation("walk", List.of(
                AnimationChannel.linear(AnimationTarget.of(AnimationChannel.Property.TRANSLATION, 0), TIMES,
                        TRANSLATIONS),
                AnimationChannel.linear(AnimationTarget.of(AnimationChannel.Property.SCALE, 0), TIMES,
                        TRANSLATIONS))));

        write(builder.build());

        assertEquals(List.of(GLTFFormat.TYPE_SCALAR, GLTFFormat.TYPE_VEC3, GLTFFormat.TYPE_VEC3), types);
    }

    /**
     * Checks that visibility is written as bytes with a pointer, and rotations as quaternions.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenVisibilityAndRotation_usesBytesAndPointers() throws Exception {
        final var builder = builder();
        builder.addAnimation(new Animation("walk", List.of(
                AnimationChannel.step(AnimationTarget.of(AnimationChannel.Property.VISIBILITY, 0), TIMES,
                        new double[]{0.0, 1.0}),
                AnimationChannel.linear(AnimationTarget.of(AnimationChannel.Property.ROTATION, 0), TIMES,
                        new double[]{1.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0}))));

        final var result = write(builder.build());

        assertArrayEquals(new byte[]{0, 1}, bytes.getFirst());
        assertEquals(GLTFFormat.TYPE_VEC4, types.getLast());
        assertArrayEquals(new float[]{0.0f, 0.0f, 0.0f, 1.0f, 1.0f, 0.0f, 0.0f, 0.0f}, floats.getLast());
        assertTrue(result.pointers());
        assertTrue(result.animations().getFirst().contains("\"path\":\"pointer\",\"extensions\":{"
                + "\"KHR_animation_pointer\":{\"pointer\":\"/nodes/0/extensions/KHR_node_visibility/visible\"}}"));
    }

    /**
     * Checks that weights of a node without a morphed mesh are left out.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenNodeHasNoMorphedMesh_leavesWeightsOut() throws Exception {
        final var builder = morphBuilder();

        final var result = write(builder.build());

        assertTrue(result.animations().isEmpty());
        assertEquals(EnumSet.of(GeometryFeature.ANIMATIONS, GeometryFeature.MORPH_TARGETS), lost);
    }

    /**
     * Checks that weights are scalars targeting the node that has the morphed mesh.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenNodeHasMorphedMesh_writesWeights() throws Exception {
        final var scene = morphBuilder().build();
        final var nodes = new GLTFSceneNodes(scene, lost);
        final var targets = List.of(new MorphTarget("a", 0.0, new float[3], null),
                new MorphTarget("b", 0.0, new float[3], null));
        nodes.addPrimitive(0, GLTFSceneNodes.NONE, nodes.morphingOf(0, targets), "mesh", "{}", lost);

        final var result = write(scene, nodes);

        assertEquals(GLTFFormat.TYPE_SCALAR, types.getLast());
        assertArrayEquals(new float[]{0.0f, 0.25f, 1.0f, 0.5f}, floats.getLast());
        assertTrue(result.animations().getFirst().contains("{\"node\":0,\"path\":\"weights\"}"));
    }

    /**
     * Checks that the operations of a node give translation, rotation or scale, and nothing if they do not change.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenOperationsAreAnimated_writesChangedProperties() throws Exception {
        final var builder = new Scene.Builder();
        builder.addNode("node", Scene.NO_PARENT, NodeTransform.ofOperations(List.of(
                TransformOperation.translation("t", 0.0, 0.0, 0.0))));
        final var target = AnimationTarget.ofOperation(0, 0, 0, 3);
        builder.addAnimation(new Animation("moves", List.of(
                AnimationChannel.linear(target, TIMES, TRANSLATIONS))));
        builder.addAnimation(new Animation("still", List.of(
                AnimationChannel.linear(target, TIMES, new double[6]))));

        final var result = write(builder.build());

        assertEquals(1, result.animations().size());
        assertTrue(result.animations().getFirst().contains("{\"node\":0,\"path\":\"translation\"}"));
        assertEquals(EnumSet.of(GeometryFeature.ANIMATIONS), lost);
    }

    /**
     * Checks that cameras are animated with pointers.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenCameraIsAnimated_usesPointers() throws Exception {
        final var builder = builder();
        builder.addCamera(SceneCamera.perspective("camera", CAMERA_VALUES[0], CAMERA_VALUES[1], CAMERA_VALUES[2],
                CAMERA_VALUES[3]));
        builder.addAnimation(new Animation("zoom", List.of(AnimationChannel.linear(
                AnimationTarget.of(AnimationChannel.Property.VERTICAL_FIELD_OF_VIEW, 0), TIMES,
                new double[]{0.5, 1.0}))));

        final var result = write(builder.build());

        assertTrue(result.animations().getFirst().contains("\"/cameras/0/perspective/yfov\""));
        assertTrue(result.pointers());
    }

    /**
     * Checks that animated colours point to factors that are written, with the blending and strength that they need.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenColorsAreAnimated_writesFactorsAndPointers() throws Exception {
        final var builder = builder();
        builder.addMaterial(new Material());
        builder.addAnimation(new Animation("colors", List.of(
                AnimationChannel.linear(AnimationTarget.of(AnimationChannel.Property.BASE_COLOR, 0), TIMES,
                        new double[]{1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 0.5}),
                AnimationChannel.linear(AnimationTarget.of(AnimationChannel.Property.EMISSIVE_COLOR, 0), TIMES,
                        new double[]{0.0, 0.0, 0.0, 4.0, 2.0, 0.0}))));

        final var result = write(builder.build());

        final var json = materials.getMaterials().getFirst();
        assertTrue(json.contains("\"baseColorFactor\":[1.0,1.0,1.0,1.0]"), json);
        assertTrue(json.contains("\"emissiveFactor\":[0.0,0.0,0.0]"), json);
        assertTrue(json.contains("\"alphaMode\":\"BLEND\""), json);
        assertTrue(json.contains("\"emissiveStrength\":4.0"), json);
        final var animation = result.animations().getFirst();
        assertTrue(animation.contains("\"/materials/0/pbrMetallicRoughness/baseColorFactor\""));
        assertTrue(animation.contains("\"/materials/0/emissiveFactor\""));
        assertArrayEquals(new float[]{0.0f, 0.0f, 0.0f, 1.0f, 0.5f, 0.0f}, floats.getLast());
        assertTrue(lost.isEmpty());
    }

    /**
     * Checks that an opacity blends the material only if its alpha is taken from the opacity and goes below 1.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenOpacityIsNotUsedOrOpaque_doesNotBlend() throws Exception {
        final var builder = builder();
        final var defined = new Material();
        defined.setBaseColor(1.0f, 1.0f, 1.0f, 1.0f);
        builder.addMaterial(defined);
        builder.addMaterial(new Material());
        builder.addMaterial(new Material());
        builder.addAnimation(new Animation("opacity", List.of(
                opacity(0, 0.5), opacity(1, 1.0),
                AnimationChannel.linear(AnimationTarget.ofColor(AnimationChannel.Property.BASE_COLOR, 2, 0, 3),
                        TIMES, new double[]{0.0, 0.0, 0.0, 0.5, 0.5, 0.5}))));

        write(builder.build());

        for (final var json : materials.getMaterials()) {
            assertFalse(json.contains("BLEND"), json);
        }
        assertEquals(EnumSet.of(GeometryFeature.ANIMATIONS), lost);
    }

    /**
     * Checks that an explicit opaque mode is kept and reported, and that colours that glTF does not have are left out.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenMaterialIsOpaqueOrColorIsUnsupported_reportsAnimations() throws Exception {
        final var builder = builder();
        final var opaque = new Material();
        opaque.setAlphaMode(AlphaMode.OPAQUE);
        builder.addMaterial(opaque);
        builder.addAnimation(new Animation("opacity", List.of(opacity(0, 0.5))));
        builder.addAnimation(new Animation("ambient", List.of(AnimationChannel.linear(
                AnimationTarget.of(AnimationChannel.Property.AMBIENT_COLOR, 0), TIMES, new double[6]))));

        final var result = write(builder.build());

        assertEquals(1, result.animations().size());
        assertFalse(materials.getMaterials().getFirst().contains("BLEND"));
        assertEquals(EnumSet.of(GeometryFeature.ANIMATIONS), lost);
    }

    /**
     * Checks that an animation without channels of a scene with vertex animations is left out without reporting it.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenAnimationHasNoChannelsAndSceneHasVertexAnimations_leavesItOutWithoutReport() throws Exception {
        final var frames = mock(VertexFrames.class);
        when(frames.getFrameCount()).thenReturn(1);
        final var builder = builder();
        builder.addVertexAnimation(new VertexAnimation(null, new double[]{0.0}, frames, null, null));
        builder.addAnimation(new Animation("empty", List.of(), 1.0));

        final var result = write(builder.build());

        assertTrue(result.animations().isEmpty());
        assertTrue(lost.isEmpty());
    }

    /**
     * Creates a channel of the opacity of a material that goes from 1 to a value.
     *
     * @param material index of the material.
     * @param last     last value.
     * @return a new channel.
     */
    private static AnimationChannel opacity(final int material, final double last) {
        return AnimationChannel.linear(AnimationTarget.of(AnimationChannel.Property.OPACITY, material), TIMES,
                new double[]{1.0, last});
    }

    /**
     * Creates a builder of a scene with one node.
     *
     * @return a new builder.
     */
    private static Scene.Builder builder() {
        final var builder = new Scene.Builder();
        builder.addNode("node", Scene.NO_PARENT, NodeTransform.IDENTITY);
        return builder;
    }

    /**
     * Creates a builder of a scene whose node has two morph weights that are animated.
     *
     * @return a new builder.
     */
    private static Scene.Builder morphBuilder() {
        final var builder = builder();
        builder.setNodeMorphWeights(0, new double[]{0.0, 0.0});
        builder.addAnimation(new Animation("morph", List.of(AnimationChannel.linear(
                AnimationTarget.of(AnimationChannel.Property.MORPH_WEIGHTS, 0), TIMES,
                new double[]{0.0, 0.25, 1.0, 0.5}))));
        return builder;
    }

    /**
     * Writes the animations of a scene without chunks.
     *
     * @param scene scene.
     * @return the animations.
     * @throws Exception if writing fails.
     */
    private GLTFAnimationWriter.Result write(final Scene scene) throws Exception {
        return write(scene, new GLTFSceneNodes(scene, EnumSet.noneOf(GeometryFeature.class)));
    }

    /**
     * Writes the animations of a scene.
     *
     * @param scene scene.
     * @param nodes nodes of the file.
     * @return the animations.
     * @throws Exception if writing fails.
     */
    private GLTFAnimationWriter.Result write(final Scene scene, final GLTFSceneNodes nodes) throws Exception {
        materials = new GLTFMaterialWriter();
        GLTFAnimationWriter.setSceneMaterials(materials, new SceneReferences(scene, null), scene);
        materials.finishSceneMaterials();
        return new GLTFAnimationWriter(scene, nodes, materials, accessors()).write(lost);
    }

    /**
     * Creates a destination of data that keeps what is written.
     *
     * @return the mock.
     * @throws IOException never.
     */
    private GLTFAnimationWriter.Accessors accessors() throws IOException {
        final var result = mock(GLTFAnimationWriter.Accessors.class);
        doAnswer(invocation -> {
            floats.add(invocation.<float[]>getArgument(0).clone());
            types.add(invocation.getArgument(1));
            return floats.size() + bytes.size() - 1;
        }).when(result).floats(any(), anyString(), anyInt(), any(), any());
        doAnswer(invocation -> {
            bytes.add(invocation.<byte[]>getArgument(0).clone());
            return floats.size() + bytes.size() - 1;
        }).when(result).bytes(any());
        return result;
    }
}
