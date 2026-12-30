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
import com.irurueta.geometry.io.AnimationTarget;
import com.irurueta.geometry.io.DataChunk;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.GeometryFeature;
import com.irurueta.geometry.io.MorphTarget;
import com.irurueta.geometry.io.NodeTransform;
import com.irurueta.geometry.io.Scene;
import com.irurueta.geometry.io.SceneCamera;
import com.irurueta.geometry.io.SceneSkin;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests of {@link GLTFSceneNodes}.
 */
class GLTFSceneNodesTest {

    /**
     * Rest weight of a node.
     */
    private static final double NODE_WEIGHT = 0.75;

    /**
     * Default weight of a morph target.
     */
    private static final double DEFAULT_WEIGHT = 0.25;

    /**
     * Error allowed when comparing floats.
     */
    private static final float ERROR = 1e-6f;

    /**
     * Number of values of a matrix.
     */
    private static final int MATRIX_VALUES = 16;

    /**
     * Position of an element of the last row of a matrix.
     */
    private static final int LAST_ROW = 3;

    /**
     * Number of roots of the test of common roots.
     */
    private static final int ROOTS = 4;

    /**
     * Joint of the first position of a palette.
     */
    private static final int FIRST_PALETTE = 3;

    /**
     * Joint of the second position of a palette.
     */
    private static final int SECOND_PALETTE = 5;

    /**
     * Joint whose weight is valid.
     */
    private static final int KEPT_JOINT = 3;

    /**
     * Position of the translation of a matrix.
     */
    private static final int TRANSLATION = 12;

    /**
     * A value that does not fit in a float.
     */
    private static final double TOO_LARGE = 1e300;

    /**
     * A weight that is not normalised.
     */
    private static final float HALF = 0.5f;

    /**
     * A weight that differs from 1 by its precision only.
     */
    private static final float ALMOST_ONE = 0.999999f;

    /**
     * Sets of weights whose sum is within the tolerance of the validator when it is added in double precision, but not
     * when it is added in single precision, as the validator does.
     */
    private static final float[][] ROUNDED_WEIGHTS = {
        {0.48260441f, 0.46548176f, 0.051913228f},
        {0.042330232f, 0.44417405f, 0.23333429f, 0.28016061f},
        {0.12181901f, 0.16210993f, 0.081488311f, 0.074081764f, 0.092195958f, 0.03746317f, 0.14358279f, 0.2872606f}};

    /**
     * Tolerance of the validator for each weight of a vertex that is not 0.
     */
    private static final double VALIDATOR_TOLERANCE = 2e-7;

    /**
     * Verifies that missing arguments are rejected.
     */
    @Test
    void constructor_whenNullArgument_throwsIllegalArgumentException() {
        final var scene = new Scene.Builder().build();
        final var lost = EnumSet.noneOf(GeometryFeature.class);

        assertThrows(IllegalArgumentException.class, () -> new GLTFSceneNodes(null, lost));
        assertThrows(IllegalArgumentException.class, () -> new GLTFSceneNodes(scene, null));
    }

    /**
     * Verifies that values that are the default are left out, that the rotation has the real part last, and that
     * cameras are written.
     */
    @Test
    void getNodes_whenDefaultAndNonDefaultTransforms_writesOnlyNonDefault() {
        final var builder = new Scene.Builder();
        builder.addCamera(SceneCamera.orthographic("c", 1.0, 1.0, 0.0, 1.0));
        builder.addNode(null, Scene.NO_PARENT, NodeTransform.IDENTITY);
        builder.addNode("b", 0, NodeTransform.ofTranslationRotationScale(new double[]{0.0, 1.0, 0.0},
                new double[]{0.0, 0.0, 0.0, 1.0}, new double[]{1.0, 1.0, 2.0}));
        builder.setNodeCamera(1, 0);
        final var lost = EnumSet.noneOf(GeometryFeature.class);

        final var nodes = new GLTFSceneNodes(builder.build(), lost);

        assertEquals(List.of("{\"children\":[1]}", "{\"name\":\"b\",\"camera\":0,\"translation\":[0.0,1.0,0.0],"
                + "\"rotation\":[0.0,0.0,1.0,0.0],\"scale\":[1.0,1.0,2.0]}"), nodes.getNodes());
        assertEquals(1, nodes.getCameras().size());
        assertEquals(List.of(0), nodes.getRootNodes());
        assertTrue(nodes.getExtensionsUsed().isEmpty());
        assertTrue(lost.isEmpty());
    }

    /**
     * Verifies that values that JSON cannot hold are replaced and reported.
     */
    @Test
    void getNodes_whenNonFiniteTransform_writesZeroAndReportsHierarchy() {
        final var builder = new Scene.Builder();
        builder.addNode("a", Scene.NO_PARENT, NodeTransform.ofTranslationRotationScale(
                new double[]{Double.NaN, 1.0, 0.0}, null, null));
        builder.addNode("b", Scene.NO_PARENT, NodeTransform.ofTranslationRotationScale(
                null, null, new double[]{Double.POSITIVE_INFINITY, 1.0, 1.0}));
        final var lost = EnumSet.noneOf(GeometryFeature.class);

        final var nodes = new GLTFSceneNodes(builder.build(), lost).getNodes();

        assertEquals("{\"name\":\"a\",\"translation\":[0.0,1.0,0.0]}", nodes.getFirst());
        assertEquals("{\"name\":\"b\",\"scale\":[0.0,1.0,1.0]}", nodes.getLast());
        assertEquals(Set.of(GeometryFeature.SCENE_HIERARCHY), lost);
    }

    /**
     * Verifies that the nodes with morphed meshes are those of the groups with targets.
     */
    @Test
    void morphedNodesOf_whenSeveralGroups_returnsNodesWithTargets() {
        final var builder = new Scene.Builder();
        builder.addNode("body", Scene.NO_PARENT, NodeTransform.IDENTITY);
        final var lost = EnumSet.noneOf(GeometryFeature.class);
        final var nodes = new GLTFSceneNodes(builder.build(), lost);
        final var weights = new double[]{0.0};

        nodes.addPrimitive(0, GLTFSceneNodes.NONE, new GLTFSceneNodes.Morphing(List.of("a"), weights), null, "{}",
                lost);
        nodes.addPrimitive(0, GLTFSceneNodes.NONE, GLTFSceneNodes.Morphing.NONE, null, "{}", lost);
        nodes.addPrimitive(0, GLTFSceneNodes.NONE, new GLTFSceneNodes.Morphing(List.of("b"), weights), null, "{}",
                lost);

        assertEquals(List.of(0, 2), nodes.morphedNodesOf(0));
    }

    /**
     * Verifies that hidden nodes and nodes whose visibility is animated have the extension.
     */
    @Test
    void getNodes_whenHiddenOrAnimatedVisibility_writesExtension() {
        final var builder = new Scene.Builder();
        builder.addNode("hidden", Scene.NO_PARENT, NodeTransform.IDENTITY);
        builder.addNode("blinking", Scene.NO_PARENT, NodeTransform.IDENTITY);
        builder.setNodeVisible(0, false);
        builder.addAnimation(new Animation("a", List.of(AnimationChannel.step(
                AnimationTarget.of(AnimationChannel.Property.VISIBILITY, 1), new double[]{0.0},
                new double[]{0.0}))));

        final var nodes = new GLTFSceneNodes(builder.build(), EnumSet.noneOf(GeometryFeature.class));

        assertTrue(nodes.getNodes().getFirst().contains("\"KHR_node_visibility\":{\"visible\":false}"));
        assertTrue(nodes.getNodes().getLast().contains("\"KHR_node_visibility\":{\"visible\":true}"));
        assertEquals(List.of("KHR_node_visibility"), nodes.getExtensionsUsed());
    }

    /**
     * Verifies that sets of roots that share one are merged under one node.
     */
    @Test
    void getNodes_whenSkinsShareRoots_addsOneCommonRoot() {
        final var builder = new Scene.Builder();
        for (var i = 0; i < ROOTS; i++) {
            builder.addNode("n" + i, Scene.NO_PARENT, NodeTransform.IDENTITY);
        }
        builder.addSkin(new SceneSkin(null, new int[]{0, 1}, null, SceneSkin.NO_SKELETON_ROOT));
        builder.addSkin(new SceneSkin(null, new int[]{2, 1}, null, SceneSkin.NO_SKELETON_ROOT));

        final var nodes = new GLTFSceneNodes(builder.build(), EnumSet.noneOf(GeometryFeature.class));

        assertEquals("{\"children\":[0,1,2]}", nodes.getNodes().getLast());
        assertEquals(List.of(ROOTS - 1, ROOTS), nodes.getRootNodes());
    }

    /**
     * Verifies that a skeleton root is written only when it is over all the joints.
     */
    @Test
    void addSkin_whenSkeletonRootIsNotOverJoints_leavesItOutAndReportsSkinning() {
        final var builder = new Scene.Builder();
        builder.addNode("root", Scene.NO_PARENT, NodeTransform.IDENTITY);
        builder.addNode("child", 0, NodeTransform.IDENTITY);
        builder.addNode("leaf", 1, NodeTransform.IDENTITY);
        builder.addSkin(new SceneSkin("ok", new int[]{1, 2}, null, 1));
        builder.addSkin(new SceneSkin(null, new int[]{0, 1}, null, 1));
        final var nodes = new GLTFSceneNodes(builder.build(), EnumSet.noneOf(GeometryFeature.class));
        final var first = EnumSet.noneOf(GeometryFeature.class);
        final var second = EnumSet.noneOf(GeometryFeature.class);

        nodes.addSkin(0, first);
        nodes.addSkin(1, second);

        assertEquals(2, nodes.getSkinCount());
        assertEquals("{\"name\":\"ok\",\"inverseBindMatrices\":0,\"skeleton\":1,\"joints\":[1,2]}",
                nodes.getSkins().getFirst());
        assertEquals("{\"inverseBindMatrices\":1,\"joints\":[0,1]}", nodes.getSkins().getLast());
        assertTrue(first.isEmpty());
        assertEquals(Set.of(GeometryFeature.SKINNING), second);
    }

    /**
     * Verifies that a node that is a joint of a skin more than once is replaced by child nodes of its own in the
     * repeated positions, because glTF does not allow repeated joints.
     */
    @Test
    void addSkin_whenRepeatedJoint_addsChildNodeForEachRepetition() {
        final var builder = new Scene.Builder();
        builder.addNode("joint", Scene.NO_PARENT, NodeTransform.IDENTITY);
        builder.addSkin(new SceneSkin(null, new int[]{0, 0, 0}, null, 0));
        final var nodes = new GLTFSceneNodes(builder.build(), EnumSet.noneOf(GeometryFeature.class));
        final var lost = EnumSet.noneOf(GeometryFeature.class);

        nodes.addSkin(1, lost);

        assertEquals(List.of("{\"inverseBindMatrices\":1,\"skeleton\":0,\"joints\":[0,1,2]}"), nodes.getSkins());
        assertEquals(List.of("{\"name\":\"joint\",\"children\":[1,2]}", "{}", "{}"), nodes.getNodes());
        assertEquals(List.of(0), nodes.getRootNodes());
        assertTrue(lost.isEmpty());
    }

    /**
     * Verifies that inverse bind matrices get the exact last row of affine transforms, and that what changes is
     * reported.
     */
    @Test
    void inverseBindMatrices_whenNotAffineOrTooLarge_fixesAndReportsSkinning() {
        final var matrix = new double[MATRIX_VALUES];
        for (var i = 0; i < MATRIX_VALUES; i += LAST_ROW + 2) {
            matrix[i] = 1.0;
        }
        matrix[LAST_ROW] = 1.0;
        matrix[TRANSLATION] = TOO_LARGE;
        final var builder = new Scene.Builder();
        builder.addNode("joint", Scene.NO_PARENT, NodeTransform.IDENTITY);
        builder.addSkin(new SceneSkin(null, new int[]{0}, matrix, SceneSkin.NO_SKELETON_ROOT));
        final var nodes = new GLTFSceneNodes(builder.build(), EnumSet.noneOf(GeometryFeature.class));
        final var lost = EnumSet.noneOf(GeometryFeature.class);

        final var result = nodes.inverseBindMatrices(0, lost);

        assertEquals(0.0f, result[LAST_ROW]);
        assertEquals(0.0f, result[TRANSLATION]);
        assertEquals(1.0f, result[MATRIX_VALUES - 1]);
        assertEquals(Set.of(GeometryFeature.SKINNING), lost);
    }

    /**
     * Verifies that repeated joints are added together, joints without weight are 0 and palettes are resolved.
     */
    @Test
    void influences_whenRepeatedJointsAndPalette_mergesThem() {
        final var chunk = chunk(new short[]{0, 1, 0, 1, 1}, new float[]{0.25f, 0.25f, 0.25f, 0.25f, 0.0f});
        chunk.setJointPalette(new int[]{FIRST_PALETTE, SECOND_PALETTE});
        final var lost = EnumSet.noneOf(GeometryFeature.class);

        final var result = GLTFSceneNodes.influences(chunk, lost);

        assertEquals(2, result.sets());
        assertArrayEquals(new short[]{FIRST_PALETTE, SECOND_PALETTE, 0, 0, 0, 0, 0, 0}, result.joints());
        assertArrayEquals(new float[]{HALF, HALF, 0, 0, 0, 0, 0, 0}, result.weights(), ERROR);
        assertTrue(lost.isEmpty());
    }

    /**
     * Verifies that a vertex without weights gets the first joint.
     */
    @Test
    void influences_whenNoWeights_givesJointZero() {
        final var lost = EnumSet.noneOf(GeometryFeature.class);

        final var result = GLTFSceneNodes.influences(chunk(new short[]{2, 1}, new float[]{0.0f, 0.0f}), lost);

        assertArrayEquals(new short[]{0, 0, 0, 0}, result.joints());
        assertArrayEquals(new float[]{1.0f, 0.0f, 0.0f, 0.0f}, result.weights(), ERROR);
        assertTrue(lost.isEmpty());
    }

    /**
     * Verifies that weights that do not add up to 1 are normalised and reported.
     */
    @Test
    void influences_whenWeightsNotNormalised_normalisesAndReportsSkinning() {
        final var lost = EnumSet.noneOf(GeometryFeature.class);

        final var result = GLTFSceneNodes.influences(chunk(new short[]{0, 1}, new float[]{HALF, 1.5f}), lost);

        assertArrayEquals(new float[]{0.25f, 0.75f, 0.0f, 0.0f}, result.weights(), ERROR);
        assertEquals(Set.of(GeometryFeature.SKINNING), lost);
    }

    /**
     * Verifies that weights that only differ from 1 by their precision are normalised without reporting anything.
     */
    @Test
    void influences_whenWeightsDifferByPrecision_normalisesWithoutReport() {
        final var lost = EnumSet.noneOf(GeometryFeature.class);

        final var result = GLTFSceneNodes.influences(chunk(new short[]{0}, new float[]{ALMOST_ONE}), lost);

        assertEquals(1.0f, result.weights()[0]);
        assertTrue(lost.isEmpty());
    }

    /**
     * Verifies that weights are normalised when their sum, added in single precision as the validator does (one
     * component of every set at a time), is out of its tolerance.
     */
    @Test
    void influences_whenSinglePrecisionSumIsOutOfTolerance_normalises() {
        for (final var weights : ROUNDED_WEIGHTS) {
            final var joints = new short[weights.length];
            for (var i = 0; i < joints.length; i++) {
                joints[i] = (short) i;
            }
            final var lost = EnumSet.noneOf(GeometryFeature.class);

            final var result = GLTFSceneNodes.influences(chunk(joints, weights), lost).weights();

            var sum = 0.0f;
            var tolerance = 0.0;
            for (var component = 0; component < GLTFSceneNodes.INFLUENCES_PER_SET; component++) {
                for (var i = component; i < result.length; i += GLTFSceneNodes.INFLUENCES_PER_SET) {
                    if (result[i] != 0.0f) {
                        sum += result[i];
                        tolerance += VALIDATOR_TOLERANCE;
                    }
                }
            }
            assertTrue(Math.abs(sum - 1.0) <= tolerance);
            assertTrue(lost.isEmpty());
        }
    }

    /**
     * Verifies that negative and non-finite weights are left out and reported.
     */
    @Test
    void influences_whenWeightsNegativeOrNotFinite_leavesThemOutAndReportsSkinning() {
        final var lost = EnumSet.noneOf(GeometryFeature.class);

        final var result = GLTFSceneNodes.influences(
                chunk(new short[]{1, 2, KEPT_JOINT}, new float[]{-1.0f, Float.POSITIVE_INFINITY, 1.0f}), lost);

        assertArrayEquals(new short[]{0, 0, KEPT_JOINT, 0}, result.joints());
        assertArrayEquals(new float[]{0.0f, 0.0f, 1.0f, 0.0f}, result.weights(), ERROR);
        assertEquals(Set.of(GeometryFeature.SKINNING), lost);
    }

    /**
     * Verifies that the weights of a chunk are those of its node, or else the default ones of its targets.
     *
     * @throws Exception never happens.
     */
    @Test
    void morphingOf_whenNodeWithOrWithoutWeights_returnsNodeOrDefaultWeights() throws Exception {
        final var builder = new Scene.Builder();
        builder.addNode("weighted", Scene.NO_PARENT, NodeTransform.IDENTITY);
        builder.addNode("plain", Scene.NO_PARENT, NodeTransform.IDENTITY);
        builder.setNodeMorphWeights(0, new double[]{NODE_WEIGHT});
        final var nodes = new GLTFSceneNodes(builder.build(), EnumSet.noneOf(GeometryFeature.class));
        final var targets = List.of(new MorphTarget("a", DEFAULT_WEIGHT, null, null));

        final var weighted = nodes.morphingOf(0, targets);
        final var plain = nodes.morphingOf(1, targets);
        final var root = nodes.morphingOf(GLTFSceneNodes.NONE, targets);

        assertEquals(List.of("a"), weighted.names());
        assertArrayEquals(new double[]{NODE_WEIGHT}, weighted.weights());
        assertArrayEquals(new double[]{DEFAULT_WEIGHT}, plain.weights());
        assertArrayEquals(new double[]{DEFAULT_WEIGHT}, root.weights());
    }

    /**
     * Verifies that a node whose weights are not as many as the targets of a chunk is rejected.
     */
    @Test
    void morphingOf_whenWeightCountDiffers_throwsGeometryDataException() {
        final var builder = new Scene.Builder();
        builder.addNode("weighted", Scene.NO_PARENT, NodeTransform.IDENTITY);
        builder.setNodeMorphWeights(0, new double[]{NODE_WEIGHT, NODE_WEIGHT});
        final var nodes = new GLTFSceneNodes(builder.build(), EnumSet.noneOf(GeometryFeature.class));
        final var targets = List.of(new MorphTarget("a", DEFAULT_WEIGHT, null, null));

        assertThrows(GeometryDataException.class, () -> nodes.morphingOf(0, targets));
    }

    /**
     * Creates a chunk of one vertex with influences.
     *
     * @param joints  joints of the vertex.
     * @param weights weights of the vertex.
     * @return a new chunk.
     */
    private static DataChunk chunk(final short[] joints, final float[] weights) {
        final var chunk = new DataChunk();
        chunk.setInfluencesPerVertex(joints.length);
        chunk.setJointIndicesData(joints);
        chunk.setJointWeightsData(weights);
        return chunk;
    }
}
