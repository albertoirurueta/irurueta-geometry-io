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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.irurueta.algebra.AlgebraException;
import com.irurueta.algebra.Matrix;
import com.irurueta.algebra.Utils;
import com.irurueta.statistics.UniformRandomizer;
import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;

/**
 * Tests for {@link ChunkSkinner}.
 */
class ChunkSkinnerTest {

    /**
     * Seed of the random values.
     */
    private static final long SEED = 20261228L;

    /**
     * Tolerance of comparisons.
     */
    private static final float TOLERANCE = 1e-5f;

    /**
     * Value that arrays of results have where nothing is written.
     */
    private static final float UNTOUCHED = -1234.0f;

    /**
     * Number of values of a position or normal.
     */
    private static final int SIZE = 3;

    /**
     * Number of values of a 4 x 4 matrix.
     */
    private static final int LENGTH = 16;

    /**
     * Number of rows of a 4 x 4 matrix.
     */
    private static final int ROWS = 4;

    /**
     * Offset of the positions in arrays of results.
     */
    private static final int OFFSET = 5;

    /**
     * Offset of the normals in arrays of results.
     */
    private static final int NORMALS_OFFSET = 7;

    /**
     * Position along z of the first joint in the bind pose.
     */
    private static final double FIRST_JOINT_Z = 3.0;

    /**
     * Position along y of the second joint, relative to the first one, in the bind pose.
     */
    private static final double SECOND_JOINT_Y = 4.0;

    /**
     * Position along x of the joint of the large skin that moves.
     */
    private static final double HIGH_JOINT_X = 7.0;

    /**
     * Number of vertices of the chunks with random data.
     */
    private static final int RANDOM_VERTICES = 200;

    /**
     * Limit of random coordinates.
     */
    private static final double RANDOM_LIMIT = 5.0;

    /**
     * Lowest random scale.
     */
    private static final double MIN_SCALE = 0.5;

    /**
     * Highest random scale.
     */
    private static final double MAX_SCALE = 2.0;

    /**
     * Number of influences of chunks that do not use the default one.
     */
    private static final int SIX_INFLUENCES = 6;

    /**
     * Number of joints of the skin whose joint indices do not fit in a signed short.
     */
    private static final int MANY_JOINTS = 40001;

    /**
     * Joint of the large skin that moves.
     */
    private static final int HIGH_JOINT = 40000;

    /**
     * Iterations made before measuring allocations.
     */
    private static final int WARM_UP = 20000;

    /**
     * Iterations made while measuring allocations.
     */
    private static final int ITERATIONS = 10000;

    /**
     * Number of threads that skin at the same time.
     */
    private static final int THREADS = 4;

    /**
     * Times that each thread skins the chunk.
     */
    private static final int REPETITIONS = 200;

    /**
     * Highest number of bytes that the first skinning of a chunk with a small palette can allocate. It is much lower
     * than the size of the matrices of all the joints of the large skin.
     */
    private static final long SMALL_PALETTE_ALLOCATION_LIMIT = MANY_JOINTS * (long) LENGTH * Float.BYTES / 4;

    /**
     * Joint palette of a skin with 5 joints, in an order other than that of the skin.
     */
    private static final int[] PALETTE = {3, 0, 4, 1, 2};

    /**
     * Weight of the morph target of the hand computed cases.
     */
    private static final double MORPH_WEIGHT = 2.0;

    /**
     * Number of morph targets of the chunks with random data.
     */
    private static final int RANDOM_TARGETS = 3;

    /**
     * Limit of random morph weights.
     */
    private static final double WEIGHT_LIMIT = 1.5;

    /**
     * In the pose in which the mesh was bound, positions and normals are those of the chunk.
     */
    @Test
    void skin_whenPoseIsTheBindPose_givesOriginalVertices() {
        final var builder = new Scene.Builder();
        builder.addNode("first", Scene.NO_PARENT, translation(1.0, 2.0, FIRST_JOINT_Z));
        builder.addNode("second", 0, translation(0.0, SECOND_JOINT_Y, 0.0));
        builder.addSkin(new SceneSkin("skin", new int[]{0, 1}, new double[]{
            1.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0, -1.0, -2.0, -3.0, 1.0,
            1.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0, -1.0, -6.0, -3.0, 1.0},
                SceneSkin.NO_SKELETON_ROOT));
        final var scene = builder.build();
        final var coords = new float[]{1.0f, 2.0f, 3.0f, -4.0f, 5.0f, 0.5f};
        final var chunkNormals = new float[]{1.0f, 0.0f, 0.0f, 0.0f, 0.6f, 0.8f};
        final var chunk = chunk(scene, coords, chunkNormals, 2, new short[]{0, 1, 1, 0},
                new float[]{0.25f, 0.75f, 0.5f, 0.5f});
        final var positions = new float[coords.length];
        final var normals = new float[coords.length];

        new ChunkSkinner().skin(chunk, new ScenePose(scene), positions, 0, normals, 0);

        assertAll(
                () -> assertArrayEquals(coords, positions, TOLERANCE),
                () -> assertArrayEquals(chunkNormals, normals, TOLERANCE));
    }

    /**
     * With a single joint that rotates and translates, vertices are rotated and translated, and normals are rotated.
     */
    @Test
    void skin_whenOneJointMovesEachVertex_givesHandComputedValues() {
        final var scene = scene(NodeTransform.ofTranslationRotationScale(new double[]{1.0, 2.0, 3.0},
                new double[]{1.0, 0.0, 0.0, 1.0}, null));
        final var chunk = chunk(scene, new float[]{1.0f, 0.0f, 0.0f}, new float[]{1.0f, 0.0f, 0.0f}, 1,
                new short[]{0}, new float[]{1.0f});
        final var positions = new float[SIZE];
        final var normals = new float[SIZE];

        new ChunkSkinner().skin(chunk, new ScenePose(scene), positions, 0, normals, 0);

        assertAll(
                () -> assertArrayEquals(new float[]{1.0f, 3.0f, 3.0f}, positions, TOLERANCE),
                () -> assertArrayEquals(new float[]{0.0f, 1.0f, 0.0f}, normals, TOLERANCE));
    }

    /**
     * With several joints, a vertex gets the weighted sum of what each one does.
     */
    @Test
    void skin_whenSeveralJointsMoveAVertex_givesWeightedSum() {
        final var scene = scene(translation(4.0, 0.0, 0.0), translation(0.0, 8.0, 0.0));
        final var chunk = chunk(scene, new float[]{1.0f, 1.0f, 1.0f}, null, 2, new short[]{0, 1},
                new float[]{0.25f, 0.75f});
        final var positions = new float[SIZE];

        new ChunkSkinner().skin(chunk, new ScenePose(scene), positions, 0, null, 0);

        assertArrayEquals(new float[]{2.0f, 7.0f, 1.0f}, positions, TOLERANCE);
    }

    /**
     * Results are the same as those of the computations of a shader, made with only the public API.
     *
     * @throws AlgebraException never.
     */
    @Test
    void skin_whenPoseIsRandom_givesSameResultsAsAShader() throws AlgebraException {
        final var randomizer = new UniformRandomizer(new Random(SEED));
        final var scene = scene(randomTransform(randomizer), randomTransform(randomizer),
                randomTransform(randomizer), randomTransform(randomizer), randomTransform(randomizer));
        final var chunk = randomChunk(scene, randomizer, ROWS);
        final var pose = new ScenePose(scene);
        final var expectedPositions = new float[chunk.getVerticesCoordinatesData().length];
        final var expectedNormals = new float[expectedPositions.length];
        shader(chunk, pose, expectedPositions, expectedNormals);
        final var positions = new float[expectedPositions.length];
        final var normals = new float[expectedPositions.length];

        new ChunkSkinner().skin(chunk, pose, positions, 0, normals, 0);

        assertAll(
                () -> assertArrayEquals(expectedPositions, positions, TOLERANCE),
                () -> assertArrayEquals(expectedNormals, normals, TOLERANCE));
    }

    /**
     * With a non-uniform scale, normals stay perpendicular to their surface and have length 1.
     */
    @Test
    void skin_whenScaleIsNotUniform_transformsNormalsWithInverseTranspose() {
        final var scene = scene(NodeTransform.ofTranslationRotationScale(null, null, new double[]{2.0, 1.0, 1.0}));
        final var component = (float) Math.sqrt(0.5);
        final var chunk = chunk(scene, new float[]{1.0f, 1.0f, 0.0f}, new float[]{component, component, 0.0f}, 1,
                new short[]{0}, new float[]{1.0f});
        final var positions = new float[SIZE];
        final var normals = new float[SIZE];

        new ChunkSkinner().skin(chunk, new ScenePose(scene), positions, 0, normals, 0);

        final var length = Math.sqrt(5.0);
        assertAll(
                () -> assertArrayEquals(new float[]{2.0f, 1.0f, 0.0f}, positions, TOLERANCE),
                () -> assertArrayEquals(new float[]{(float) (1.0 / length), (float) (2.0 / length), 0.0f}, normals,
                        TOLERANCE));
    }

    /**
     * A vertex whose matrix cannot be inverted keeps the normal of the chunk, and others are still computed.
     */
    @Test
    void skin_whenScaleIsZero_copiesNormalOfChunk() {
        final var scene = scene(NodeTransform.ofTranslationRotationScale(null, null, new double[]{0.0, 1.0, 1.0}),
                NodeTransform.ofTranslationRotationScale(null, new double[]{1.0, 0.0, 0.0, 1.0}, null));
        final var chunk = chunk(scene, new float[]{1.0f, 1.0f, 0.0f, 1.0f, 0.0f, 0.0f},
                new float[]{0.0f, 3.0f, 4.0f, 1.0f, 0.0f, 0.0f}, 1, new short[]{0, 1}, new float[]{1.0f, 1.0f});
        final var positions = new float[2 * SIZE];
        final var normals = new float[2 * SIZE];

        new ChunkSkinner().skin(chunk, new ScenePose(scene), positions, 0, normals, 0);

        assertAll(
                () -> assertArrayEquals(new float[]{0.0f, 1.0f, 0.0f, 0.0f, 1.0f, 0.0f}, positions, TOLERANCE),
                () -> assertArrayEquals(new float[]{0.0f, 3.0f, 4.0f, 0.0f, 1.0f, 0.0f}, normals, TOLERANCE));
    }

    /**
     * A normal of length 0 stays as it is.
     */
    @Test
    void skin_whenNormalIsZero_givesZeroNormal() {
        final var scene = scene(translation(1.0, 0.0, 0.0));
        final var chunk = chunk(scene, new float[SIZE], new float[SIZE], 1, new short[]{0}, new float[]{1.0f});
        final var positions = new float[SIZE];
        final var normals = untouched(SIZE);

        new ChunkSkinner().skin(chunk, new ScenePose(scene), positions, 0, normals, 0);

        assertArrayEquals(new float[SIZE], normals);
    }

    /**
     * Without an array of normals only positions are computed, also for a chunk without normals.
     */
    @Test
    void skin_whenNormalsAreNull_computesPositionsOnly() {
        final var scene = scene(translation(1.0, 0.0, 0.0));
        final var chunk = chunk(scene, new float[SIZE], null, 1, new short[]{0}, new float[]{1.0f});
        final var positions = new float[SIZE];

        new ChunkSkinner().skin(chunk, new ScenePose(scene), positions, 0, null, -1);

        assertArrayEquals(new float[]{1.0f, 0.0f, 0.0f}, positions, TOLERANCE);
    }

    /**
     * Only the ranges of the results are written, and the chunk does not change.
     */
    @Test
    void skin_whenResultsHaveOffsets_writesOnlyTheirRanges() {
        final var scene = scene(translation(1.0, 0.0, 0.0));
        final var chunk = chunk(scene, new float[]{0.0f, 2.0f, 3.0f}, new float[]{0.0f, 0.0f, 1.0f}, 1,
                new short[]{0}, new float[]{1.0f});
        final var positions = untouched(OFFSET + SIZE + 1);
        final var normals = untouched(NORMALS_OFFSET + SIZE + 1);

        new ChunkSkinner().skin(chunk, new ScenePose(scene), positions, OFFSET, normals, NORMALS_OFFSET);

        final var expectedPositions = untouched(positions.length);
        System.arraycopy(new float[]{1.0f, 2.0f, 3.0f}, 0, expectedPositions, OFFSET, SIZE);
        final var expectedNormals = untouched(normals.length);
        System.arraycopy(new float[]{0.0f, 0.0f, 1.0f}, 0, expectedNormals, NORMALS_OFFSET, SIZE);
        assertAll(
                () -> assertArrayEquals(expectedPositions, positions, TOLERANCE),
                () -> assertArrayEquals(expectedNormals, normals, TOLERANCE),
                () -> assertArrayEquals(new float[]{0.0f, 2.0f, 3.0f}, chunk.getVerticesCoordinatesData()),
                () -> assertArrayEquals(new float[]{0.0f, 0.0f, 1.0f}, chunk.getNormalsData()));
    }

    /**
     * The arrays of the chunk can be the destination.
     */
    @Test
    void skin_whenDestinationsAreArraysOfChunk_overwritesBindShape() {
        final var scene = scene(NodeTransform.ofTranslationRotationScale(null, new double[]{1.0, 0.0, 0.0, 1.0},
                null));
        final var chunk = chunk(scene, new float[]{1.0f, 0.0f, 0.0f}, new float[]{1.0f, 0.0f, 0.0f}, 1,
                new short[]{0}, new float[]{1.0f});

        new ChunkSkinner().skin(chunk, new ScenePose(scene), chunk.getVerticesCoordinatesData(), 0,
                chunk.getNormalsData(), 0);

        assertAll(
                () -> assertArrayEquals(new float[]{0.0f, 1.0f, 0.0f}, chunk.getVerticesCoordinatesData(),
                        TOLERANCE),
                () -> assertArrayEquals(new float[]{0.0f, 1.0f, 0.0f}, chunk.getNormalsData(), TOLERANCE));
    }

    /**
     * Joint indices are unsigned, so joints over 32767 can be used.
     */
    @Test
    void skin_whenJointIndexIsOver32767_readsItAsUnsigned() {
        final var builder = new Scene.Builder();
        builder.addNode("still", Scene.NO_PARENT, NodeTransform.IDENTITY);
        builder.addNode("moved", Scene.NO_PARENT, translation(HIGH_JOINT_X, 0.0, 0.0));
        final var joints = new int[MANY_JOINTS];
        joints[HIGH_JOINT] = 1;
        builder.addSkin(new SceneSkin("large", joints, null, SceneSkin.NO_SKELETON_ROOT));
        final var scene = builder.build();
        final var chunk = chunk(scene, new float[SIZE], null, 1, new short[]{(short) HIGH_JOINT},
                new float[]{1.0f});
        final var positions = new float[SIZE];

        new ChunkSkinner().skin(chunk, new ScenePose(scene), positions, 0, null, 0);

        assertArrayEquals(new float[]{7.0f, 0.0f, 0.0f}, positions, TOLERANCE);
    }

    /**
     * Any number of influences per vertex can be used.
     *
     * @throws AlgebraException never.
     */
    @Test
    void skin_whenInfluencesAreNotFour_givesSameResultsAsAShader() throws AlgebraException {
        final var randomizer = new UniformRandomizer(new Random(SEED));
        final var scene = scene(randomTransform(randomizer), randomTransform(randomizer),
                randomTransform(randomizer));
        final var skinner = new ChunkSkinner();
        final var pose = new ScenePose(scene);

        for (final var influences : new int[]{1, SIX_INFLUENCES}) {
            final var chunk = randomChunk(scene, randomizer, influences);
            final var expectedPositions = new float[chunk.getVerticesCoordinatesData().length];
            final var expectedNormals = new float[expectedPositions.length];
            shader(chunk, pose, expectedPositions, expectedNormals);
            final var positions = new float[expectedPositions.length];
            final var normals = new float[expectedPositions.length];

            skinner.skin(chunk, pose, positions, 0, normals, 0);

            assertArrayEquals(expectedPositions, positions, TOLERANCE);
            assertArrayEquals(expectedNormals, normals, TOLERANCE);
        }
    }

    /**
     * A skinner can be used with skins with more and with less joints than the previous one.
     */
    @Test
    void skin_whenSkinsHaveDifferentNumberOfJoints_usesMatricesOfEachSkin() {
        final var small = scene(translation(1.0, 0.0, 0.0));
        final var large = scene(translation(2.0, 0.0, 0.0), translation(3.0, 0.0, 0.0));
        final var smallChunk = chunk(small, new float[SIZE], null, 1, new short[]{0}, new float[]{1.0f});
        final var largeChunk = chunk(large, new float[SIZE], null, 1, new short[]{1}, new float[]{1.0f});
        final var skinner = new ChunkSkinner();
        final var positions = new float[SIZE * SIZE];

        skinner.skin(smallChunk, new ScenePose(small), positions, 0, null, 0);
        skinner.skin(largeChunk, new ScenePose(large), positions, SIZE, null, 0);
        skinner.skin(smallChunk, new ScenePose(small), positions, 2 * SIZE, null, 0);

        assertArrayEquals(new float[]{1.0f, 0.0f, 0.0f, 3.0f, 0.0f, 0.0f, 1.0f, 0.0f, 0.0f}, positions, TOLERANCE);
    }

    /**
     * The index of a joint without weight does not need to be a joint of the skin.
     */
    @Test
    void skin_whenJointWithoutWeightIsOutOfRange_ignoresIt() {
        final var scene = scene(translation(1.0, 0.0, 0.0));
        final var chunk = chunk(scene, new float[SIZE], null, 2, new short[]{0, 9}, new float[]{1.0f, 0.0f});
        final var positions = new float[SIZE];

        new ChunkSkinner().skin(chunk, new ScenePose(scene), positions, 0, null, 0);

        assertArrayEquals(new float[]{1.0f, 0.0f, 0.0f}, positions, TOLERANCE);
    }

    /**
     * The index of a joint with weight must be a joint of the skin, also after using a skin with more joints.
     */
    @Test
    void skin_whenJointWithWeightIsOutOfRange_throwsIllegalArgumentException() {
        final var large = scene(translation(1.0, 0.0, 0.0), translation(2.0, 0.0, 0.0));
        final var scene = scene(translation(1.0, 0.0, 0.0));
        final var skinner = new ChunkSkinner();
        final var positions = untouched(2 * SIZE);
        skinner.skin(chunk(large, new float[SIZE], null, 1, new short[]{1}, new float[]{1.0f}),
                new ScenePose(large), new float[SIZE], 0, null, 0);
        final var chunk = chunk(scene, new float[2 * SIZE], null, 1, new short[]{0, 1}, new float[]{1.0f, 1.0f});
        final var pose = new ScenePose(scene);

        assertThrows(IllegalArgumentException.class, () -> skinner.skin(chunk, pose, positions, 0, null, 0));

        assertArrayEquals(untouched(2 * SIZE), positions);
    }

    /**
     * A null chunk or pose is rejected.
     */
    @Test
    void skin_whenChunkOrPoseIsNull_throwsIllegalArgumentException() {
        final var scene = scene(NodeTransform.IDENTITY);
        final var chunk = validChunk(scene);
        final var pose = new ScenePose(scene);
        final var skinner = new ChunkSkinner();
        final var positions = untouched(SIZE);

        assertThrows(IllegalArgumentException.class, () -> skinner.skin(null, pose, positions, 0, null, 0));
        assertThrows(IllegalArgumentException.class, () -> skinner.skin(chunk, null, positions, 0, null, 0));

        assertArrayEquals(untouched(SIZE), positions);
    }

    /**
     * A chunk without positions, joint indices, joint weights or skin is rejected.
     */
    @Test
    void skin_whenChunkLacksData_throwsIllegalArgumentException() {
        final var scene = scene(NodeTransform.IDENTITY);
        final var withoutPositions = validChunk(scene);
        withoutPositions.setVerticesCoordinatesData(null);
        final var withoutJoints = validChunk(scene);
        withoutJoints.setJointIndicesData(null);
        final var withoutWeights = validChunk(scene);
        withoutWeights.setJointWeightsData(null);
        final var withoutSkin = validChunk(scene);
        withoutSkin.setSkin(null);
        final var shortJoints = validChunk(scene);
        shortJoints.setJointIndicesData(new short[0]);
        final var shortWeights = validChunk(scene);
        shortWeights.setJointWeightsData(new float[0]);
        final var pose = new ScenePose(scene);
        final var skinner = new ChunkSkinner();
        final var positions = untouched(SIZE);

        for (final var chunk : Arrays.asList(withoutPositions, withoutJoints, withoutWeights, withoutSkin,
                shortJoints, shortWeights)) {
            assertThrows(IllegalArgumentException.class, () -> skinner.skin(chunk, pose, positions, 0, null, 0));
        }

        assertArrayEquals(untouched(SIZE), positions);
    }

    /**
     * Normals cannot be asked for a chunk that does not have one for each vertex.
     */
    @Test
    void skin_whenNormalsAreAskedForChunkWithoutThem_throwsIllegalArgumentException() {
        final var scene = scene(NodeTransform.IDENTITY);
        final var withoutNormals = validChunk(scene);
        withoutNormals.setNormalsData(null);
        final var shortNormals = validChunk(scene);
        shortNormals.setNormalsData(new float[SIZE - 1]);
        final var pose = new ScenePose(scene);
        final var skinner = new ChunkSkinner();
        final var positions = untouched(SIZE);
        final var normals = untouched(SIZE);

        assertThrows(IllegalArgumentException.class,
                () -> skinner.skin(withoutNormals, pose, positions, 0, normals, 0));
        assertThrows(IllegalArgumentException.class,
                () -> skinner.skin(shortNormals, pose, positions, 0, normals, 0));

        assertArrayEquals(untouched(SIZE), positions);
        assertArrayEquals(untouched(SIZE), normals);
    }

    /**
     * The skin of the chunk must be one of the scene of the pose.
     */
    @Test
    void skin_whenSkinIsOfAnotherScene_throwsIllegalArgumentException() {
        final var chunk = validChunk(scene(NodeTransform.IDENTITY));
        final var pose = new ScenePose(scene(NodeTransform.IDENTITY));
        final var skinner = new ChunkSkinner();
        final var positions = untouched(SIZE);

        assertThrows(IllegalArgumentException.class, () -> skinner.skin(chunk, pose, positions, 0, null, 0));

        assertArrayEquals(untouched(SIZE), positions);
    }

    /**
     * Destination arrays must have room for all the vertices.
     */
    @Test
    void skin_whenDestinationsAreTooShort_throwsIllegalArgumentException() {
        final var scene = scene(NodeTransform.IDENTITY);
        final var chunk = validChunk(scene);
        final var pose = new ScenePose(scene);
        final var skinner = new ChunkSkinner();
        final var positions = untouched(SIZE);
        final var normals = untouched(SIZE);
        final var shortArray = untouched(SIZE - 1);

        assertThrows(IllegalArgumentException.class, () -> skinner.skin(chunk, pose, null, 0, null, 0));
        assertThrows(IllegalArgumentException.class, () -> skinner.skin(chunk, pose, shortArray, 0, null, 0));
        assertThrows(IllegalArgumentException.class, () -> skinner.skin(chunk, pose, positions, -1, null, 0));
        assertThrows(IllegalArgumentException.class, () -> skinner.skin(chunk, pose, positions, 1, null, 0));
        assertThrows(IllegalArgumentException.class,
                () -> skinner.skin(chunk, pose, positions, 0, shortArray, 0));
        assertThrows(IllegalArgumentException.class, () -> skinner.skin(chunk, pose, positions, 0, normals, -1));
        assertThrows(IllegalArgumentException.class, () -> skinner.skin(chunk, pose, positions, 0, normals, 1));

        assertArrayEquals(untouched(SIZE), positions);
        assertArrayEquals(untouched(SIZE), normals);
        assertArrayEquals(untouched(SIZE - 1), shortArray);
    }

    /**
     * After the first call, skinning allocates no memory.
     */
    @Test
    void skin_whenCalledRepeatedly_allocatesNoMemory() {
        final var bean = ManagementFactory.getThreadMXBean();
        assumeTrue(bean instanceof ThreadMXBean);
        final var threads = (ThreadMXBean) bean;
        assumeTrue(threads.isThreadAllocatedMemorySupported() && threads.isThreadAllocatedMemoryEnabled());
        final var scene = scene(translation(1.0, 0.0, 0.0), translation(0.0, 1.0, 0.0));
        final var chunk = chunk(scene, new float[SIZE], new float[]{1.0f, 0.0f, 0.0f}, 2, new short[]{0, 1},
                new float[]{0.5f, 0.5f});
        final var pose = new ScenePose(scene);
        final var skinner = new ChunkSkinner();
        final var positions = new float[SIZE];
        final var normals = new float[SIZE];
        final var threadId = Thread.currentThread().threadId();
        skinRepeatedly(skinner, chunk, pose, positions, normals, WARM_UP);

        final var before = threads.getThreadAllocatedBytes(threadId);
        skinRepeatedly(skinner, chunk, pose, positions, normals, ITERATIONS);
        final var allocated = threads.getThreadAllocatedBytes(threadId) - before;

        assertTrue(allocated < ITERATIONS, () -> "allocated bytes: " + allocated);
    }

    /**
     * Several threads, each with its own skinner and pose, can skin the same chunk at the same time.
     *
     * @throws InterruptedException if the test is interrupted.
     * @throws ExecutionException   if a thread fails.
     */
    @Test
    void skin_whenSeveralThreadsUseOneInstanceEach_givesSameResults() throws InterruptedException,
            ExecutionException {
        final var randomizer = new UniformRandomizer(new Random(SEED));
        final var scene = scene(randomTransform(randomizer), randomTransform(randomizer),
                randomTransform(randomizer));
        final var chunk = randomChunk(scene, randomizer, ROWS);
        final var expected = new float[chunk.getVerticesCoordinatesData().length];
        new ChunkSkinner().skin(chunk, new ScenePose(scene), expected, 0, null, 0);
        final var tasks = new ArrayList<Callable<float[]>>();
        for (var i = 0; i < THREADS; i++) {
            tasks.add(() -> {
                final var skinner = new ChunkSkinner();
                final var pose = new ScenePose(scene);
                final var positions = new float[expected.length];
                for (var repetition = 0; repetition < REPETITIONS; repetition++) {
                    skinner.skin(chunk, pose, positions, 0, null, 0);
                }
                return positions;
            });
        }

        try (final var executor = Executors.newFixedThreadPool(THREADS)) {
            for (final var result : executor.invokeAll(tasks)) {
                assertArrayEquals(expected, result.get());
            }
        }
    }

    /**
     * A chunk with a joint palette gets exactly the same results as the same chunk without it.
     */
    @Test
    void skin_whenChunkHasAPalette_givesExactlySameResultsAsWithoutIt() {
        final var randomizer = new UniformRandomizer(new Random(SEED));
        final var scene = scene(randomTransform(randomizer), randomTransform(randomizer),
                randomTransform(randomizer), randomTransform(randomizer), randomTransform(randomizer));
        final var chunk = randomChunk(scene, randomizer, ROWS);
        final var pose = new ScenePose(scene);
        final var skinner = new ChunkSkinner();
        final var expectedPositions = new float[chunk.getVerticesCoordinatesData().length];
        final var expectedNormals = new float[expectedPositions.length];
        skinner.skin(chunk, pose, expectedPositions, 0, expectedNormals, 0);
        final var positions = new float[expectedPositions.length];
        final var normals = new float[expectedPositions.length];

        skinner.skin(withPalette(chunk, PALETTE), pose, positions, 0, normals, 0);

        assertAll(
                () -> assertArrayEquals(expectedPositions, positions),
                () -> assertArrayEquals(expectedNormals, normals));
    }

    /**
     * With a palette, a joint index with weight must be a position in the palette, even if the skin has more joints.
     */
    @Test
    void skin_whenJointIndexIsOutOfThePalette_throwsIllegalArgumentException() {
        final var scene = scene(translation(1.0, 0.0, 0.0), translation(2.0, 0.0, 0.0));
        final var chunk = chunk(scene, new float[SIZE], null, 1, new short[]{1}, new float[]{1.0f});
        chunk.setJointPalette(new int[]{0});
        final var pose = new ScenePose(scene);
        final var skinner = new ChunkSkinner();
        final var positions = untouched(SIZE);

        assertThrows(IllegalArgumentException.class, () -> skinner.skin(chunk, pose, positions, 0, null, 0));

        assertArrayEquals(untouched(SIZE), positions);
    }

    /**
     * The values of a palette must be joints of the skin.
     */
    @Test
    void skin_whenPaletteValueIsOutOfTheSkin_throwsIllegalArgumentException() {
        final var scene = scene(translation(1.0, 0.0, 0.0));
        final var overSkin = validChunk(scene);
        overSkin.setJointPalette(new int[]{1});
        final var negative = validChunk(scene);
        negative.setJointPalette(new int[]{-1});
        final var pose = new ScenePose(scene);
        final var skinner = new ChunkSkinner();
        final var positions = untouched(SIZE);

        assertThrows(IllegalArgumentException.class, () -> skinner.skin(overSkin, pose, positions, 0, null, 0));
        assertThrows(IllegalArgumentException.class, () -> skinner.skin(negative, pose, positions, 0, null, 0));

        assertArrayEquals(untouched(SIZE), positions);
    }

    /**
     * The array of joint matrices has the size of the palette, not the size of all the joints of the skin.
     */
    @Test
    void skin_whenChunkHasASmallPalette_doesNotAllocateMatricesOfAllTheJointsOfTheSkin() {
        final var bean = ManagementFactory.getThreadMXBean();
        assumeTrue(bean instanceof ThreadMXBean);
        final var threads = (ThreadMXBean) bean;
        assumeTrue(threads.isThreadAllocatedMemorySupported() && threads.isThreadAllocatedMemoryEnabled());
        final var builder = new Scene.Builder();
        builder.addNode("still", Scene.NO_PARENT, NodeTransform.IDENTITY);
        builder.addNode("moved", Scene.NO_PARENT, translation(HIGH_JOINT_X, 0.0, 0.0));
        final var joints = new int[MANY_JOINTS];
        joints[HIGH_JOINT] = 1;
        builder.addSkin(new SceneSkin("large", joints, null, SceneSkin.NO_SKELETON_ROOT));
        final var scene = builder.build();
        final var chunk = chunk(scene, new float[SIZE], null, 1, new short[]{0}, new float[]{1.0f});
        chunk.setJointPalette(new int[]{HIGH_JOINT});
        final var pose = new ScenePose(scene);
        final var positions = new float[SIZE];
        final var threadId = Thread.currentThread().threadId();
        // loads classes and evaluates the pose, so that only the memory of the new skinner is measured
        new ChunkSkinner().skin(chunk, pose, positions, 0, null, 0);
        final var skinner = new ChunkSkinner();

        final var before = threads.getThreadAllocatedBytes(threadId);
        skinner.skin(chunk, pose, positions, 0, null, 0);
        final var allocated = threads.getThreadAllocatedBytes(threadId) - before;

        assertAll(
                () -> assertTrue(allocated < SMALL_PALETTE_ALLOCATION_LIMIT, () -> "allocated bytes: " + allocated),
                () -> assertArrayEquals(new float[]{(float) HIGH_JOINT_X, 0.0f, 0.0f}, positions, TOLERANCE));
    }

    /**
     * A chunk with morph targets is morphed in the space of the mesh and then skinned.
     */
    @Test
    void skin_whenChunkHasMorphTargets_morphsAndThenSkins() {
        final var scene = morphScene(1, NodeTransform.ofTranslationRotationScale(new double[]{1.0, 2.0, 3.0},
                new double[]{1.0, 0.0, 0.0, 1.0}, null));
        final var chunk = morphChunk(scene);
        final var positions = new float[SIZE];
        final var normals = new float[SIZE];

        new ChunkSkinner().skin(chunk, new ScenePose(scene), positions, 0, normals, 0);

        final var norm = Math.sqrt(5.0);
        assertAll(
                () -> assertArrayEquals(new float[]{1.0f, 5.0f, 3.0f}, positions, TOLERANCE),
                () -> assertArrayEquals(new float[]{0.0f, (float) (1.0 / norm), (float) (2.0 / norm)}, normals,
                        TOLERANCE));
    }

    /**
     * Morphing the result of skinning gives other positions, so that the order matters.
     */
    @Test
    void skin_whenChunkHasMorphTargets_differsFromMorphingAfterSkinning() {
        final var scene = morphScene(1, NodeTransform.ofTranslationRotationScale(new double[]{1.0, 2.0, 3.0},
                new double[]{1.0, 0.0, 0.0, 1.0}, null));
        final var chunk = morphChunk(scene);
        final var skinned = chunk(scene, chunk.getVerticesCoordinatesData(), null, 1, new short[]{0},
                new float[]{1.0f});
        final var pose = new ScenePose(scene);
        final var positions = new float[SIZE];
        final var morphedBefore = new float[SIZE];
        final var morphedAfter = new float[SIZE];

        new ChunkSkinner().skin(chunk, pose, morphedBefore, 0, null, 0);
        new ChunkSkinner().skin(skinned, pose, positions, 0, null, 0);
        skinned.setVerticesCoordinatesData(positions);
        skinned.setNode(chunk.getNode());
        skinned.setMorphTargets(chunk.getMorphTargets());
        new ChunkMorpher().morph(skinned, pose, morphedAfter, 0, null, 0);

        assertAll(
                () -> assertArrayEquals(new float[]{1.0f, 5.0f, 3.0f}, morphedBefore, TOLERANCE),
                () -> assertArrayEquals(new float[]{3.0f, 3.0f, 3.0f}, morphedAfter, TOLERANCE));
    }

    /**
     * Positions and normals are those of the computations of a shader that morphs and then skins, made with only the
     * public API.
     *
     * @throws AlgebraException never.
     */
    @Test
    void skin_whenMorphWeightsAndPoseAreRandom_givesSameResultsAsAShader() throws AlgebraException {
        final var randomizer = new UniformRandomizer(new Random(SEED));
        final var scene = morphScene(RANDOM_TARGETS, randomTransform(randomizer),
                randomTransform(randomizer), randomTransform(randomizer));
        final var chunk = randomChunk(scene, randomizer, ROWS);
        final var length = chunk.getVerticesCoordinatesData().length;
        final var targets = new ArrayList<MorphTarget>();
        for (var i = 0; i < RANDOM_TARGETS; i++) {
            targets.add(new MorphTarget(null, 0.0, randomValues(randomizer, length),
                    randomValues(randomizer, length)));
        }
        chunk.setMorphTargets(targets);
        chunk.setNode(scene.getNode(0));
        final var pose = new ScenePose(scene);
        final var weights = new double[RANDOM_TARGETS];
        for (var i = 0; i < RANDOM_TARGETS; i++) {
            weights[i] = randomizer.nextDouble(-WEIGHT_LIMIT, WEIGHT_LIMIT);
        }
        pose.setMorphWeights(0, weights, 0);
        final var expectedPositions = new float[length];
        final var expectedNormals = new float[length];
        shader(morphedByShader(chunk, pose), pose, expectedPositions, expectedNormals);
        final var positions = new float[length];
        final var normals = new float[length];

        new ChunkSkinner().skin(chunk, pose, positions, 0, normals, 0);

        assertAll(
                () -> assertArrayEquals(expectedPositions, positions, TOLERANCE),
                () -> assertArrayEquals(expectedNormals, normals, TOLERANCE));
    }

    /**
     * With morph targets, the arrays of the chunk can also be the destination.
     */
    @Test
    void skin_whenMorphedChunkIsSkinnedInPlace_overwritesBaseShape() {
        final var scene = morphScene(1, translation(1.0, 0.0, 0.0));
        final var chunk = morphChunk(scene);

        new ChunkSkinner().skin(chunk, new ScenePose(scene), chunk.getVerticesCoordinatesData(), 0,
                chunk.getNormalsData(), 0);

        final var norm = Math.sqrt(5.0);
        assertAll(
                () -> assertArrayEquals(new float[]{4.0f, 0.0f, 0.0f}, chunk.getVerticesCoordinatesData(),
                        TOLERANCE),
                () -> assertArrayEquals(new float[]{(float) (1.0 / norm), 0.0f, (float) (2.0 / norm)},
                        chunk.getNormalsData(), TOLERANCE));
    }

    /**
     * A vertex whose matrix cannot be inverted keeps the morphed normal.
     */
    @Test
    void skin_whenMorphedChunkHasZeroScale_copiesMorphedNormal() {
        final var scene = morphScene(1, NodeTransform.ofTranslationRotationScale(null, null,
                new double[]{0.0, 1.0, 1.0}));
        final var chunk = morphChunk(scene);
        final var normals = new float[SIZE];

        new ChunkSkinner().skin(chunk, new ScenePose(scene), new float[SIZE], 0, normals, 0);

        final var norm = Math.sqrt(5.0);
        assertArrayEquals(new float[]{(float) (1.0 / norm), 0.0f, (float) (2.0 / norm)}, normals, TOLERANCE);
    }

    /**
     * A chunk without targets does not use its node, and targets with weight 0 give exactly the same results.
     */
    @Test
    void skin_whenTargetsDoNotChangeTheChunk_givesExactlySameResults() {
        final var randomizer = new UniformRandomizer(new Random(SEED));
        final var scene = morphScene(1, randomTransform(randomizer), randomTransform(randomizer));
        final var chunk = randomChunk(scene, randomizer, ROWS);
        final var length = chunk.getVerticesCoordinatesData().length;
        final var pose = new ScenePose(scene);
        final var skinner = new ChunkSkinner();
        final var expectedPositions = new float[length];
        final var expectedNormals = new float[length];
        skinner.skin(chunk, pose, expectedPositions, 0, expectedNormals, 0);
        chunk.setNode(scene.getNode(0));
        chunk.setMorphTargets(List.of(new MorphTarget(null, 0.0, randomValues(randomizer, length),
                randomValues(randomizer, length))));
        pose.setMorphWeights(0, new double[1], 0);
        final var positions = new float[length];
        final var normals = new float[length];

        skinner.skin(chunk, pose, positions, 0, normals, 0);

        assertAll(
                () -> assertArrayEquals(expectedPositions, positions),
                () -> assertArrayEquals(expectedNormals, normals));
    }

    /**
     * A chunk with targets needs a node of the scene with as many weights, and a delta for each vertex.
     */
    @Test
    void skin_whenMorphDataIsNotValid_throwsIllegalArgumentException() {
        final var scene = morphScene(1, NodeTransform.IDENTITY, NodeTransform.IDENTITY);
        final var withoutNode = morphChunk(scene);
        withoutNode.setNode(null);
        final var otherScene = morphChunk(scene);
        otherScene.setNode(morphScene(1, NodeTransform.IDENTITY).getNode(0));
        final var otherCount = morphChunk(scene);
        otherCount.setNode(scene.getNode(1));
        final var shortDeltas = morphChunk(scene);
        shortDeltas.setMorphTargets(List.of(new MorphTarget(null, 0.0, new float[0], null)));
        final var pose = new ScenePose(scene);
        final var skinner = new ChunkSkinner();
        final var positions = untouched(SIZE);

        for (final var chunk : Arrays.asList(withoutNode, otherScene, otherCount, shortDeltas)) {
            assertThrows(IllegalArgumentException.class, () -> skinner.skin(chunk, pose, positions, 0, null, 0));
        }

        assertArrayEquals(untouched(SIZE), positions);
    }

    /**
     * After the first call, skinning a chunk with morph targets allocates no memory.
     */
    @Test
    void skin_whenMorphedChunkIsSkinnedRepeatedly_allocatesNoMemory() {
        final var bean = ManagementFactory.getThreadMXBean();
        assumeTrue(bean instanceof ThreadMXBean);
        final var threads = (ThreadMXBean) bean;
        assumeTrue(threads.isThreadAllocatedMemorySupported() && threads.isThreadAllocatedMemoryEnabled());
        final var scene = morphScene(1, translation(1.0, 0.0, 0.0));
        final var chunk = morphChunk(scene);
        final var pose = new ScenePose(scene);
        final var skinner = new ChunkSkinner();
        final var positions = new float[SIZE];
        final var normals = new float[SIZE];
        final var threadId = Thread.currentThread().threadId();
        skinRepeatedly(skinner, chunk, pose, positions, normals, WARM_UP);

        final var before = threads.getThreadAllocatedBytes(threadId);
        skinRepeatedly(skinner, chunk, pose, positions, normals, ITERATIONS);
        final var allocated = threads.getThreadAllocatedBytes(threadId) - before;

        assertTrue(allocated < ITERATIONS, () -> "allocated bytes: " + allocated);
    }

    /**
     * Skins a chunk several times.
     *
     * @param skinner    skinner.
     * @param chunk      chunk.
     * @param pose       pose.
     * @param positions  array of positions.
     * @param normals    array of normals.
     * @param iterations number of times.
     */
    private static void skinRepeatedly(final ChunkSkinner skinner, final DataChunk chunk, final ScenePose pose,
                                       final float[] positions, final float[] normals, final int iterations) {
        for (var i = 0; i < iterations; i++) {
            skinner.skin(chunk, pose, positions, 0, normals, 0);
        }
    }

    /**
     * Computes what a vertex shader computes for a skinned chunk, with only the public API.
     *
     * @param chunk     chunk with normals.
     * @param pose      pose.
     * @param positions array where positions are stored.
     * @param normals   array where normals are stored.
     * @throws AlgebraException if a matrix cannot be inverted.
     */
    private static void shader(final DataChunk chunk, final ScenePose pose, final float[] positions,
                               final float[] normals) throws AlgebraException {
        final var skin = chunk.getSkin();
        final var jointMatrices = new float[skin.getJointCount() * LENGTH];
        pose.getJointMatrices(skin, jointMatrices, 0);
        final var coords = chunk.getVerticesCoordinatesData();
        final var influences = chunk.getInfluencesPerVertex();
        for (var vertex = 0; vertex < coords.length / SIZE; vertex++) {
            final var matrix = new Matrix(ROWS, ROWS);
            for (var i = vertex * influences; i < (vertex + 1) * influences; i++) {
                final var joint = Short.toUnsignedInt(chunk.getJointIndicesData()[i]);
                for (var k = 0; k < LENGTH; k++) {
                    matrix.setElementAtIndex(k, matrix.getElementAtIndex(k)
                            + (double) chunk.getJointWeightsData()[i] * jointMatrices[joint * LENGTH + k]);
                }
            }
            final var position = new Matrix(ROWS, 1);
            final var normal = new Matrix(SIZE, 1);
            for (var k = 0; k < SIZE; k++) {
                position.setElementAtIndex(k, coords[vertex * SIZE + k]);
                normal.setElementAtIndex(k, chunk.getNormalsData()[vertex * SIZE + k]);
            }
            position.setElementAtIndex(SIZE, 1.0);
            final var skinnedPosition = matrix.multiplyAndReturnNew(position);
            final var skinnedNormal = Utils.inverse(matrix.getSubmatrix(0, 0, SIZE - 1, SIZE - 1))
                    .transposeAndReturnNew().multiplyAndReturnNew(normal);
            final var norm = Utils.normF(skinnedNormal);
            for (var k = 0; k < SIZE; k++) {
                positions[vertex * SIZE + k] = (float) skinnedPosition.getElementAtIndex(k);
                normals[vertex * SIZE + k] = (float) (skinnedNormal.getElementAtIndex(k) / norm);
            }
        }
    }

    /**
     * Creates a scene with a root node for each transform and a skin whose joints are those nodes, with identity
     * inverse bind matrices.
     *
     * @param transforms transforms of the nodes.
     * @return the scene.
     */
    private static Scene scene(final NodeTransform... transforms) {
        final var builder = new Scene.Builder();
        final var joints = new int[transforms.length];
        for (var i = 0; i < transforms.length; i++) {
            joints[i] = builder.addNode("joint" + i, Scene.NO_PARENT, transforms[i]);
        }
        builder.addSkin(new SceneSkin("skin", joints, null, SceneSkin.NO_SKELETON_ROOT));
        return builder.build();
    }

    /**
     * Creates a scene like {@link #scene(NodeTransform...)} whose first node also has morph targets with weight
     * {@link #MORPH_WEIGHT}.
     *
     * @param targets    number of morph targets of the first node.
     * @param transforms transforms of the nodes.
     * @return the scene.
     */
    private static Scene morphScene(final int targets, final NodeTransform... transforms) {
        final var builder = new Scene.Builder();
        final var joints = new int[transforms.length];
        for (var i = 0; i < transforms.length; i++) {
            joints[i] = builder.addNode("joint" + i, Scene.NO_PARENT, transforms[i]);
        }
        builder.addSkin(new SceneSkin("skin", joints, null, SceneSkin.NO_SKELETON_ROOT));
        final var weights = new double[targets];
        Arrays.fill(weights, MORPH_WEIGHT);
        builder.setNodeMorphWeights(0, weights);
        return builder.build();
    }

    /**
     * Creates a skinned chunk of one vertex with a morph target, whose node is the first one of the scene.
     *
     * @param scene scene with one morph target on its first node.
     * @return the chunk.
     */
    private static DataChunk morphChunk(final Scene scene) {
        final var chunk = chunk(scene, new float[]{1.0f, 0.0f, 0.0f}, new float[]{1.0f, 0.0f, 0.0f}, 1,
                new short[]{0}, new float[]{1.0f});
        chunk.setMorphTargets(List.of(new MorphTarget("target", 0.0, new float[]{1.0f, 0.0f, 0.0f},
                new float[]{0.0f, 0.0f, 1.0f})));
        chunk.setNode(scene.getNode(0));
        return chunk;
    }

    /**
     * Creates random values.
     *
     * @param randomizer source of random values.
     * @param length     number of values.
     * @return the values.
     */
    private static float[] randomValues(final UniformRandomizer randomizer, final int length) {
        final var result = new float[length];
        for (var i = 0; i < length; i++) {
            result[i] = (float) randomizer.nextDouble(-RANDOM_LIMIT, RANDOM_LIMIT);
        }
        return result;
    }

    /**
     * Morphs a chunk as a vertex shader does, with only the public API.
     *
     * @param chunk chunk with normals, targets and a node.
     * @param pose  pose.
     * @return a chunk with the morphed positions and normals and the skin data of the given one.
     */
    private static DataChunk morphedByShader(final DataChunk chunk, final ScenePose pose) {
        final var node = chunk.getNode().getIndex();
        final var weights = new float[pose.getMorphTargetCount(node)];
        pose.getMorphWeights(node, weights, 0);
        final var positions = chunk.getVerticesCoordinatesData().clone();
        final var normals = chunk.getNormalsData().clone();
        for (var i = 0; i < positions.length; i++) {
            for (var target = 0; target < weights.length; target++) {
                final var morphTarget = chunk.getMorphTargets().get(target);
                positions[i] += weights[target] * morphTarget.getPositionDeltas()[i];
                normals[i] += weights[target] * morphTarget.getNormalDeltas()[i];
            }
        }
        final var result = new DataChunk();
        result.setVerticesCoordinatesData(positions);
        result.setNormalsData(normals);
        result.setSkin(chunk.getSkin());
        result.setInfluencesPerVertex(chunk.getInfluencesPerVertex());
        result.setJointIndicesData(chunk.getJointIndicesData());
        result.setJointWeightsData(chunk.getJointWeightsData());
        return result;
    }

    /**
     * Creates a translation.
     *
     * @param x translation in x.
     * @param y translation in y.
     * @param z translation in z.
     * @return the transform.
     */
    private static NodeTransform translation(final double x, final double y, final double z) {
        return NodeTransform.ofTranslationRotationScale(new double[]{x, y, z}, null, null);
    }

    /**
     * Creates a random transform with translation, rotation and non-uniform scale. Rotations are small enough for any
     * weighted sum of them to be invertible.
     *
     * @param randomizer source of random values.
     * @return the transform.
     */
    private static NodeTransform randomTransform(final UniformRandomizer randomizer) {
        final var translation = new double[SIZE];
        final var scale = new double[SIZE];
        final var rotation = new double[ROWS];
        rotation[0] = 1.0;
        for (var i = 0; i < SIZE; i++) {
            translation[i] = randomizer.nextDouble(-RANDOM_LIMIT, RANDOM_LIMIT);
            scale[i] = randomizer.nextDouble(MIN_SCALE, MAX_SCALE);
            rotation[i + 1] = randomizer.nextDouble(-MIN_SCALE / 2.0, MIN_SCALE / 2.0);
        }
        return NodeTransform.ofTranslationRotationScale(translation, rotation, scale);
    }

    /**
     * Creates a chunk with random vertices, joints and weights that add up to 1.
     *
     * @param scene      scene whose first skin deforms the chunk.
     * @param randomizer source of random values.
     * @param influences number of influences per vertex.
     * @return the chunk.
     */
    private static DataChunk randomChunk(final Scene scene, final UniformRandomizer randomizer,
                                         final int influences) {
        final var coords = new float[RANDOM_VERTICES * SIZE];
        final var normals = new float[coords.length];
        for (var i = 0; i < coords.length; i++) {
            coords[i] = (float) randomizer.nextDouble(-RANDOM_LIMIT, RANDOM_LIMIT);
            normals[i] = (float) randomizer.nextDouble(MIN_SCALE, MAX_SCALE);
        }
        final var jointCount = scene.getSkins().getFirst().getJointCount();
        final var joints = new short[RANDOM_VERTICES * influences];
        final var weights = new float[joints.length];
        for (var vertex = 0; vertex < RANDOM_VERTICES; vertex++) {
            var sum = 0.0f;
            for (var i = vertex * influences; i < (vertex + 1) * influences; i++) {
                joints[i] = (short) randomizer.nextInt(0, jointCount);
                weights[i] = (float) randomizer.nextDouble(MIN_SCALE, MAX_SCALE);
                sum += weights[i];
            }
            for (var i = vertex * influences; i < (vertex + 1) * influences; i++) {
                weights[i] /= sum;
            }
        }
        return chunk(scene, coords, normals, influences, joints, weights);
    }

    /**
     * Creates a chunk with one vertex that can be skinned.
     *
     * @param scene scene whose first skin deforms the chunk.
     * @return the chunk.
     */
    private static DataChunk validChunk(final Scene scene) {
        return chunk(scene, new float[SIZE], new float[]{1.0f, 0.0f, 0.0f}, 1, new short[]{0}, new float[]{1.0f});
    }

    /**
     * Creates a skinned chunk.
     *
     * @param scene      scene whose first skin deforms the chunk.
     * @param coords     positions.
     * @param normals    normals or null.
     * @param influences number of influences per vertex.
     * @param joints     joint indices.
     * @param weights    joint weights.
     * @return the chunk.
     */
    private static DataChunk chunk(final Scene scene, final float[] coords, final float[] normals,
                                   final int influences, final short[] joints, final float[] weights) {
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(coords);
        chunk.setNormalsData(normals);
        chunk.setSkin(scene.getSkins().getFirst());
        chunk.setInfluencesPerVertex(influences);
        chunk.setJointIndicesData(joints);
        chunk.setJointWeightsData(weights);
        return chunk;
    }

    /**
     * Creates a copy of a chunk whose joint indices are positions in a joint palette.
     *
     * @param chunk   chunk without palette.
     * @param palette palette that contains every joint of the skin of the chunk.
     * @return the chunk with the palette, which shares all other arrays with the given one.
     */
    private static DataChunk withPalette(final DataChunk chunk, final int[] palette) {
        final var positions = new int[palette.length];
        for (var i = 0; i < palette.length; i++) {
            positions[palette[i]] = i;
        }
        final var joints = chunk.getJointIndicesData();
        final var paletteJoints = new short[joints.length];
        for (var i = 0; i < joints.length; i++) {
            paletteJoints[i] = (short) positions[Short.toUnsignedInt(joints[i])];
        }
        final var result = new DataChunk();
        result.setVerticesCoordinatesData(chunk.getVerticesCoordinatesData());
        result.setNormalsData(chunk.getNormalsData());
        result.setSkin(chunk.getSkin());
        result.setInfluencesPerVertex(chunk.getInfluencesPerVertex());
        result.setJointIndicesData(paletteJoints);
        result.setJointWeightsData(chunk.getJointWeightsData());
        result.setJointPalette(palette);
        return result;
    }

    /**
     * Creates an array of results where nothing has been written.
     *
     * @param length length of the array.
     * @return the array.
     */
    private static float[] untouched(final int length) {
        final var result = new float[length];
        Arrays.fill(result, UNTOUCHED);
        return result;
    }
}
