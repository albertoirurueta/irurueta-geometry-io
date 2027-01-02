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

import com.irurueta.geometry.io.AnimationChannel;
import com.irurueta.geometry.io.AnimationSampler;
import com.irurueta.geometry.io.ChunkVertexAnimator;
import com.irurueta.geometry.io.DataChunk;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.NodeTransform;
import com.irurueta.geometry.io.Scene;
import com.irurueta.geometry.io.SceneNode;
import com.irurueta.geometry.io.ScenePose;
import com.irurueta.geometry.io.VertexAnimation;
import com.irurueta.geometry.io.VertexAnimationBinding;
import com.irurueta.geometry.io.internal.core.VertexFrameStore;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link USDASceneBuilder}.
 */
class USDASceneBuilderTest {

    /**
     * Number of coordinates of the three points of a triangle.
     */
    private static final int TRIANGLE_VALUES = 9;

    /**
     * Seconds of the first position sample.
     */
    private static final double FIRST_SECONDS = 0.5;

    /**
     * Number of channels of an animated joint.
     */
    private static final int JOINT_CHANNELS = 3;

    /**
     * Number of joints of a skin with the node of the mesh.
     */
    private static final int JOINTS_WITH_MESH = 3;

    /**
     * Translation in X of the geometry bind transform.
     */
    private static final double BIND_X = 5.0;

    /**
     * Number of blend shapes of the morphed mesh.
     */
    private static final int BLEND_SHAPES = 3;

    /**
     * Number of children of the root node.
     */
    private static final int ROOT_CHILDREN = 3;

    /**
     * Position at a quarter of the animation of the transform.
     */
    private static final double HALFWAY_X = 5.0;

    /**
     * Time at which the prim is still hidden.
     */
    private static final double STILL_HIDDEN_TIME = 0.6;

    /**
     * Time at which the prim is visible.
     */
    private static final double SHOWN_TIME = 0.8;

    /**
     * Time at which the prim is hidden again.
     */
    private static final double HIDDEN_AGAIN_TIME = 1.5;

    /**
     * Number of channels of the animated colors.
     */
    private static final int COLOR_CHANNELS = 3;

    /**
     * Value at a quarter of the way from 0 to 1.
     */
    private static final double QUARTER = 0.25;

    /**
     * Number of influences of each point.
     */
    private static final int INFLUENCES = 4;

    /**
     * Maximum difference between doubles.
     */
    private static final double TOLERANCE = 1e-6;

    /**
     * Number of values of a matrix.
     */
    private static final int MATRIX_VALUES = 16;

    /**
     * Position of the translation in a matrix in column-major order.
     */
    private static final int TRANSLATION_X = 12;

    /**
     * Number of values of a color with alpha.
     */
    private static final int RGBA = 4;

    /**
     * Position of the translation in Y in a matrix in column-major order.
     */
    private static final int TRANSLATION_Y = 13;

    /**
     * Identity matrix.
     */
    private static final String IDENTITY = "((1, 0, 0, 0), (0, 1, 0, 0), (0, 0, 1, 0), (0, 0, 0, 1))";

    /**
     * Matrix that translates one unit in Y.
     */
    private static final String ABOVE = "((1, 0, 0, 0), (0, 1, 0, 0), (0, 0, 1, 0), (0, 1, 0, 1))";

    /**
     * Mesh with all its points bound to one joint.
     */
    private static final String SKINNED_MESH = """
                def Mesh "mesh"
                {
                    int[] faceVertexCounts = [3]
                    int[] faceVertexIndices = [0, 1, 2]
                    point3f[] points = [(0, 0, 0), (1, 0, 0), (0, 1, 0)]
                    uniform token[] skel:joints = ["a", "a/b"]
                    int[] primvars:skel:jointIndices = [0, 1, 1] (
                        elementSize = 1
                        interpolation = "vertex"
                    )
                    float[] primvars:skel:jointWeights = [1, 1, 1] (
                        elementSize = 1
                        interpolation = "vertex"
                    )
                }
            """;

    /**
     * Mesh with three blend shapes, of which only the first one has normal offsets.
     */
    private static final String MORPHED_MESH = """
                def Mesh "mesh"
                {
                    int[] faceVertexCounts = [3]
                    int[] faceVertexIndices = [0, 1, 2]
                    point3f[] points = [(0, 0, 0), (1, 0, 0), (0, 1, 0)]
                    normal3f[] normals = [(0, 0, 1), (0, 0, 1), (0, 0, 1)]
                    uniform token[] skel:blendShapes = ["smile", "sad", "none"]
                    rel skel:blendShapeTargets = [</root/mesh/smile>, </root/mesh/sad>, </root/mesh/sad>]
                    def BlendShape "smile"
                    {
                        uniform vector3f[] offsets = [(0, 0, 1)]
                        uniform vector3f[] normalOffsets = [(0, 1, 0)]
                        uniform uint[] pointIndices = [1]
                    }
                    def BlendShape "sad"
                    {
                        uniform vector3f[] offsets = [(0, 0, 1), (0, 0, 1), (0, 0, 1)]
                    }
                }
            """;

    /**
     * Start of a layer, with a rate of 10 time codes per second that starts at time code 10.
     */
    private static final String HEADER = """
            #usda 1.0
            (
                timeCodesPerSecond = 10
                startTimeCode = 10
                endTimeCode = 30
            )

            """;

    /**
     * Duration in seconds of the layers with {@link #HEADER}.
     */
    private static final double DURATION = 2.0;

    /**
     * Triangle mesh that is bound to a material.
     */
    private static final String MESH = """
                def Mesh "mesh"
                {
                    int[] faceVertexCounts = [3]
                    int[] faceVertexIndices = [0, 1, 2]
                    point3f[] points = [(0, 0, 0), (1, 0, 0), (0, 1, 0)]
                    rel material:binding = </Material>
                }
            """;

    /**
     * Material that animates its colours, and one that is not used.
     */
    private static final String MATERIALS = """
            def Material "Material"
            {
                token outputs:surface.connect = </Material/Surface.outputs:surface>
                def Shader "Surface"
                {
                    uniform token info:id = "UsdPreviewSurface"
                    color3f inputs:diffuseColor.timeSamples = {10: (1, 0, 0), 30: (0, 1, 0)}
                    float inputs:opacity.timeSamples = {10: 1, 20: 0.5}
                    color3f inputs:emissiveColor.timeSamples = {10: (0, 0, 0), 30: (0, 0, 1)}
                    token outputs:surface
                }
            }
            def Material "Unused"
            {
                token outputs:surface.connect = </Unused/Surface.outputs:surface>
                def Shader "Surface"
                {
                    uniform token info:id = "UsdPreviewSurface"
                    float inputs:opacity.timeSamples = {10: 1}
                    token outputs:surface
                }
            }
            """;

    /**
     * Bytes of two frames of the points of a triangle and two of its normals.
     */
    private static final long POINTS_AND_NORMALS_BYTES = 144L;

    /**
     * Bytes of two frames of the points of a triangle.
     */
    private static final long TWO_FRAMES_BYTES = 72L;

    /**
     * Limit that holds the first and third of the animations of {@link #THREE_ANIMATIONS}, whose sizes are 72, 108 and
     * 36 bytes, but not the second one.
     */
    private static final long SOME_FIT_BYTES = 110L;

    /**
     * Number of elements that do not fit in an array.
     */
    private static final long TOO_MANY_ELEMENTS = Integer.MAX_VALUE / 3;

    /**
     * Time in seconds of the second sample, at time code 25.
     */
    private static final double SECOND_SECONDS = 1.5;

    /**
     * Samples of the points of a triangle that moves 2 units in Z, at time codes 15 and 25.
     */
    private static final String POINT_SAMPLES = "point3f[] points.timeSamples = {"
            + "15: [(0, 0, 0), (1, 0, 0), (0, 1, 0)], 25: [(0, 0, 2), (1, 0, 2), (0, 1, 2)]}";

    /**
     * Samples of the normals of a triangle.
     */
    private static final String NORMAL_SAMPLES = "normal3f[] normals.timeSamples = {"
            + "10: [(0, 0, 1), (0, 0, 1), (0, 0, 1)], 30: [(0, 1, 0), (0, 1, 0), (0, 1, 0)]}";

    /**
     * Three meshes whose points are animated with two, three and one frames.
     */
    private static final String THREE_ANIMATIONS = animatedMesh("first", POINT_SAMPLES)
            + animatedMesh("second", "point3f[] points.timeSamples = {"
            + "10: [(0, 0, 0), (1, 0, 0), (0, 1, 0)], 20: [(0, 0, 1), (1, 0, 1), (0, 1, 1)], "
            + "30: [(0, 0, 2), (1, 0, 2), (0, 1, 2)]}")
            + animatedMesh("third", "point3f[] points.timeSamples = {10: [(0, 0, 3), (1, 0, 3), (0, 1, 3)]}");

    /**
     * The joints of a skeleton are nodes under its node, which its animation animates; those that it does not name keep
     * their rest transform.
     *
     * @throws Exception never happens.
     */
    @Test
    void build_whenSkeletonIsPartlyAnimated_givesJointNodesAndChannels() throws Exception {
        try (final var model = build(skinned(
                """
                        uniform token[] joints = ["a/b"]
                        float3[] translations.timeSamples = {10: [(0, 2, 0)], 30: [(0, 4, 0)]}
                        quatf[] rotations = [(1, 0, 0, 0)]
                        half3[] scales = [(1, 1, 1)]
                """, SKINNED_MESH))) {
            final var scene = model.getScene();
            final var skeleton = node(scene, "skeleton");
            final var a = node(scene, "a");
            final var b = node(scene, "b");

            assertSame(skeleton, a.getParent());
            assertSame(a, b.getParent());
            assertEquals(NodeTransform.Type.MATRIX, a.getLocalTransform().getType());
            assertEquals(NodeTransform.Type.TRANSLATION_ROTATION_SCALE, b.getLocalTransform().getType());
            assertArrayEquals(new double[]{0.0, 1.0, 0.0}, b.getLocalTransform().getTranslation(), TOLERANCE);
            final var channels = scene.getAnimations().getFirst().getChannels();
            assertEquals(JOINT_CHANNELS, channels.size());
            assertEquals(2, channels.getFirst().getKeyframeCount());
            // constant values are channels of one keyframe
            assertEquals(1, channels.get(1).getKeyframeCount());
            assertEquals(1, channels.get(2).getKeyframeCount());

            final var skin = model.getBinding(0).deformation().skin();
            assertEquals(List.of(skin), scene.getSkins());
            assertEquals(2, skin.getJointCount());
            assertEquals(a.getIndex(), skin.getJoint(0));
            assertEquals(b.getIndex(), skin.getJoint(1));
            assertEquals(skeleton.getIndex(), skin.getSkeletonRoot());
            final var matrices = new float[2 * MATRIX_VALUES];
            pose(scene, 1.0).getJointMatrices(skin, matrices, 0);
            // at 1 second the child has moved from 1 to 3 in Y
            assertEquals(2.0f, matrices[MATRIX_VALUES + TRANSLATION_Y], TOLERANCE);
            assertEquals(0.0f, matrices[TRANSLATION_Y], TOLERANCE);
        }
    }

    /**
     * An animation can have only one of translations, rotations and scales.
     *
     * @throws Exception never happens.
     */
    @Test
    void build_whenOnlyOneTransformPartIsAnimated_givesOnlyItsChannel() throws Exception {
        for (final var attribute : List.of("float3[] translations = [(1, 0, 0)]", "quatf[] rotations = [(1, 0, 0, 0)]",
                "half3[] scales = [(2, 2, 2)]")) {
            try (final var model = build(skinned("uniform token[] joints = [\"a\"]\n" + attribute, ""))) {
                assertEquals(1, model.getScene().getAnimations().getFirst().getChannels().size(), attribute);
            }
        }
    }

    /**
     * Joints without animated values keep their rest transform, and empty arrays without joints animate nothing.
     *
     * @throws Exception never happens.
     */
    @Test
    void build_whenNothingToAnimate_givesNoAnimation() throws Exception {
        for (final var animation : List.of("uniform token[] joints = [\"a\"]", "float3[] translations = []",
                "float3[] translations.timeSamples = {10: []}")) {
            try (final var model = build(skinned(animation, ""))) {
                assertTrue(model.getScene().getAnimations().isEmpty(), animation);
                assertEquals(NodeTransform.Type.MATRIX,
                        node(model.getScene(), "a").getLocalTransform().getType(), animation);
            }
        }
    }

    /**
     * The joints of a mesh can be a part of those of the skeleton in another order, and its influences are staged with
     * those of the skeleton.
     *
     * @throws Exception never happens.
     */
    @Test
    void build_whenMeshHasItsOwnJoints_mapsInfluences() throws Exception {
        try (final var model = build(skinned("", """
                    def Mesh "mesh"
                    {
                        int[] faceVertexCounts = [3]
                        int[] faceVertexIndices = [0, 1, 2]
                        point3f[] points = [(0, 0, 0), (1, 0, 0), (0, 1, 0)]
                        uniform token[] skel:joints = ["a/b", "a"]
                        int[] primvars:skel:jointIndices = [0, 1, 0] (
                            elementSize = 1
                            interpolation = "vertex"
                        )
                        float[] primvars:skel:jointWeights = [1, 1, 1] (
                            elementSize = 1
                            interpolation = "vertex"
                        )
                    }
                """))) {
            assertArrayEquals(new int[]{1, 0, 0, 0, 0, 0, 0, 0, 1, 0, 0, 0},
                    joints(model.getBinding(0), 3 * INFLUENCES));
        }
    }

    /**
     * Meshes of the same skeleton share its skin unless a point has no weight, which needs the node of the mesh as one
     * more joint with the identity as inverse bind matrix, while the other joints have the geometry bind transform.
     *
     * @throws Exception never happens.
     */
    @Test
    void build_whenPointHasNoWeight_addsTheNodeOfTheMeshAsJoint() throws Exception {
        final var unweighted = SKINNED_MESH.replace("\"mesh\"", "\"free\"")
                .replace("float[] primvars:skel:jointWeights = [1, 1, 1]",
                        "float[] primvars:skel:jointWeights = [1, 0, 1]")
                .replace("uniform token[] skel:joints", "matrix4d primvars:skel:geomBindTransform = "
                        + "((1, 0, 0, 0), (0, 1, 0, 0), (0, 0, 1, 0), (5, 0, 0, 1))\n"
                        + "uniform token[] skel:joints");

        try (final var model = build(skinned("", SKINNED_MESH + SKINNED_MESH.replace("\"mesh\"", "\"other\"")
                + unweighted))) {
            final var scene = model.getScene();

            assertEquals(2, scene.getSkins().size());
            final var shared = model.getBinding(0).deformation().skin();
            assertSame(shared, model.getBinding(1).deformation().skin());
            final var own = model.getBinding(2).deformation().skin();
            assertEquals(JOINTS_WITH_MESH, own.getJointCount());
            assertEquals(node(scene, "free").getIndex(), own.getJoint(2));
            final var inverse = new double[MATRIX_VALUES];
            own.getInverseBindMatrix(2, inverse, 0);
            assertEquals(0.0, inverse[TRANSLATION_X], TOLERANCE);
            own.getInverseBindMatrix(0, inverse, 0);
            assertEquals(BIND_X, inverse[TRANSLATION_X], TOLERANCE);
            assertEquals(2, joints(model.getBinding(2), 3 * INFLUENCES)[INFLUENCES]);
        }
    }

    /**
     * A bind transform with a very small value has an inverse whose product with the geometry bind transform
     * overflows.
     */
    @Test
    void build_whenInverseBindMatrixIsNotFinite_throwsDataException() {
        final var text = skinned("", SKINNED_MESH.replace("uniform token[] skel:joints",
                "matrix4d primvars:skel:geomBindTransform = "
                        + "((1, 0, 0, 0), (0, 1, 0, 0), (0, 0, 1, 0), (10, 0, 0, 1))\n"
                        + "uniform token[] skel:joints")).replace(IDENTITY + ", " + ABOVE,
                "((3e-308, 0, 0, 0), (0, 1, 0, 0), (0, 0, 1, 0), (0, 0, 0, 1)), " + ABOVE);

        final var e = assertThrows(GeometryDataException.class, () -> build(text));

        assertTrue(e.getMessage().contains("inverse bind matrices of the skin are not finite"), e.getMessage());
    }

    /**
     * The geometry bind transform is part of the skin, so meshes of the same skeleton share the skin only when they
     * have the same one.
     *
     * @throws Exception never happens.
     */
    @Test
    void build_whenGeometryBindTransformsDiffer_givesOneSkinForEach() throws Exception {
        final var bound = SKINNED_MESH.replace("uniform token[] skel:joints",
                "matrix4d primvars:skel:geomBindTransform = "
                        + "((1, 0, 0, 0), (0, 1, 0, 0), (0, 0, 1, 0), (5, 0, 0, 1))\n"
                        + "uniform token[] skel:joints");

        try (final var model = build(skinned("", SKINNED_MESH + bound.replace("\"mesh\"", "\"first\"")
                + bound.replace("\"mesh\"", "\"second\"")))) {
            assertEquals(2, model.getScene().getSkins().size());
            final var skin = model.getBinding(1).deformation().skin();
            assertNotSame(model.getBinding(0).deformation().skin(), skin);
            assertSame(skin, model.getBinding(2).deformation().skin());
            final var inverse = new double[MATRIX_VALUES];
            skin.getInverseBindMatrix(1, inverse, 0);
            assertEquals(BIND_X, inverse[TRANSLATION_X], TOLERANCE);
            assertEquals(-1.0, inverse[TRANSLATION_Y], TOLERANCE);
        }
    }

    /**
     * The joints of a mesh can be declared by one of its ancestors.
     *
     * @throws Exception never happens.
     */
    @Test
    void build_whenJointsAreDeclaredByAnAncestor_mapsInfluences() throws Exception {
        final var mesh = SKINNED_MESH.replace("uniform token[] skel:joints = [\"a\", \"a/b\"]", "");

        try (final var model = build(skinned("", """
                    def Scope "group"
                    {
                        uniform token[] skel:joints = ["a/b", "a"]
                """ + mesh + "    }\n"))) {
            assertArrayEquals(new int[]{1, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0},
                    joints(model.getBinding(0), 3 * INFLUENCES));
        }
    }

    /**
     * The weights of the blend shapes of a mesh follow the animation of its skeleton, not the one that the mesh
     * inherits from another prim.
     *
     * @throws Exception never happens.
     */
    @Test
    void build_whenMeshInheritsAnotherAnimation_usesThatOfItsSkeleton() throws Exception {
        final var text = skinned("""
                        uniform token[] blendShapes = ["smile"]
                        float[] blendShapeWeights.timeSamples = {10: [1], 30: [1]}
                """, """
                    def SkelAnimation "other"
                    {
                        uniform token[] blendShapes = ["smile"]
                        float[] blendShapeWeights.timeSamples = {10: [0.25], 30: [0.75]}
                    }
                """ + MORPHED_MESH).replace("def Skeleton \"skeleton\"\n    {",
                "def Skeleton \"skeleton\"\n    {\n        rel skel:animationSource = </root/other>");

        try (final var model = build(text)) {
            final var scene = model.getScene();
            final var weights = new float[BLEND_SHAPES];
            pose(scene, 1.0).getMorphWeights(node(scene, "mesh").getIndex(), weights, 0);

            assertArrayEquals(new float[]{0.5f, 0.0f, 0.0f}, weights, (float) TOLERANCE);
        }
    }

    /**
     * Each skeleton has its own joints and skin, and a mesh takes the skeleton and the animation from its ancestors.
     *
     * @throws Exception never happens.
     */
    @Test
    void build_whenTwoSkeletons_givesTwoSkins() throws Exception {
        final var rig = """
                def SkelRoot "%1$s" (
                )
                {
                    rel skel:skeleton = </%1$s/skeleton>
                    rel skel:animationSource = </%1$s/animation>
                    def Skeleton "skeleton"
                    {
                        uniform token[] joints = ["a", "a/b"]
                        uniform matrix4d[] bindTransforms = [%2$s, %2$s]
                    }
                    def SkelAnimation "animation"
                    {
                        uniform token[] joints = ["a"]
                        float3[] translations = [(1, 0, 0)]
                    }
                    def Scope "group"
                    {
                        %3$s
                    }
                }
                """;
        final var mesh = SKINNED_MESH.replace("uniform token[] skel:joints = [\"a\", \"a/b\"]", "");

        try (final var model = build(HEADER + String.format(rig, "first", IDENTITY, mesh)
                + String.format(rig, "second", IDENTITY, mesh))) {
            final var scene = model.getScene();

            assertEquals(2, scene.getSkins().size());
            assertNotSame(model.getBinding(0).deformation().skin(), model.getBinding(1).deformation().skin());
            assertEquals(2, scene.getAnimations().getFirst().getChannels().size());
        }
    }

    /**
     * The animation of a skeleton can be bound to its meshes instead of to it.
     *
     * @throws Exception never happens.
     */
    @Test
    void build_whenAnimationIsBoundToTheMesh_animatesTheSkeleton() throws Exception {
        final var mesh = SKINNED_MESH.replace("uniform token[] skel:joints",
                "rel skel:animationSource = </root/animation>\nuniform token[] skel:joints");
        final var text = skinned("""
                        uniform token[] joints = ["a"]
                        float3[] translations = [(1, 0, 0)]
                """, mesh).replace("    rel skel:animationSource = </root/animation>\n    def Skeleton",
                "    def Skeleton");

        try (final var model = build(text)) {
            assertEquals(1, model.getScene().getAnimations().getFirst().getChannels().size());
        }
    }

    /**
     * A mesh outside a skeleton root is rigid even if it is bound to a skeleton.
     *
     * @throws Exception never happens.
     */
    @Test
    void build_whenMeshIsOutsideSkelRoot_isRigid() throws Exception {
        try (final var model = build(skinned("", "") + SKINNED_MESH.replace("uniform token[] skel:joints",
                "rel skel:skeleton = </root/skeleton>\nuniform token[] skel:joints"))) {
            assertTrue(model.getScene().getSkins().isEmpty());
            assertNull(model.getBinding(0).deformation());
        }
    }

    /**
     * A mesh with blend shapes has a morph target for each one, rest weights of 0 and a channel with the weights in its
     * order, with 0 for the shapes that the animation does not have.
     *
     * @throws Exception never happens.
     */
    @Test
    void build_whenMeshHasBlendShapes_givesTargetsAndWeights() throws Exception {
        try (final var model = build(skinned("""
                        uniform token[] blendShapes = ["sad", "other", "smile"]
                        float[] blendShapeWeights.timeSamples = {10: [0.25, 1, 0.5], 30: [0.75, 1, 1]}
                """, MORPHED_MESH))) {
            final var scene = model.getScene();
            final var mesh = node(scene, "mesh");
            final var deformation = model.getBinding(0).deformation();

            assertNull(deformation.skin());
            assertEquals(BLEND_SHAPES, deformation.targets().size());
            assertEquals("smile", deformation.targets().getFirst().name());
            assertNotNull(deformation.targets().getFirst().normals());
            assertNull(deformation.targets().get(1).normals());
            assertEquals(BLEND_SHAPES, mesh.getMorphTargetCount());
            assertArrayEquals(new double[]{0.0, 0.0, 0.0}, mesh.getMorphWeights(), 0.0);
            final var weights = new float[BLEND_SHAPES];
            pose(scene, 1.0).getMorphWeights(mesh.getIndex(), weights, 0);
            assertArrayEquals(new float[]{0.75f, 0.5f, 0.0f}, weights, (float) TOLERANCE);
        }
    }

    /**
     * Without weights in the animation, or without animation, the targets have no channel.
     *
     * @throws Exception never happens.
     */
    @Test
    void build_whenNoWeights_givesNoWeightChannel() throws Exception {
        try (final var model = build(skinned("", MORPHED_MESH));
             final var unbound = build(skinned("", MORPHED_MESH).replace(
                     "rel skel:animationSource = </root/animation>", ""))) {
            assertTrue(model.getScene().getAnimations().isEmpty());
            assertTrue(unbound.getScene().getAnimations().isEmpty());
            assertEquals(BLEND_SHAPES, unbound.getBinding(0).deformation().targets().size());
        }
    }

    /**
     * The rest transform of an animated joint can have the precision of float values.
     *
     * @throws Exception never happens.
     */
    @Test
    void build_whenRestTransformHasFloatPrecision_decomposesIt() throws Exception {
        final var rest = "((0.7071068, 0.7071068, 0, 0), (-0.7071067, 0.7071069, 0, 0), (0, 0, 1, 0), "
                + "(1, 2, 3, 1))";
        try (final var model = build(skinned("""
                        uniform token[] joints = ["a"]
                        float3[] translations = [(1, 0, 0)]
                """, "").replace("uniform matrix4d[] bindTransforms",
                "uniform matrix4d[] restTransforms = [" + rest + ", " + IDENTITY
                        + "]\nuniform matrix4d[] bindTransforms"))) {
            final var transform = node(model.getScene(), "a").getLocalTransform();

            assertArrayEquals(new double[]{1.0, 2.0, 3.0}, transform.getTranslation(), TOLERANCE);
            assertEquals(Math.cos(Math.PI / 8.0), transform.getRotation()[0], TOLERANCE);
        }
    }

    /**
     * The skins of a scene cannot have more joints than the limit.
     *
     * @throws Exception never happens.
     */
    @Test
    void build_whenTooManySkinJoints_throwsGeometryDataException() throws Exception {
        try (final var model = read(skinned("", SKINNED_MESH))) {
            final var exception = assertThrows(GeometryDataException.class,
                    () -> USDASceneBuilder.build(model, 1));

            assertTrue(exception.getMessage().contains("more than 1 joints"));
        }
    }

    /**
     * Wrong bindings, skeletons, animations and blend shapes fail with the path of their prim.
     */
    @Test
    void build_whenWrongBinding_throwsGeometryDataException() {
        final var animated = """
                        uniform token[] joints = ["a"]
                        float3[] translations = [(1, 0, 0)]
                """;
        final var skinned = skinned(animated, SKINNED_MESH);
        final var morphed = skinned("", MORPHED_MESH);

        assertFailure(skinned.replace("rel skel:skeleton = </root/skeleton>", "rel skel:skeleton = </root/none>"),
                "There is no Skeleton at /root/none");
        assertFailure(skinned.replace("rel skel:animationSource = </root/animation>",
                "rel skel:animationSource = </root/mesh>"), "There is no SkelAnimation at /root/mesh");
        assertFailure(skinned.replace("skel:joints = [\"a\", \"a/b\"]", "skel:joints = [\"a\", \"c\"]"),
                "The joint c does not exist");
        assertFailure(skinned.replace("uniform token[] joints = [\"a\"]", "uniform token[] joints = [\"c\"]"),
                "The joint c does not exist in the skeleton /root/skeleton");
        assertFailure(skinned.replace("uniform token[] joints = [\"a\"]", "uniform token[] joints = [\"a\", \"a\"]"),
                "Repeated joint");
        assertFailure(skinned.replace("translations = [(1, 0, 0)]", "translations = [(1, 0, 0), (1, 0, 0)]"),
                "translations must have 3 values and has 6");
        assertFailure(skinned(animated + "quatf[] rotations = [(0, 0, 0, 0)]\n", SKINNED_MESH), "quaternions");
        assertFailure(skinned(animated + "float3[] scales.timeSamples = {1: None}\n", SKINNED_MESH),
                "blocked sample");
        assertFailure(skinned.replace("uniform matrix4d[] bindTransforms",
                "uniform matrix4d[] restTransforms = [((1, 0, 0, 0), (1, 1, 0, 0), (0, 0, 1, 0), (0, 0, 0, 1)), "
                        + IDENTITY + "]\nuniform matrix4d[] bindTransforms"), "shear");
        assertFailure(skinned.replace("uniform token[] skel:joints", "matrix4d primvars:skel:geomBindTransform = "
                        + "((0, 0, 0, 0), (0, 0, 0, 0), (0, 0, 0, 0), (0, 0, 0, 1))\nuniform token[] skel:joints")
                .replace("jointWeights = [1, 1, 1]", "jointWeights = [0, 0, 0]"), "has no inverse");
        assertFailure(morphed.replace("\"smile\", \"sad\", \"none\"", "\"smile\""),
                "1 blend shapes and 3 blend shape targets");
        assertFailure(morphed.replace("</root/mesh/sad>", "</root/mesh/gone>"),
                "There is no BlendShape at /root/mesh/gone");
        assertFailure(morphed.replace("uniform vector3f[] offsets = [(0, 0, 1), (0, 0, 1), (0, 0, 1)]", ""),
                "Missing offsets");
        assertFailure(skinned("""
                        uniform token[] blendShapes = ["smile", "smile"]
                """, MORPHED_MESH), "Repeated blend shape");
        assertFailure(skinned("""
                        uniform token[] blendShapes = ["smile"]
                        float[] blendShapeWeights = [1, 2]
                """, MORPHED_MESH), "blendShapeWeights must have 1 values and has 2");
        final var first = SKINNED_MESH.replace("uniform token[] skel:joints",
                "rel skel:animationSource = </root/animation>\nuniform token[] skel:joints");
        final var second = SKINNED_MESH.replace("\"mesh\"", "\"other\"").replace("uniform token[] skel:joints",
                "rel skel:animationSource = </root/second>\nuniform token[] skel:joints");
        assertFailure(skinned("", first + second + "def SkelAnimation \"second\"\n{\n}\n")
                        .replace("    rel skel:animationSource = </root/animation>\n    def Skeleton",
                                "    def Skeleton"),
                "different animations");
    }

    /**
     * A layer without anything animated has nodes and no animation.
     *
     * @throws Exception never happens.
     */
    @Test
    void build_whenLayerWithoutAnimation_givesNodesWithoutAnimation() throws Exception {
        try (final var model = build("""
                #usda 1.0

                def Xform "root" (
                    displayName = "The root"
                )
                {
                    double3 xformOp:translate = (1, 2, 3)
                    uniform token[] xformOpOrder = ["xformOp:translate"]
                    def Scope "scope"
                    {
                        def "typeless"
                        {
                        }
                    }
                    def Points "points"
                    {
                        point3f[] points = [(0, 0, 0)]
                    }
                    def Mesh "empty"
                    {
                    }
                    def SkelAnimation "animation"
                    {
                    }
                }
                """)) {
            final var scene = model.getScene();

            assertTrue(scene.getAnimations().isEmpty());
            assertEquals(1, scene.getRootNodes().size());
            final var root = scene.getRootNodes().getFirst();
            assertEquals("The root", root.getName());
            assertEquals(ROOT_CHILDREN, root.getChildren().size());
            assertEquals("scope", root.getChildren().getFirst().getName());
            assertEquals("typeless", root.getChildren().getFirst().getChildren().getFirst().getName());
            final var matrix = new double[MATRIX_VALUES];
            root.getLocalTransform().getMatrix(matrix, 0);
            assertEquals(1.0, matrix[TRANSLATION_X], TOLERANCE);
            final var points = node(scene, "points");
            final var binding = model.getBinding(0);
            assertEquals(points.getIndex(), binding.node());
            assertNull(binding.deformation());
        }
    }

    /**
     * Animated transforms give channels in seconds, from the start time code, over the duration of the layer.
     *
     * @throws Exception never happens.
     */
    @Test
    void build_whenTransformIsAnimated_givesChannelsInSeconds() throws Exception {
        try (final var model = build(HEADER + """
                def Xform "root"
                {
                    double3 xformOp:translate.timeSamples = {10: (0, 0, 0), 30: (20, 0, 0)}
                    uniform token[] xformOpOrder = ["xformOp:translate"]
                }
                """)) {
            final var scene = model.getScene();
            final var animation = scene.getAnimations().getFirst();

            assertEquals(1, scene.getAnimations().size());
            assertEquals(DURATION, animation.getDuration(), TOLERANCE);
            final var pose = pose(scene, 0.5);
            assertEquals(HALFWAY_X, globalX(pose, 0), TOLERANCE);
        }
    }

    /**
     * A prim that resets the stack is a root node, which keeps the visibility of its ancestors in its own.
     *
     * @throws Exception never happens.
     */
    @Test
    void build_whenPrimResetsStackUnderHiddenParent_foldsVisibility() throws Exception {
        try (final var model = build(HEADER + """
                def Xform "parent"
                {
                    double3 xformOp:translate = (100, 0, 0)
                    uniform token[] xformOpOrder = ["xformOp:translate"]
                    token visibility.timeSamples = {10: "inherited", 20: "invisible"}
                    def Xform "child"
                    {
                        double3 xformOp:translate = (1, 0, 0)
                        uniform token[] xformOpOrder = ["!resetXformStack!", "xformOp:translate"]
                        token visibility.timeSamples = {15: "invisible", 17: "inherited"}
                    }
                }
                """)) {
            final var scene = model.getScene();
            final var child = node(scene, "child");

            assertNull(child.getParent());
            assertEquals(2, scene.getRootNodes().size());
            // the earliest sample of the child hides it
            assertFalse(child.isVisible());
            assertEquals(1.0, globalX(pose(scene, 0.0), child.getIndex()), TOLERANCE);
            assertFalse(pose(scene, 0.0).isGlobalVisible(child.getIndex()));
            assertFalse(pose(scene, STILL_HIDDEN_TIME).isGlobalVisible(child.getIndex()));
            assertTrue(pose(scene, SHOWN_TIME).isGlobalVisible(child.getIndex()));
            assertFalse(pose(scene, HIDDEN_AGAIN_TIME).isGlobalVisible(child.getIndex()));
        }
    }

    /**
     * A prim that resets the stack under a parent that is always hidden is hidden, without animation.
     *
     * @throws Exception never happens.
     */
    @Test
    void build_whenParentIsAlwaysHidden_hidesResetChildWithoutChannel() throws Exception {
        try (final var model = build(HEADER + """
                def Xform "parent"
                {
                    token visibility = "invisible"
                    def Xform "child"
                    {
                        uniform token[] xformOpOrder = ["!resetXformStack!"]
                        token visibility.timeSamples = {10: "inherited", 20: "invisible"}
                    }
                }
                """)) {
            final var scene = model.getScene();

            assertFalse(node(scene, "child").isVisible());
            assertTrue(scene.getAnimations().isEmpty());
        }
    }

    /**
     * Visibility is held until the next sample: only invisible hides, and a blocked sample does not.
     *
     * @throws Exception never happens.
     */
    @Test
    void build_whenVisibilityIsSampled_givesStepChannel() throws Exception {
        try (final var model = build(HEADER + """
                def Xform "root"
                {
                    token visibility = "invisible"
                    token visibility.timeSamples = {10: "inherited", 20: "invisible", 30: None}
                    def Xform "child"
                    {
                    }
                }
                def Xform "hidden"
                {
                    token visibility = "invisible"
                }
                """)) {
            final var scene = model.getScene();
            final var channel = scene.getAnimations().getFirst().getChannels().getFirst();

            assertEquals(1, scene.getAnimations().getFirst().getChannels().size());
            assertEquals(AnimationChannel.Interpolation.STEP, channel.getInterpolation());
            assertArrayEquals(new double[]{0.0, 1.0, 2.0}, channel.getTimes(), TOLERANCE);
            assertArrayEquals(new double[]{1.0, 0.0, 1.0}, channel.getValues(), 0.0);
            // the default value wins at rest
            assertFalse(node(scene, "root").isVisible());
            assertFalse(node(scene, "hidden").isVisible());
            final var child = node(scene, "child").getIndex();
            assertTrue(pose(scene, SHOWN_TIME).isGlobalVisible(child));
            assertFalse(pose(scene, HIDDEN_AGAIN_TIME).isGlobalVisible(child));
            assertTrue(pose(scene, DURATION).isGlobalVisible(child));
        }
    }

    /**
     * Animated colours of the materials that primitives use give channels of the base and emissive colours.
     *
     * @throws Exception never happens.
     */
    @Test
    void build_whenMaterialIsAnimated_givesColorChannels() throws Exception {
        try (final var model = build(HEADER + MESH + MATERIALS)) {
            final var scene = model.getScene();

            assertEquals(1, scene.getMaterials().size());
            assertSame(model.getMaterials().get("/Material"), scene.getMaterials().getFirst());
            assertEquals(COLOR_CHANNELS, scene.getAnimations().getFirst().getChannels().size());
            final var pose = pose(scene, 0.5);
            final var color = new float[RGBA];
            assertTrue(pose.getMaterialColor(0, AnimationChannel.Property.BASE_COLOR, color, 0));
            assertArrayEquals(new float[]{0.75f, 0.25f, 0.0f, 0.75f}, color, (float) TOLERANCE);
            assertTrue(pose.getMaterialColor(0, AnimationChannel.Property.EMISSIVE_COLOR, color, 0));
            assertEquals(QUARTER, color[2], TOLERANCE);
        }
    }

    /**
     * The materials of the subsets of a mesh are in the scene too.
     *
     * @throws Exception never happens.
     */
    @Test
    void build_whenMeshHasSubsets_addsTheirMaterials() throws Exception {
        try (final var model = build("""
                #usda 1.0

                def Mesh "mesh"
                {
                    int[] faceVertexCounts = [3]
                    int[] faceVertexIndices = [0, 1, 2]
                    point3f[] points = [(0, 0, 0), (1, 0, 0), (0, 1, 0)]
                    def GeomSubset "subset"
                    {
                        uniform token elementType = "face"
                        uniform token familyName = "materialBind"
                        int[] indices = [0]
                        rel material:binding = </Material>
                    }
                }
                def Material "Material"
                {
                }
                """)) {
            assertEquals(1, model.getScene().getMaterials().size());
        }
    }

    /**
     * A blocked sample of an animated colour fails.
     */
    @Test
    void build_whenColorSampleIsBlocked_throwsGeometryDataException() {
        final var exception = assertThrows(GeometryDataException.class, () -> build(HEADER + MESH + """
                def Material "Material"
                {
                    token outputs:surface.connect = </Material/Surface.outputs:surface>
                    def Shader "Surface"
                    {
                        uniform token info:id = "UsdPreviewSurface"
                        float inputs:opacity.timeSamples = {10: 1, 20: None}
                        token outputs:surface
                    }
                }
                """));

        assertTrue(exception.getMessage().startsWith("Prim /Material: "));
    }

    /**
     * Cameras are added to their nodes with the channels of their animated properties.
     *
     * @throws Exception never happens.
     */
    @Test
    void build_whenCameraIsAnimated_addsCameraAndChannels() throws Exception {
        try (final var model = build(HEADER + """
                def Camera "camera"
                {
                    float2 clippingRange.timeSamples = {10: (1, 100), 30: (3, 100)}
                }
                """)) {
            final var scene = model.getScene();

            assertEquals(1, scene.getCameras().size());
            assertSame(scene.getCameras().getFirst(), node(scene, "camera").getCamera());
            assertEquals("camera", scene.getCameras().getFirst().getName());
            assertEquals(2.0, pose(scene, 1.0).getCameraParameter(0, AnimationChannel.Property.NEAR), TOLERANCE);
        }
    }

    /**
     * A layer that was read without animation has no scene to build.
     *
     * @throws Exception never happens.
     */
    @Test
    void build_whenStaticReading_throwsIllegalStateException() throws Exception {
        try (final var model = new USDASceneReader().read(
                new ByteArrayInputStream("#usda 1.0\n".getBytes(StandardCharsets.UTF_8)))) {
            assertNull(model.getScene());
            assertNull(model.getBinding(0));
            assertThrows(IllegalStateException.class, () -> USDASceneBuilder.build(model));
        }
    }

    /**
     * A vertex animation whose size is the limit of memory is held in the heap, and the file of the frames is deleted.
     *
     * @throws Exception never happens.
     */
    @Test
    void build_whenLimitIsTheSize_holdsAnimationInMemoryAndDeletesFrames() throws Exception {
        final var before = temporaryFiles().size();
        try (final var model = read(HEADER + animatedMesh("mesh", POINT_SAMPLES + "\n" + NORMAL_SAMPLES))) {
            assertEquals(before + 2, temporaryFiles().size());

            USDASceneBuilder.build(model, POINTS_AND_NORMALS_BYTES, VertexFrameStore.PAGE_SIZE);

            final var animation = model.getScene().getVertexAnimations().getFirst();
            assertTrue(animation.isInMemory());
            assertEquals(before + 1, temporaryFiles().size());
            assertSame(animation, model.getBinding(0).deformation().animation());
            assertNull(model.getBinding(0).deformation().skin());
            assertTrue(model.getBinding(0).deformation().targets().isEmpty());
        }
        assertEquals(before, temporaryFiles().size());
    }

    /**
     * A vertex animation larger than the limit of memory stays in the file of the frames, which the scene owns: closing
     * the model keeps it and closing the scene deletes it.
     *
     * @throws Exception never happens.
     */
    @Test
    void build_whenLimitIsOneByteLess_leavesAnimationInFileUntilSceneIsClosed() throws Exception {
        final var before = temporaryFiles().size();
        final var model = read(HEADER + animatedMesh("mesh", POINT_SAMPLES + "\n" + NORMAL_SAMPLES));
        try (model) {
            USDASceneBuilder.build(model, POINTS_AND_NORMALS_BYTES - 1, VertexFrameStore.PAGE_SIZE);

            assertFalse(model.getScene().getVertexAnimations().getFirst().isInMemory());
        }
        assertEquals(before + 1, temporaryFiles().size());

        model.getScene().close();

        assertEquals(before, temporaryFiles().size());
    }

    /**
     * With a limit of 0 every vertex animation is read from the file.
     *
     * @throws Exception never happens.
     */
    @Test
    void build_whenLimitIsZero_leavesAllAnimationsInFile() throws Exception {
        try (final var model = read(HEADER + THREE_ANIMATIONS)) {
            USDASceneBuilder.build(model, 0L, VertexFrameStore.PAGE_SIZE);

            try (final var scene = model.getScene()) {
                assertEquals(List.of(false, false, false),
                        scene.getVertexAnimations().stream().map(VertexAnimation::isInMemory).toList());
            }
        }
    }

    /**
     * Animations are held in the heap while they fit in what is left of the limit, and the frames of all of them are
     * the same wherever they are.
     *
     * @throws Exception never happens.
     */
    @Test
    void build_whenOnlySomeAnimationsFit_holdsThoseAndKeepsTheirFrames() throws Exception {
        try (final var model = read(HEADER + THREE_ANIMATIONS)) {
            USDASceneBuilder.build(model, SOME_FIT_BYTES, VertexFrameStore.PAGE_SIZE);

            try (final var scene = model.getScene()) {
                final var animations = scene.getVertexAnimations();
                assertEquals(List.of(true, false, true),
                        animations.stream().map(VertexAnimation::isInMemory).toList());
                assertArrayEquals(new float[]{0.0f, 0.0f, 2.0f, 1.0f, 0.0f, 2.0f, 0.0f, 1.0f, 2.0f},
                        positions(animations.get(0), SECOND_SECONDS));
                assertArrayEquals(new float[]{0.0f, 0.0f, 1.0f, 1.0f, 0.0f, 1.0f, 0.0f, 1.0f, 1.0f},
                        positions(animations.get(1), 1.0));
                assertArrayEquals(new float[]{0.0f, 0.0f, 3.0f, 1.0f, 0.0f, 3.0f, 0.0f, 1.0f, 3.0f},
                        positions(animations.get(2), 0.0));
            }
        }
    }

    /**
     * Each animation is named as its node and its times are in seconds from the start of the layer, whose animation
     * has no channels and the duration of the layer.
     *
     * @throws Exception never happens.
     */
    @Test
    void build_whenOnlyVerticesAreAnimated_givesSecondsAndAnimationWithoutChannels() throws Exception {
        try (final var model = build(HEADER + animatedMesh("mesh", POINT_SAMPLES + "\n" + NORMAL_SAMPLES))) {
            final var scene = model.getScene();
            final var animation = scene.getVertexAnimations().getFirst();

            assertEquals("mesh", animation.getName());
            assertEquals(2, animation.getPositionFrameCount());
            assertEquals(FIRST_SECONDS, animation.getPositionTime(0), TOLERANCE);
            assertEquals(SECOND_SECONDS, animation.getPositionTime(1), TOLERANCE);
            assertEquals(0.0, animation.getNormalTime(0), TOLERANCE);
            assertEquals(DURATION, animation.getNormalTime(1), TOLERANCE);
            assertEquals(1, scene.getAnimations().size());
            assertTrue(scene.getAnimations().getFirst().getChannels().isEmpty());
            assertEquals(DURATION, scene.getAnimations().getFirst().getDuration(), TOLERANCE);
        }
    }

    /**
     * A mesh of a skeleton root without skin nor blend shapes can have a vertex animation.
     *
     * @throws Exception never happens.
     */
    @Test
    void build_whenAnimatedMeshOfSkeletonRootIsRigid_givesVertexAnimation() throws Exception {
        try (final var model = build(skinned("", animatedMesh("mesh", POINT_SAMPLES)))) {
            assertSame(model.getScene().getVertexAnimations().getFirst(),
                    model.getBinding(0).deformation().animation());
        }
    }

    /**
     * A skinned mesh cannot have a vertex animation, and no temporary file is left, also when the frames had been
     * handed over to a store.
     *
     * @throws Exception never happens.
     */
    @Test
    void build_whenSkinnedMeshHasVertexAnimation_throwsGeometryDataException() throws Exception {
        final var text = skinned("", SKINNED_MESH.replace("uniform token[] skel:joints",
                POINT_SAMPLES + "\n        uniform token[] skel:joints"));

        for (final var limit : new long[]{0L, TWO_FRAMES_BYTES}) {
            final var message = vertexFailure(text, limit);

            assertTrue(message.contains("/root/mesh"), message);
            assertTrue(message.contains("skin or blend shapes"), message);
        }
    }

    /**
     * A mesh with blend shapes cannot have a vertex animation, and no temporary file is left.
     *
     * @throws Exception never happens.
     */
    @Test
    void build_whenMorphedMeshHasVertexAnimation_throwsGeometryDataException() throws Exception {
        final var text = skinned("", MORPHED_MESH.replace("uniform token[] skel:blendShapes",
                POINT_SAMPLES + "\n        uniform token[] skel:blendShapes"));

        final var message = vertexFailure(text, 0L);

        assertTrue(message.contains("/root/mesh"), message);
        assertTrue(message.contains("skin or blend shapes"), message);
    }

    /**
     * Time codes that are different but give the same seconds are rejected.
     *
     * @throws Exception never happens.
     */
    @Test
    void build_whenTimeCodesGiveTheSameSeconds_throwsGeometryDataException() throws Exception {
        final var header = HEADER.replace("startTimeCode = 10", "startTimeCode = -100");
        final var samples = "{1: [(0, 0, 0), (1, 0, 0), (0, 1, 0)], "
                + "1.0000000000000002: [(0, 0, 1), (1, 0, 1), (0, 1, 1)]}";

        for (final var attribute : List.of("point3f[] points", "normal3f[] normals")) {
            final var message = vertexFailure(header + animatedMesh("mesh", attribute + ".timeSamples = " + samples),
                    0L);

            assertTrue(message.contains("/mesh"), message);
            assertTrue(message.contains("finite and increasing in seconds"), message);
        }
    }

    /**
     * A negative limit of memory and a cache smaller than a page are not valid.
     *
     * @throws Exception never happens.
     */
    @Test
    void build_whenLimitOrCacheAreWrong_throwsIllegalArgumentException() throws Exception {
        final var before = temporaryFiles().size();
        try (final var model = read(HEADER + animatedMesh("mesh", POINT_SAMPLES))) {
            assertThrows(IllegalArgumentException.class,
                    () -> USDASceneBuilder.build(model, -1L, VertexFrameStore.PAGE_SIZE));
            assertThrows(IllegalArgumentException.class,
                    () -> USDASceneBuilder.build(model, 0L, VertexFrameStore.PAGE_SIZE - 1L));
            assertNull(model.getScene());
        }
        assertEquals(before, temporaryFiles().size());
    }

    /**
     * The frames of a model are used once, so its scene cannot be built again.
     *
     * @throws Exception never happens.
     */
    @Test
    void build_whenFramesHaveBeenUsed_throwsIllegalStateException() throws Exception {
        try (final var model = build(HEADER + animatedMesh("mesh", POINT_SAMPLES))) {
            assertThrows(IllegalStateException.class, () -> USDASceneBuilder.build(model));
        }
    }

    /**
     * The memory of an animation is 12 bytes for each element of each frame of its points and normals.
     */
    @Test
    void memoryOf_whenFramesFitInArrays_givesTheirBytes() {
        final var points = List.of(new USDAModel.Frame(0.0, 0L, 3L), new USDAModel.Frame(1.0, 36L, 3L));
        final var normals = List.of(new USDAModel.Frame(0.0, 72L, 3L), new USDAModel.Frame(1.0, 108L, 3L));

        assertEquals(POINTS_AND_NORMALS_BYTES, USDASceneBuilder.memoryOf(points, normals));
        assertEquals(TWO_FRAMES_BYTES, USDASceneBuilder.memoryOf(List.of(), normals));
    }

    /**
     * A frame with more values than an array can have cannot be held in the heap.
     */
    @Test
    void memoryOf_whenAFrameDoesNotFitInAnArray_givesMinusOne() {
        final var frames = List.of(new USDAModel.Frame(0.0, 0L, TOO_MANY_ELEMENTS));

        assertEquals(-1L, USDASceneBuilder.memoryOf(frames, List.of()));
        assertEquals(-1L, USDASceneBuilder.memoryOf(List.of(), frames));
    }

    /**
     * Gives a layer with a skeleton root, which has a skeleton with the joints {@code a} and {@code a/b}, one unit
     * apart in Y, and an animation.
     *
     * @param animation attributes of the animation.
     * @param meshes    other prims of the skeleton root.
     * @return text of the layer.
     */
    private static String skinned(final String animation, final String meshes) {
        return HEADER + String.format("""
                def SkelRoot "root"
                {
                    rel skel:skeleton = </root/skeleton>
                    rel skel:animationSource = </root/animation>
                    def Skeleton "skeleton"
                    {
                        uniform token[] joints = ["a", "a/b"]
                        uniform matrix4d[] bindTransforms = [%s, %s]
                    }
                    def SkelAnimation "animation"
                    {
                        %s
                    }
                %s
                }
                """, IDENTITY, ABOVE, animation, meshes);
    }

    /**
     * Gives a triangle mesh with normals and some animated attributes.
     *
     * @param name    name of the mesh.
     * @param samples lines with the time samples.
     * @return text of the mesh.
     */
    private static String animatedMesh(final String name, final String samples) {
        return String.format("""
                    def Mesh "%s"
                    {
                        int[] faceVertexCounts = [3]
                        int[] faceVertexIndices = [0, 1, 2]
                        point3f[] points = [(0, 0, 0), (1, 0, 0), (0, 1, 0)]
                        normal3f[] normals = [(0, 0, 1), (0, 0, 1), (0, 0, 1)]
                        %s
                    }
                """, name, samples);
    }

    /**
     * Gets the positions of the points of a triangle at a time.
     *
     * @param animation animation of the positions of three points.
     * @param time      time in seconds.
     * @return the positions.
     */
    private static float[] positions(final VertexAnimation animation, final double time) {
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(new float[TRIANGLE_VALUES]);
        chunk.setVertexAnimation(new VertexAnimationBinding(animation, new int[]{0, 1, 2},
                animation.getNormalFrameCount() > 0 ? new int[]{0, 1, 2} : null));
        final var result = new float[TRIANGLE_VALUES];
        new ChunkVertexAnimator().animate(chunk, time, result, 0, null, 0);
        return result;
    }

    /**
     * Builds the scene of a layer that is expected to fail, and checks that no temporary file is left.
     *
     * @param text  text of the layer.
     * @param limit limit of memory of the vertex animations.
     * @return message of the failure.
     * @throws Exception if the layer cannot be read.
     */
    private static String vertexFailure(final String text, final long limit) throws Exception {
        final var before = temporaryFiles().size();
        final String message;
        try (final var model = read(text)) {
            message = assertThrows(GeometryDataException.class,
                    () -> USDASceneBuilder.build(model, limit, VertexFrameStore.PAGE_SIZE)).getMessage();
            assertNull(model.getScene());
        }
        assertEquals(before, temporaryFiles().size());
        return message;
    }

    /**
     * Gets the temporary files of the staged data that exist.
     *
     * @return names of the files.
     * @throws IOException if the folder cannot be listed.
     */
    private static List<String> temporaryFiles() throws IOException {
        try (final var files = Files.list(Path.of(System.getProperty("java.io.tmpdir")))) {
            return files.map(path -> path.getFileName().toString())
                    .filter(name -> name.startsWith("irurueta-json-")).toList();
        }
    }

    /**
     * Asserts that the scene of a layer cannot be built.
     *
     * @param text    text of the layer.
     * @param message part of the message of the failure.
     */
    private static void assertFailure(final String text, final String message) {
        final var exception = assertThrows(GeometryDataException.class, () -> build(text).close());

        assertTrue(exception.getMessage().contains(message), exception.getMessage());
        assertTrue(exception.getMessage().contains("/root"), exception.getMessage());
    }

    /**
     * Gets the joints of the influences of a skinned primitive.
     *
     * @param binding binding of the primitive.
     * @param count   number of influences.
     * @return the joints.
     * @throws Exception if they cannot be read.
     */
    private static int[] joints(final USDAModel.Binding binding, final int count) throws Exception {
        final var staging = binding.deformation().influences().joints();
        staging.openFileAccess();
        try {
            return staging.readInts(0L, Short.BYTES, count);
        } finally {
            staging.closeFileAccess();
        }
    }

    /**
     * Reads a layer with what animates it.
     *
     * @param text text of the layer.
     * @return the model without scene, to be closed.
     * @throws IOException           if the layer cannot be read.
     * @throws GeometryDataException if the layer is wrong.
     */
    private static USDAModel read(final String text) throws IOException, GeometryDataException {
        return new USDASceneReader(true, INFLUENCES)
                .read(new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)));
    }

    /**
     * Reads a layer with what animates it and builds its scene.
     *
     * @param text text of the layer.
     * @return the model with its scene, to be closed.
     * @throws IOException           if the layer cannot be read.
     * @throws GeometryDataException if the layer or its scene are wrong.
     */
    private static USDAModel build(final String text) throws IOException, GeometryDataException {
        final var model = read(text);
        var built = false;
        try {
            USDASceneBuilder.build(model);
            built = true;
            assertNotNull(model.getScene());
            return model;
        } finally {
            if (!built) {
                model.close();
            }
        }
    }

    /**
     * Finds a node by its name.
     *
     * @param scene scene.
     * @param name  name of the node.
     * @return the node.
     */
    private static SceneNode node(final Scene scene, final String name) {
        return scene.getNodes().stream().filter(node -> name.equals(node.getName())).findFirst().orElseThrow();
    }

    /**
     * Samples the animation of a scene.
     *
     * @param scene scene with an animation.
     * @param time  time in seconds.
     * @return the pose at that time.
     */
    private static ScenePose pose(final Scene scene, final double time) {
        final var pose = new ScenePose(scene);
        new AnimationSampler(scene, scene.getAnimations().getFirst()).sample(time, pose);
        return pose;
    }

    /**
     * Gets the global position in X of a node.
     *
     * @param pose pose.
     * @param node index of the node.
     * @return translation in X.
     */
    private static double globalX(final ScenePose pose, final int node) {
        final var matrix = new float[MATRIX_VALUES];
        pose.getGlobalMatrix(node, matrix, 0);
        return matrix[TRANSLATION_X];
    }
}
