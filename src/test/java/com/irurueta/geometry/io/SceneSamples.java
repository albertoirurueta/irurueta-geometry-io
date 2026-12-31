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

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * Scene, chunks and assertions shared by the tests of the formats that store scenes. Every method that builds
 * something returns new instances on each call.
 */
public final class SceneSamples {

    /**
     * Index of the root node, with a translation, rotation and scale.
     */
    public static final int ROOT_NODE = 0;

    /**
     * Index of the node without a name whose transform is a matrix.
     */
    public static final int MATRIX_NODE = 1;

    /**
     * Index of the node whose transform has one operation of each type.
     */
    public static final int OPERATIONS_NODE = 2;

    /**
     * Index of the hidden node.
     */
    public static final int HIDDEN_NODE = 3;

    /**
     * Index of the node of the first joint of the skin.
     */
    public static final int FIRST_JOINT_NODE = 4;

    /**
     * Index of the node of the second joint of the skin.
     */
    public static final int SECOND_JOINT_NODE = 5;

    /**
     * Index of the node of skinned meshes.
     */
    public static final int SKINNED_NODE = 6;

    /**
     * Index of the node with morph weights.
     */
    public static final int MORPH_NODE = 7;

    /**
     * Index of the first node with a camera. The camera of node {@code FIRST_CAMERA_NODE + i} is camera {@code i}.
     */
    public static final int FIRST_CAMERA_NODE = 8;

    /**
     * Index of the vertical perspective camera with aspect ratio and finite far.
     */
    public static final int PERSPECTIVE_CAMERA = 0;

    /**
     * Index of the vertical perspective camera without name nor aspect ratio and with infinite far.
     */
    public static final int INFINITE_CAMERA = 1;

    /**
     * Index of the horizontal perspective camera without aspect ratio and with infinite far.
     */
    public static final int HORIZONTAL_CAMERA = 2;

    /**
     * Index of the horizontal perspective camera with aspect ratio.
     */
    public static final int WIDE_CAMERA = 3;

    /**
     * Index of the orthographic camera.
     */
    public static final int ORTHOGRAPHIC_CAMERA = 4;

    /**
     * Number of morph targets of the node with morph weights.
     */
    public static final int MORPH_TARGETS = 3;

    /**
     * Number of influences per vertex of the skinned chunks.
     */
    public static final int INFLUENCES = 4;

    /**
     * Times of the keyframes of every channel.
     */
    private static final double[] TIMES = {0.0, 0.5, 1.5};

    /**
     * Times at which poses are compared.
     */
    private static final double[] SAMPLE_TIMES = {0.0, 0.2, 0.5, 0.9, 1.3, 1.5, 2.5, 5.0};

    /**
     * Duration of the first animation, which is longer than its keyframes.
     */
    private static final double DURATION = 3.0;

    /**
     * Aspect ratio of the viewport used to compare the projections.
     */
    private static final double VIEWPORT_ASPECT_RATIO = 1.25;

    /**
     * Tolerance of values that can be computed again when a scene is read.
     */
    private static final double TOLERANCE = 1e-12;

    /**
     * Tolerance of the values of a pose.
     */
    private static final float POSE_TOLERANCE = 1e-6f;

    /**
     * Number of values of a matrix.
     */
    private static final int MATRIX_LENGTH = 16;

    /**
     * Number of vertices of the chunks.
     */
    private static final int VERTICES = 4;

    /**
     * Number of values of a vector.
     */
    private static final int VECTOR_LENGTH = 3;

    /**
     * Number of values of a colour with opacity.
     */
    private static final int RGBA_LENGTH = 4;

    /**
     * Identifier of the materials with colours.
     */
    private static final int MATERIAL_ID = 7;

    /**
     * Identifier of the material without colours.
     */
    private static final int EMPTY_MATERIAL_ID = 9;

    /**
     * Translation along the x-axis of the matrix of the matrix node.
     */
    private static final double MATRIX_NODE_TRANSLATION = 0.25;

    /**
     * Translation along the x-axis of the matrix of the matrix operation.
     */
    private static final double OPERATION_MATRIX_TRANSLATION = -0.5;

    /**
     * Position of the scale operation.
     */
    private static final int SCALE_OPERATION = 3;

    /**
     * Position of the matrix operation.
     */
    private static final int MATRIX_OPERATION = 4;

    /**
     * Position of the skew operation.
     */
    private static final int SKEW_OPERATION = 5;

    /**
     * Position of the look at operation.
     */
    private static final int LOOK_AT_OPERATION = 6;

    /**
     * First translation value of the matrix operation.
     */
    private static final int MATRIX_TRANSLATION = 12;

    /**
     * Largest coordinate of the chunks along the z-axis.
     */
    private static final float MAX_Z = 0.5f;

    /**
     * Vertical field of view, aspect ratio, near and far of the perspective camera.
     */
    private static final double[] PERSPECTIVE_VALUES = {0.8, 1.5, 0.1, 100.0};

    /**
     * Vertical field of view and near of the camera with infinite far.
     */
    private static final double[] INFINITE_VALUES = {0.7, 0.2};

    /**
     * Horizontal field of view and near of the horizontal camera.
     */
    private static final double[] HORIZONTAL_VALUES = {1.2, 0.5};

    /**
     * Horizontal field of view, aspect ratio, near and far of the wide camera.
     */
    private static final double[] WIDE_VALUES = {1.3, 1.7, 0.1, 50.0};

    /**
     * Half width, half height, near and far of the orthographic camera.
     */
    private static final double[] ORTHOGRAPHIC_VALUES = {2.0, 1.5, -1.0, 10.0};

    /**
     * Values of the translation, axis rotation, quaternion rotation, scale and skew angle operations.
     */
    private static final double[][] OPERATION_VALUES = {
        {0.5, -0.5, 1.0}, {1.0, 0.0, 0.0, 0.4}, {0.8, 0.0, 0.6, 0.0}, {2.0, 1.0, 0.5}, {0.3}};

    /**
     * Specular coefficient, metallic factor and roughness factor of the materials.
     */
    private static final float[] FACTORS = {12.5f, 0.75f, 0.5f};

    /**
     * Base colour and emissive colour of the materials.
     */
    private static final float[] FLOAT_COLORS = {0.1f, 0.2f, 0.3f, 0.4f, 0.5f, 0.25f, 0.125f};

    /**
     * Ambient, diffuse and specular colours and transparency of the materials.
     */
    private static final short[] BYTE_COLORS = {10, 20, 30, 40, 50, 60, 70, 80, 90, 25};

    /**
     * Constructor.
     */
    private SceneSamples() {
    }

    /**
     * Creates a scene that has every kind of element.
     *
     * @return a new scene.
     */
    public static Scene scene() {
        final var builder = new Scene.Builder();
        addCameras(builder);
        addNodes(builder);
        addMaterials(builder);
        builder.addSkin(new SceneSkin("skin ß", new int[]{FIRST_JOINT_NODE, SECOND_JOINT_NODE, ROOT_NODE},
                inverseBindMatrices(), FIRST_JOINT_NODE));
        builder.addSkin(new SceneSkin(null, new int[]{SECOND_JOINT_NODE}, null, SceneSkin.NO_SKELETON_ROOT));
        builder.addAnimation(new Animation("walk ñ", nodeAndWeightChannels(), DURATION));
        builder.addAnimation(new Animation(null, materialAndCameraChannels()));
        builder.addAnimation(new Animation("parts", partialChannels()));
        builder.addAnimation(new Animation("empty", List.of(), 1.0));
        return builder.build();
    }

    /**
     * Creates every kind of chunk of a scene: rigid, skinned, morphed, and both skinned and morphed, the skinned
     * ones with and without a joint palette.
     *
     * @param scene a scene created by {@link #scene()}, whose nodes, skins and materials the chunks refer to.
     * @return new chunks.
     */
    public static List<DataChunk> chunks(final Scene scene) {
        return List.of(rigidChunk(scene), skinnedChunk(scene, false), skinnedChunk(scene, true), morphedChunk(scene),
                skinnedMorphedChunk(scene, false), skinnedMorphedChunk(scene, true));
    }

    /**
     * Creates a chunk that only moves with its node.
     *
     * @param scene a scene created by {@link #scene()}.
     * @return a new chunk.
     */
    public static DataChunk rigidChunk(final Scene scene) {
        return chunk(scene, "rigid", MATRIX_NODE, 0);
    }

    /**
     * Creates a chunk deformed by the first skin of a scene.
     *
     * @param scene   a scene created by {@link #scene()}.
     * @param palette true to give the chunk a joint palette.
     * @return a new chunk.
     */
    public static DataChunk skinnedChunk(final Scene scene, final boolean palette) {
        final var chunk = chunk(scene, palette ? "skinned palette" : "skinned", SKINNED_NODE, 1);
        skin(scene, chunk, palette);
        return chunk;
    }

    /**
     * Creates a chunk with morph targets.
     *
     * @param scene a scene created by {@link #scene()}.
     * @return a new chunk.
     */
    public static DataChunk morphedChunk(final Scene scene) {
        final var chunk = chunk(scene, "morphed", MORPH_NODE, 2);
        morph(chunk);
        return chunk;
    }

    /**
     * Creates a chunk with morph targets that is deformed by the first skin of a scene.
     *
     * @param scene   a scene created by {@link #scene()}.
     * @param palette true to give the chunk a joint palette.
     * @return a new chunk.
     */
    public static DataChunk skinnedMorphedChunk(final Scene scene, final boolean palette) {
        final var chunk = chunk(scene, palette ? "both palette" : "both", MORPH_NODE, 1);
        skin(scene, chunk, palette);
        morph(chunk);
        return chunk;
    }

    /**
     * Checks that two scenes have the same structure and values.
     *
     * @param expected expected scene.
     * @param actual   actual scene.
     */
    public static void assertSameScene(final Scene expected, final Scene actual) {
        assertNotNull(actual);
        assertSameCameras(expected, actual);
        assertSameNodes(expected, actual);
        assertSameMaterials(expected, actual);
        assertSameSkins(expected, actual);
        assertSameAnimations(expected, actual);
    }

    /**
     * Checks that two scenes are posed in the same way at rest and at several times of each of their animations.
     *
     * @param expected expected scene.
     * @param actual   actual scene.
     */
    public static void assertSamePoses(final Scene expected, final Scene actual) {
        assertNotNull(actual);
        assertEquals(expected.getAnimations().size(), actual.getAnimations().size());
        final var expectedPose = new ScenePose(expected);
        final var actualPose = new ScenePose(actual);
        assertSamePose(expectedPose, actualPose);
        for (var i = 0; i < expected.getAnimations().size(); i++) {
            final var expectedSampler = new AnimationSampler(expected, expected.getAnimations().get(i));
            final var actualSampler = new AnimationSampler(actual, actual.getAnimations().get(i));
            for (final var time : SAMPLE_TIMES) {
                expectedPose.reset();
                actualPose.reset();
                expectedSampler.sample(time, expectedPose);
                actualSampler.sample(time, actualPose);
                assertSamePose(expectedPose, actualPose);
            }
        }
    }

    /**
     * Checks that two scenes are posed in the same way as {@link #assertSamePoses(Scene, Scene)} does, when the actual
     * scene has materials after those of the expected one, which are not compared.
     *
     * @param expected       expected scene.
     * @param actual         actual scene.
     * @param addedMaterials number of materials that the actual scene has after those of the expected one.
     */
    static void assertSamePosesWithAddedMaterials(final Scene expected, final Scene actual, final int addedMaterials) {
        assertEquals(expected.getMaterials().size() + addedMaterials, actual.getMaterials().size());
        assertEquals(expected.getAnimations().size(), actual.getAnimations().size());
        final var expectedPose = new ScenePose(expected);
        final var actualPose = new ScenePose(actual);
        for (var i = -1; i < expected.getAnimations().size(); i++) {
            for (final var time : SAMPLE_TIMES) {
                expectedPose.reset();
                actualPose.reset();
                // the rest pose is compared before the animations
                if (i >= 0) {
                    new AnimationSampler(expected, expected.getAnimations().get(i)).sample(time, expectedPose);
                    new AnimationSampler(actual, actual.getAnimations().get(i)).sample(time, actualPose);
                }
                assertSameNodePoses(expectedPose, actualPose);
                assertSameSkinPoses(expectedPose, actualPose);
                assertSameCameraPoses(expectedPose, actualPose);
                assertSameFirstMaterialPoses(expectedPose, actualPose, expected.getMaterials().size());
            }
        }
    }

    /**
     * Adds the cameras to a scene.
     *
     * @param builder builder of the scene.
     */
    private static void addCameras(final Scene.Builder builder) {
        builder.addCamera(SceneCamera.perspective("cámara", PERSPECTIVE_VALUES[0], PERSPECTIVE_VALUES[1],
                PERSPECTIVE_VALUES[2], PERSPECTIVE_VALUES[3]));
        builder.addCamera(SceneCamera.perspective(null, INFINITE_VALUES[0], INFINITE_VALUES[1],
                Double.POSITIVE_INFINITY));
        builder.addCamera(SceneCamera.perspectiveHorizontal("horizontal", HORIZONTAL_VALUES[0], HORIZONTAL_VALUES[1],
                Double.POSITIVE_INFINITY));
        builder.addCamera(SceneCamera.perspectiveHorizontal("wide", WIDE_VALUES[0], WIDE_VALUES[1], WIDE_VALUES[2],
                WIDE_VALUES[3]));
        builder.addCamera(SceneCamera.orthographic("ortho", ORTHOGRAPHIC_VALUES[0], ORTHOGRAPHIC_VALUES[1],
                ORTHOGRAPHIC_VALUES[2], ORTHOGRAPHIC_VALUES[3]));
    }

    /**
     * Adds the nodes to a scene.
     *
     * @param builder builder of the scene, which has the cameras already.
     */
    private static void addNodes(final Scene.Builder builder) {
        builder.addNode("root 根", Scene.NO_PARENT, NodeTransform.ofTranslationRotationScale(
                new double[]{1.0, 2.0, 3.0}, new double[]{0.9, 0.1, -0.3, 0.2}, new double[]{1.0, 1.5, 0.5}));
        builder.addNode(null, ROOT_NODE, NodeTransform.ofMatrix(matrix(MATRIX_NODE_TRANSLATION)));
        builder.addNode("operations", ROOT_NODE, NodeTransform.ofOperations(List.of(
                TransformOperation.translation("translate", OPERATION_VALUES[0][0], OPERATION_VALUES[0][1],
                        OPERATION_VALUES[0][2]),
                TransformOperation.axisRotation("rotateX", OPERATION_VALUES[1][0], OPERATION_VALUES[1][1],
                        OPERATION_VALUES[1][2], OPERATION_VALUES[1][3]),
                TransformOperation.quaternionRotation(null, OPERATION_VALUES[2][0], OPERATION_VALUES[2][1],
                        OPERATION_VALUES[2][2], OPERATION_VALUES[2][3]),
                TransformOperation.scale("escala ñ", OPERATION_VALUES[3][0], OPERATION_VALUES[3][1],
                        OPERATION_VALUES[3][2]),
                TransformOperation.matrix("matrix", matrix(OPERATION_MATRIX_TRANSLATION)),
                TransformOperation.skew("skew", OPERATION_VALUES[4][0], new double[]{1.0, 0.0, 0.0},
                        new double[]{0.0, 1.0, 0.0}),
                TransformOperation.lookAt("lookat", new double[]{1.0, 1.0, 1.0}, new double[]{0.0, 0.0, 0.0},
                        new double[]{0.0, 1.0, 0.0}))));
        builder.addNode("hidden", MATRIX_NODE, NodeTransform.ofTranslationRotationScale(
                new double[]{0.0, 1.0, 0.0}, null, null));
        builder.setNodeVisible(HIDDEN_NODE, false);
        builder.addNode("joint0", ROOT_NODE, NodeTransform.ofTranslationRotationScale(
                new double[]{0.0, 0.0, 1.0}, null, null));
        builder.addNode("joint1", FIRST_JOINT_NODE, NodeTransform.ofTranslationRotationScale(
                new double[]{0.0, 1.0, 0.0}, new double[]{0.6, 0.0, 0.0, 0.8}, null));
        builder.addNode("mesh", Scene.NO_PARENT, NodeTransform.IDENTITY);
        builder.addNode("morph", Scene.NO_PARENT, NodeTransform.IDENTITY);
        builder.setNodeMorphWeights(MORPH_NODE, new double[]{0.25, -0.5, 1.0});
        final var cameraCount = ORTHOGRAPHIC_CAMERA + 1;
        for (var i = 0; i < cameraCount; i++) {
            final var node = builder.addNode("camera" + i, ROOT_NODE, NodeTransform.ofTranslationRotationScale(
                    new double[]{i, 0.0, 5.0}, null, null));
            builder.setNodeCamera(node, i);
        }
    }

    /**
     * Adds the materials to a scene: two with the same content and one without colours.
     *
     * @param builder builder of the scene.
     */
    private static void addMaterials(final Scene.Builder builder) {
        builder.addMaterial(material());
        builder.addMaterial(material());
        final var empty = new Material();
        empty.setId(EMPTY_MATERIAL_ID);
        builder.addMaterial(empty);
    }

    /**
     * Creates a material with colours.
     *
     * @return a new material.
     */
    private static Material material() {
        final var material = new Material();
        material.setId(MATERIAL_ID);
        material.setBaseColor(FLOAT_COLORS[0], FLOAT_COLORS[1], FLOAT_COLORS[2], FLOAT_COLORS[3]);
        material.setEmissiveColor(FLOAT_COLORS[4], FLOAT_COLORS[5], FLOAT_COLORS[6]);
        material.setAmbientColor(BYTE_COLORS[0], BYTE_COLORS[1], BYTE_COLORS[2]);
        material.setDiffuseColor(BYTE_COLORS[3], BYTE_COLORS[4], BYTE_COLORS[5]);
        material.setSpecularColor(BYTE_COLORS[6], BYTE_COLORS[7], BYTE_COLORS[8]);
        material.setTransparency(BYTE_COLORS[9]);
        material.setSpecularCoefficient(FACTORS[0]);
        material.setMetallicFactor(FACTORS[1]);
        material.setRoughnessFactor(FACTORS[2]);
        material.setDoubleSided(true);
        return material;
    }

    /**
     * Creates a matrix of a transform that translates and scales.
     *
     * @param translation translation along the x-axis.
     * @return a new matrix in column-major order.
     */
    private static double[] matrix(final double translation) {
        return new double[]{
            1.0, 0.0, 0.0, 0.0,
            0.0, 2.0, 0.0, 0.0,
            0.0, 0.0, 1.0, 0.0,
            translation, 0.5, -0.25, 1.0};
    }

    /**
     * Creates the inverse bind matrices of the skin.
     *
     * @return the values of three matrices.
     */
    private static double[] inverseBindMatrices() {
        final var matrices = new double[][]{matrix(-1.0), matrix(0.0), matrix(1.0)};
        final var result = new double[matrices.length * MATRIX_LENGTH];
        for (var i = 0; i < matrices.length; i++) {
            System.arraycopy(matrices[i], 0, result, i * MATRIX_LENGTH, MATRIX_LENGTH);
        }
        return result;
    }

    /**
     * Creates the channels of the first animation.
     *
     * @return channels of nodes and of all the morph weights.
     */
    private static List<AnimationChannel> nodeAndWeightChannels() {
        final var rotations = new double[]{
            1.0, 0.0, 0.0, 0.0,
            0.8, 0.6, 0.0, 0.0,
            0.6, 0.0, 0.8, 0.0};
        return List.of(
                channel(AnimationTarget.of(AnimationChannel.Property.TRANSLATION, ROOT_NODE),
                        AnimationChannel.Interpolation.LINEAR, ramp(new double[]{0.0, 0.5}, VECTOR_LENGTH)),
                channel(AnimationTarget.of(AnimationChannel.Property.ROTATION, FIRST_JOINT_NODE),
                        AnimationChannel.Interpolation.CUBICSPLINE, rotations),
                channel(AnimationTarget.of(AnimationChannel.Property.ROTATION, SECOND_JOINT_NODE),
                        AnimationChannel.Interpolation.LINEAR, rotations),
                channel(AnimationTarget.of(AnimationChannel.Property.SCALE, FIRST_JOINT_NODE),
                        AnimationChannel.Interpolation.HERMITE, ramp(new double[]{1.0, 0.25}, VECTOR_LENGTH)),
                channel(AnimationTarget.of(AnimationChannel.Property.TRANSLATION, SECOND_JOINT_NODE),
                        AnimationChannel.Interpolation.BEZIER, ramp(new double[]{0.5, -0.25}, VECTOR_LENGTH)),
                channel(AnimationTarget.of(AnimationChannel.Property.VISIBILITY, HIDDEN_NODE),
                        AnimationChannel.Interpolation.STEP, new double[]{0.0, 1.0, 0.0}),
                channel(AnimationTarget.of(AnimationChannel.Property.MORPH_WEIGHTS, MORPH_NODE),
                        AnimationChannel.Interpolation.CUBICSPLINE, ramp(new double[]{0.0, 0.3}, MORPH_TARGETS)));
    }

    /**
     * Creates the channels of the second animation.
     *
     * @return channels of materials and cameras.
     */
    private static List<AnimationChannel> materialAndCameraChannels() {
        return List.of(
                channel(AnimationTarget.of(AnimationChannel.Property.BASE_COLOR, 0),
                        AnimationChannel.Interpolation.LINEAR, ramp(new double[]{0.2, 0.2}, RGBA_LENGTH)),
                channel(AnimationTarget.ofColor(AnimationChannel.Property.EMISSIVE_COLOR, 1, 1, 2),
                        AnimationChannel.Interpolation.HERMITE, ramp(new double[]{0.1, 0.2}, 2)),
                channel(AnimationTarget.of(AnimationChannel.Property.AMBIENT_COLOR, 0),
                        AnimationChannel.Interpolation.STEP, ramp(new double[]{0.3, 0.1}, VECTOR_LENGTH)),
                channel(AnimationTarget.ofColor(AnimationChannel.Property.DIFFUSE_COLOR, 1, 2, 1),
                        AnimationChannel.Interpolation.BEZIER, ramp(new double[]{0.4, 0.1}, 1)),
                channel(AnimationTarget.of(AnimationChannel.Property.SPECULAR_COLOR, 2),
                        AnimationChannel.Interpolation.CUBICSPLINE, ramp(new double[]{0.1, 0.3}, VECTOR_LENGTH)),
                channel(AnimationTarget.of(AnimationChannel.Property.OPACITY, 1),
                        AnimationChannel.Interpolation.BEZIER, ramp(new double[]{0.2, 0.25}, 1)),
                channel(AnimationTarget.of(AnimationChannel.Property.VERTICAL_FIELD_OF_VIEW, PERSPECTIVE_CAMERA),
                        AnimationChannel.Interpolation.LINEAR, ramp(new double[]{0.6, 0.2}, 1)),
                channel(AnimationTarget.of(AnimationChannel.Property.ASPECT_RATIO, PERSPECTIVE_CAMERA),
                        AnimationChannel.Interpolation.STEP, ramp(new double[]{1.0, 0.5}, 1)),
                channel(AnimationTarget.of(AnimationChannel.Property.HORIZONTAL_FIELD_OF_VIEW, HORIZONTAL_CAMERA),
                        AnimationChannel.Interpolation.BEZIER, ramp(new double[]{1.0, 0.2}, 1)),
                channel(AnimationTarget.of(AnimationChannel.Property.HALF_WIDTH, ORTHOGRAPHIC_CAMERA),
                        AnimationChannel.Interpolation.HERMITE, ramp(new double[]{2.0, 0.5}, 1)),
                channel(AnimationTarget.of(AnimationChannel.Property.HALF_HEIGHT, ORTHOGRAPHIC_CAMERA),
                        AnimationChannel.Interpolation.CUBICSPLINE, ramp(new double[]{1.0, 0.5}, 1)),
                channel(AnimationTarget.of(AnimationChannel.Property.NEAR, ORTHOGRAPHIC_CAMERA),
                        AnimationChannel.Interpolation.LINEAR, ramp(new double[]{-1.0, 0.5}, 1)),
                channel(AnimationTarget.of(AnimationChannel.Property.FAR, ORTHOGRAPHIC_CAMERA),
                        AnimationChannel.Interpolation.STEP, ramp(new double[]{10.0, 5.0}, 1)));
    }

    /**
     * Creates the channels of the third animation.
     *
     * @return channels of parts of morph weights and of operations.
     */
    private static List<AnimationChannel> partialChannels() {
        return List.of(
                channel(AnimationTarget.ofMorphWeights(MORPH_NODE, 1, 2), AnimationChannel.Interpolation.HERMITE,
                        ramp(new double[]{0.1, 0.2}, 2)),
                channel(AnimationTarget.ofOperation(OPERATIONS_NODE, 0, 1, 2),
                        AnimationChannel.Interpolation.LINEAR, ramp(new double[]{0.0, 0.5}, 2)),
                channel(AnimationTarget.ofOperation(OPERATIONS_NODE, 1, VECTOR_LENGTH, 1),
                        AnimationChannel.Interpolation.BEZIER, ramp(new double[]{0.2, 0.4}, 1)),
                channel(AnimationTarget.ofOperation(OPERATIONS_NODE, SCALE_OPERATION, 0, VECTOR_LENGTH),
                        AnimationChannel.Interpolation.STEP, ramp(new double[]{1.0, 0.5}, VECTOR_LENGTH)),
                channel(AnimationTarget.ofOperation(OPERATIONS_NODE, MATRIX_OPERATION, MATRIX_TRANSLATION,
                        VECTOR_LENGTH),
                        AnimationChannel.Interpolation.CUBICSPLINE, ramp(new double[]{0.0, 0.25}, VECTOR_LENGTH)),
                channel(AnimationTarget.ofOperation(OPERATIONS_NODE, SKEW_OPERATION, 0, 1),
                        AnimationChannel.Interpolation.HERMITE, ramp(new double[]{0.1, 0.1}, 1)),
                channel(AnimationTarget.ofOperation(OPERATIONS_NODE, LOOK_AT_OPERATION, 0, VECTOR_LENGTH),
                        AnimationChannel.Interpolation.LINEAR, ramp(new double[]{1.0, 0.5}, VECTOR_LENGTH)));
    }

    /**
     * Creates values of keyframes that change at a constant rate.
     *
     * @param rate       value of the first component of the first keyframe and increment between keyframes.
     * @param components number of components.
     * @return the values of all the keyframes.
     */
    private static double[] ramp(final double[] rate, final int components) {
        final var result = new double[TIMES.length * components];
        for (var i = 0; i < result.length; i++) {
            result[i] = rate[0] + rate[1] * (i / components) + 0.05 * (i % components);
        }
        return result;
    }

    /**
     * Creates a channel, adding the tangents or control points that its interpolation needs.
     *
     * @param target        target of the channel.
     * @param interpolation interpolation.
     * @param values        values of the keyframes.
     * @return a new channel.
     */
    private static AnimationChannel channel(final AnimationTarget target,
                                            final AnimationChannel.Interpolation interpolation,
                                            final double[] values) {
        final var components = values.length / TIMES.length;
        final var inTangents = new double[values.length];
        final var outTangents = new double[values.length];
        for (var i = 0; i < values.length; i++) {
            inTangents[i] = 0.1 * (i % components + 1);
            outTangents[i] = -0.2 * (i % components + 1);
        }
        return switch (interpolation) {
            case STEP -> AnimationChannel.step(target, TIMES, values);
            case LINEAR -> AnimationChannel.linear(target, TIMES, values);
            case CUBICSPLINE -> AnimationChannel.cubicSpline(target, TIMES, values, inTangents, outTangents);
            case HERMITE -> AnimationChannel.hermite(target, TIMES, values, inTangents, outTangents);
            case BEZIER -> bezier(target, values, components);
        };
    }

    /**
     * Creates a channel with control points.
     *
     * @param target     target of the channel.
     * @param values     values of the keyframes.
     * @param components number of components.
     * @return a new channel.
     */
    private static AnimationChannel bezier(final AnimationTarget target, final double[] values,
                                           final int components) {
        final var segments = TIMES.length - 1;
        final var startTimes = new double[segments];
        final var endTimes = new double[segments];
        final var startValues = new double[segments * components];
        final var endValues = new double[segments * components];
        for (var segment = 0; segment < segments; segment++) {
            final var length = TIMES[segment + 1] - TIMES[segment];
            startTimes[segment] = TIMES[segment] + 0.25 * length;
            endTimes[segment] = TIMES[segment + 1] - 0.25 * length;
            for (var i = 0; i < components; i++) {
                final var position = segment * components + i;
                startValues[position] = values[position] + 0.1;
                endValues[position] = values[position + components] - 0.05;
            }
        }
        return AnimationChannel.bezier(target, TIMES, values, startTimes, startValues, endTimes, endValues);
    }

    /**
     * Creates a chunk with two triangles.
     *
     * @param scene    scene that has the node and the material.
     * @param name     name of the chunk.
     * @param node     index of its node.
     * @param material index of its material.
     * @return a new chunk.
     */
    private static DataChunk chunk(final Scene scene, final String name, final int node, final int material) {
        final var chunk = new DataChunk();
        chunk.setName(name);
        chunk.setVerticesCoordinatesData(new float[]{
            0.0f, 0.0f, 0.0f,
            1.0f, 0.0f, 0.0f,
            1.0f, 1.0f, 0.0f,
            0.0f, 1.0f, 0.5f});
        chunk.setNormalsData(new float[]{
            0.0f, 0.0f, 1.0f,
            0.0f, 0.0f, 1.0f,
            0.0f, 0.0f, 1.0f,
            0.0f, 0.0f, 1.0f});
        chunk.setTextureCoordinatesData(new float[]{
            0.0f, 0.0f,
            1.0f, 0.0f,
            1.0f, 1.0f,
            0.0f, 1.0f});
        chunk.setIndicesData(new int[]{0, 1, 2, 0, 2, 3});
        chunk.setMinX(0.0f);
        chunk.setMinY(0.0f);
        chunk.setMinZ(0.0f);
        chunk.setMaxX(1.0f);
        chunk.setMaxY(1.0f);
        chunk.setMaxZ(MAX_Z);
        chunk.setNode(scene.getNode(node));
        chunk.setMaterial(scene.getMaterials().get(material));
        return chunk;
    }

    /**
     * Makes a chunk be deformed by the first skin of a scene.
     *
     * @param scene   scene.
     * @param chunk   chunk to be modified.
     * @param palette true to give the chunk a joint palette.
     */
    private static void skin(final Scene scene, final DataChunk chunk, final boolean palette) {
        chunk.setSkin(scene.getSkins().getFirst());
        chunk.setInfluencesPerVertex(INFLUENCES);
        final var weights = new float[]{
            1.0f, 0.0f, 0.0f, 0.0f,
            0.5f, 0.5f, 0.0f, 0.0f,
            0.75f, 0.25f, 0.0f, 0.0f,
            0.25f, 0.75f, 0.0f, 0.0f};
        chunk.setJointWeightsData(weights);
        if (palette) {
            // positions in the palette, which refers to joints 2 and 1 of the skin
            chunk.setJointPalette(new int[]{2, 1});
            chunk.setJointIndicesData(new short[]{
                0, 0, 0, 0,
                0, 1, 0, 0,
                1, 0, 0, 0,
                1, 0, 0, 0});
        } else {
            chunk.setJointIndicesData(new short[]{
                0, 0, 0, 0,
                0, 1, 0, 0,
                1, 2, 0, 0,
                2, 0, 0, 0});
        }
    }

    /**
     * Adds the morph targets to a chunk: one with positions and normals, one with only positions and one with only
     * normals.
     *
     * @param chunk chunk to be modified.
     */
    private static void morph(final DataChunk chunk) {
        chunk.setMorphTargets(List.of(
                new MorphTarget("smile ☺", 0.25, deltas(0.1f), deltas(0.01f)),
                new MorphTarget(null, -0.5, deltas(-0.2f), null),
                new MorphTarget("normals", 1.0, null, deltas(0.02f))));
    }

    /**
     * Creates the deltas of a morph target.
     *
     * @param scale factor of the deltas.
     * @return one triplet per vertex.
     */
    private static float[] deltas(final float scale) {
        final var result = new float[VERTICES * VECTOR_LENGTH];
        for (var i = 0; i < result.length; i++) {
            result[i] = scale * (i + 1);
        }
        return result;
    }

    /**
     * Checks the cameras of two scenes.
     *
     * @param expected expected scene.
     * @param actual   actual scene.
     */
    private static void assertSameCameras(final Scene expected, final Scene actual) {
        assertEquals(expected.getCameras().size(), actual.getCameras().size());
        for (var i = 0; i < expected.getCameras().size(); i++) {
            final var first = expected.getCameras().get(i);
            final var second = actual.getCameras().get(i);
            assertEquals(first.getName(), second.getName());
            assertEquals(first.getType(), second.getType());
            assertEquals(first.isHorizontal(), second.isHorizontal());
            assertEquals(first.getVerticalFieldOfView(), second.getVerticalFieldOfView(), TOLERANCE);
            assertEquals(first.getHorizontalFieldOfView(), second.getHorizontalFieldOfView(), TOLERANCE);
            assertEquals(first.getAspectRatio(), second.getAspectRatio(), TOLERANCE);
            assertEquals(first.getHalfWidth(), second.getHalfWidth(), TOLERANCE);
            assertEquals(first.getHalfHeight(), second.getHalfHeight(), TOLERANCE);
            assertEquals(first.getNear(), second.getNear(), TOLERANCE);
            assertEquals(first.getFar(), second.getFar(), TOLERANCE);
        }
    }

    /**
     * Checks the nodes of two scenes.
     *
     * @param expected expected scene.
     * @param actual   actual scene.
     */
    private static void assertSameNodes(final Scene expected, final Scene actual) {
        assertEquals(expected.getNodeCount(), actual.getNodeCount());
        for (var i = 0; i < expected.getNodeCount(); i++) {
            final var first = expected.getNode(i);
            final var second = actual.getNode(i);
            assertEquals(first.getName(), second.getName());
            assertEquals(parentIndex(first), parentIndex(second));
            assertEquals(first.getCameraIndex(), second.getCameraIndex());
            assertEquals(first.isVisible(), second.isVisible());
            assertArrayEquals(first.getMorphWeights(), second.getMorphWeights(), TOLERANCE);
            assertSameTransform(first.getLocalTransform(), second.getLocalTransform());
        }
    }

    /**
     * Gets the index of the parent of a node.
     *
     * @param node node.
     * @return index of its parent, or {@link Scene#NO_PARENT}.
     */
    private static int parentIndex(final SceneNode node) {
        return node.getParent() != null ? node.getParent().getIndex() : Scene.NO_PARENT;
    }

    /**
     * Checks two transforms of nodes.
     *
     * @param expected expected transform.
     * @param actual   actual transform.
     */
    private static void assertSameTransform(final NodeTransform expected, final NodeTransform actual) {
        assertEquals(expected.getType(), actual.getType());
        if (expected.getType() == NodeTransform.Type.TRANSLATION_ROTATION_SCALE) {
            assertArrayEquals(expected.getTranslation(), actual.getTranslation(), TOLERANCE);
            assertArrayEquals(expected.getRotation(), actual.getRotation(), TOLERANCE);
            assertArrayEquals(expected.getScale(), actual.getScale(), TOLERANCE);
        }
        final var expectedMatrix = new double[MATRIX_LENGTH];
        final var actualMatrix = new double[MATRIX_LENGTH];
        expected.getMatrix(expectedMatrix, 0);
        actual.getMatrix(actualMatrix, 0);
        assertArrayEquals(expectedMatrix, actualMatrix, TOLERANCE);
        assertEquals(expected.getOperations().size(), actual.getOperations().size());
        for (var i = 0; i < expected.getOperations().size(); i++) {
            final var first = expected.getOperations().get(i);
            final var second = actual.getOperations().get(i);
            assertEquals(first.getType(), second.getType());
            assertEquals(first.getName(), second.getName());
            assertArrayEquals(first.getValues(), second.getValues());
        }
    }

    /**
     * Checks the materials of two scenes.
     *
     * @param expected expected scene.
     * @param actual   actual scene.
     */
    private static void assertSameMaterials(final Scene expected, final Scene actual) {
        assertEquals(expected.getMaterials().size(), actual.getMaterials().size());
        for (var i = 0; i < expected.getMaterials().size(); i++) {
            final var first = expected.getMaterials().get(i);
            final var second = actual.getMaterials().get(i);
            assertEquals(i, actual.getMaterialIndex(second));
            assertEquals(first.getId(), second.getId());
            assertEquals(colors(first), colors(second));
            assertEquals(first.isDoubleSided(), second.isDoubleSided());
        }
    }

    /**
     * Describes the colours and factors of a material.
     *
     * @param material material.
     * @return the available ones, in a fixed order.
     */
    private static List<Object> colors(final Material material) {
        final var result = new ArrayList<>();
        result.add(material.isBaseColorAvailable() ? List.of(material.getBaseColorRed(), material.getBaseColorGreen(),
                material.getBaseColorBlue(), material.getBaseColorAlpha()) : List.of());
        result.add(material.isEmissiveColorAvailable() ? List.of(material.getEmissiveColorRed(),
                material.getEmissiveColorGreen(), material.getEmissiveColorBlue()) : List.of());
        result.add(material.isAmbientColorAvailable() ? List.of(material.getAmbientRedColor(),
                material.getAmbientGreenColor(), material.getAmbientBlueColor()) : List.of());
        result.add(material.isDiffuseColorAvailable() ? List.of(material.getDiffuseRedColor(),
                material.getDiffuseGreenColor(), material.getDiffuseBlueColor()) : List.of());
        result.add(material.isSpecularColorAvailable() ? List.of(material.getSpecularRedColor(),
                material.getSpecularGreenColor(), material.getSpecularBlueColor()) : List.of());
        result.add(material.isSpecularCoefficientAvailable() ? material.getSpecularCoefficient() : "none");
        result.add(material.isTransparencyAvailable() ? material.getTransparency() : "none");
        result.add(material.isMetallicFactorAvailable() ? material.getMetallicFactor() : "none");
        result.add(material.isRoughnessFactorAvailable() ? material.getRoughnessFactor() : "none");
        return result;
    }

    /**
     * Checks the skins of two scenes.
     *
     * @param expected expected scene.
     * @param actual   actual scene.
     */
    private static void assertSameSkins(final Scene expected, final Scene actual) {
        assertEquals(expected.getSkins().size(), actual.getSkins().size());
        final var expectedMatrix = new double[MATRIX_LENGTH];
        final var actualMatrix = new double[MATRIX_LENGTH];
        for (var i = 0; i < expected.getSkins().size(); i++) {
            final var first = expected.getSkins().get(i);
            final var second = actual.getSkins().get(i);
            assertEquals(first.getName(), second.getName());
            assertEquals(first.getSkeletonRoot(), second.getSkeletonRoot());
            assertEquals(first.getJointCount(), second.getJointCount());
            for (var joint = 0; joint < first.getJointCount(); joint++) {
                assertEquals(first.getJoint(joint), second.getJoint(joint));
                first.getInverseBindMatrix(joint, expectedMatrix, 0);
                second.getInverseBindMatrix(joint, actualMatrix, 0);
                assertArrayEquals(expectedMatrix, actualMatrix);
            }
        }
    }

    /**
     * Checks the animations of two scenes.
     *
     * @param expected expected scene.
     * @param actual   actual scene.
     */
    private static void assertSameAnimations(final Scene expected, final Scene actual) {
        assertEquals(expected.getAnimations().size(), actual.getAnimations().size());
        for (var i = 0; i < expected.getAnimations().size(); i++) {
            final var first = expected.getAnimations().get(i);
            final var second = actual.getAnimations().get(i);
            assertEquals(first.getName(), second.getName());
            assertEquals(first.getDuration(), second.getDuration());
            assertEquals(first.getChannels().size(), second.getChannels().size());
            for (var j = 0; j < first.getChannels().size(); j++) {
                assertSameChannel(first.getChannels().get(j), second.getChannels().get(j));
            }
        }
    }

    /**
     * Checks two animation channels.
     *
     * @param expected expected channel.
     * @param actual   actual channel.
     */
    private static void assertSameChannel(final AnimationChannel expected, final AnimationChannel actual) {
        assertEquals(expected.getTarget(), actual.getTarget());
        assertEquals(expected.getInterpolation(), actual.getInterpolation());
        assertEquals(expected.getComponentCount(), actual.getComponentCount());
        assertArrayEquals(expected.getTimes(), actual.getTimes());
        assertArrayEquals(expected.getValues(), actual.getValues());
        assertArrayEquals(expected.getInTangents(), actual.getInTangents());
        assertArrayEquals(expected.getOutTangents(), actual.getOutTangents());
        assertArrayEquals(expected.getStartControlTimes(), actual.getStartControlTimes());
        assertArrayEquals(expected.getStartControlValues(), actual.getStartControlValues());
        assertArrayEquals(expected.getEndControlTimes(), actual.getEndControlTimes());
        assertArrayEquals(expected.getEndControlValues(), actual.getEndControlValues());
    }

    /**
     * Checks everything that two poses give.
     *
     * @param expected expected pose.
     * @param actual   actual pose.
     */
    private static void assertSamePose(final ScenePose expected, final ScenePose actual) {
        assertSameNodePoses(expected, actual);
        assertSameSkinPoses(expected, actual);
        assertSameCameraPoses(expected, actual);
        assertSameMaterialPoses(expected, actual);
    }

    /**
     * Checks the matrices, visibility and morph weights of the nodes of two poses.
     *
     * @param expected expected pose.
     * @param actual   actual pose.
     */
    private static void assertSameNodePoses(final ScenePose expected, final ScenePose actual) {
        final var scene = expected.getScene();
        assertEquals(scene.getNodeCount(), actual.getScene().getNodeCount());
        final var first = new float[MATRIX_LENGTH];
        final var second = new float[MATRIX_LENGTH];
        for (var i = 0; i < scene.getNodeCount(); i++) {
            expected.getLocalMatrix(i, first, 0);
            actual.getLocalMatrix(i, second, 0);
            assertArrayEquals(first, second, POSE_TOLERANCE);
            expected.getGlobalMatrix(i, first, 0);
            actual.getGlobalMatrix(i, second, 0);
            assertArrayEquals(first, second, POSE_TOLERANCE);
            assertEquals(expected.getViewMatrix(i, first, 0), actual.getViewMatrix(i, second, 0));
            assertArrayEquals(first, second, POSE_TOLERANCE);
            assertEquals(expected.isLocalVisible(i), actual.isLocalVisible(i));
            assertEquals(expected.isGlobalVisible(i), actual.isGlobalVisible(i));
            assertEquals(expected.getMorphTargetCount(i), actual.getMorphTargetCount(i));
            final var expectedWeights = new float[expected.getMorphTargetCount(i)];
            final var actualWeights = new float[expectedWeights.length];
            expected.getMorphWeights(i, expectedWeights, 0);
            actual.getMorphWeights(i, actualWeights, 0);
            assertArrayEquals(expectedWeights, actualWeights, POSE_TOLERANCE);
        }
    }

    /**
     * Checks the joint matrices of two poses.
     *
     * @param expected expected pose.
     * @param actual   actual pose.
     */
    private static void assertSameSkinPoses(final ScenePose expected, final ScenePose actual) {
        final var expectedSkins = expected.getScene().getSkins();
        final var actualSkins = actual.getScene().getSkins();
        assertEquals(expectedSkins.size(), actualSkins.size());
        for (var i = 0; i < expectedSkins.size(); i++) {
            final var first = new float[expectedSkins.get(i).getJointCount() * MATRIX_LENGTH];
            final var second = new float[actualSkins.get(i).getJointCount() * MATRIX_LENGTH];
            expected.getJointMatrices(expectedSkins.get(i), first, 0);
            actual.getJointMatrices(actualSkins.get(i), second, 0);
            assertArrayEquals(first, second, POSE_TOLERANCE);
        }
    }

    /**
     * Checks the parameters and projections of the cameras of two poses.
     *
     * @param expected expected pose.
     * @param actual   actual pose.
     */
    private static void assertSameCameraPoses(final ScenePose expected, final ScenePose actual) {
        final var cameras = expected.getScene().getCameras();
        assertEquals(cameras.size(), actual.getScene().getCameras().size());
        final var first = new float[MATRIX_LENGTH];
        final var second = new float[MATRIX_LENGTH];
        for (var i = 0; i < cameras.size(); i++) {
            for (final var property : AnimationChannel.Property.values()) {
                if (property.getTargetType() == AnimationChannel.TargetType.CAMERA
                        && Scene.hasProperty(cameras.get(i), property)) {
                    assertEquals(expected.getCameraParameter(i, property), actual.getCameraParameter(i, property),
                            TOLERANCE);
                }
            }
            assertEquals(expected.getProjectionMatrix(i, first, 0), actual.getProjectionMatrix(i, second, 0));
            assertArrayEquals(first, second, POSE_TOLERANCE);
            assertEquals(expected.getProjectionMatrix(i, VIEWPORT_ASPECT_RATIO, first, 0),
                    actual.getProjectionMatrix(i, VIEWPORT_ASPECT_RATIO, second, 0));
            assertArrayEquals(first, second, POSE_TOLERANCE);
        }
    }

    /**
     * Checks the colours and opacities of the materials of two poses.
     *
     * @param expected expected pose.
     * @param actual   actual pose.
     */
    private static void assertSameMaterialPoses(final ScenePose expected, final ScenePose actual) {
        final var count = expected.getScene().getMaterials().size();
        assertEquals(count, actual.getScene().getMaterials().size());
        for (var i = 0; i < count; i++) {
            for (final var property : AnimationChannel.Property.values()) {
                if (property.getTargetType() == AnimationChannel.TargetType.MATERIAL) {
                    final var first = new float[RGBA_LENGTH];
                    final var second = new float[RGBA_LENGTH];
                    assertEquals(expected.getMaterialColor(i, property, first, 0),
                            actual.getMaterialColor(i, property, second, 0));
                    assertArrayEquals(first, second, POSE_TOLERANCE);
                }
            }
        }
    }

    /**
     * Checks the colours and opacities of the first materials of two poses.
     *
     * @param expected expected pose.
     * @param actual   actual pose.
     * @param count    number of materials to be compared.
     */
    private static void assertSameFirstMaterialPoses(final ScenePose expected, final ScenePose actual,
                                                     final int count) {
        for (var i = 0; i < count; i++) {
            for (final var property : AnimationChannel.Property.values()) {
                if (property.getTargetType() == AnimationChannel.TargetType.MATERIAL) {
                    final var first = new float[RGBA_LENGTH];
                    final var second = new float[RGBA_LENGTH];
                    assertEquals(expected.getMaterialColor(i, property, first, 0),
                            actual.getMaterialColor(i, property, second, 0));
                    assertArrayEquals(first, second, POSE_TOLERANCE);
                }
            }
        }
    }
}
