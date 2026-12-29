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

import com.irurueta.statistics.UniformRandomizer;
import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

/**
 * Tests for {@link ChunkMorpher}.
 */
class ChunkMorpherTest {

    /**
     * Seed of the random values.
     */
    private static final long SEED = 20261229L;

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
     * Number of values of the positions of the chunk of two vertices.
     */
    private static final int LENGTH = 2 * SIZE;

    /**
     * Offset of the positions in arrays of results.
     */
    private static final int OFFSET = 5;

    /**
     * Offset of the normals in arrays of results.
     */
    private static final int NORMALS_OFFSET = 7;

    /**
     * Weight of the first target of the hand computed case.
     */
    private static final float HALF = 0.5f;

    /**
     * Negative weight of the second target of the hand computed case.
     */
    private static final float NEGATIVE = -2.0f;

    /**
     * Weight over 1.
     */
    private static final float OVER_ONE = 3.0f;

    /**
     * Number of vertices of the chunks with random data.
     */
    private static final int RANDOM_VERTICES = 200;

    /**
     * Number of targets of the chunks with random data.
     */
    private static final int RANDOM_TARGETS = 6;

    /**
     * Limit of random coordinates.
     */
    private static final double RANDOM_LIMIT = 5.0;

    /**
     * Limit of random weights.
     */
    private static final double WEIGHT_LIMIT = 1.5;

    /**
     * Iterations made before measuring allocations.
     */
    private static final int WARM_UP = 20000;

    /**
     * Iterations made while measuring allocations.
     */
    private static final int ITERATIONS = 10000;

    /**
     * With several targets, including a negative weight, deltas are added with their weights and normals are
     * normalised.
     */
    @Test
    void morph_whenSeveralTargetsAreActive_givesHandComputedValues() {
        final var positions = new float[LENGTH];
        final var normals = new float[LENGTH];

        new ChunkMorpher().morph(chunk(), new float[]{HALF, NEGATIVE}, positions, 0, normals, 0);

        final var norm = Math.sqrt(1.25);
        assertAll(
                () -> assertArrayEquals(new float[]{-1.0f, -1.0f, -2.0f, -4.0f, 1.0f, 2.0f}, positions, TOLERANCE),
                () -> assertArrayEquals(new float[]{(float) (1.0 / norm), (float) (0.5 / norm), 0.0f, 0.0f, 0.0f,
                    1.0f}, normals, TOLERANCE));
    }

    /**
     * A weight over 1 is not clamped.
     */
    @Test
    void morph_whenWeightIsOverOne_extrapolates() {
        final var positions = new float[LENGTH];

        new ChunkMorpher().morph(chunk(), new float[]{OVER_ONE, 0.0f}, positions, 0, null, 0);

        assertArrayEquals(new float[]{1.0f, 6.0f, 0.0f, 0.0f, 1.0f, 12.0f}, positions, TOLERANCE);
    }

    /**
     * With a pose, the weights are those of the node of the chunk, also after changing them.
     */
    @Test
    void morph_whenPoseIsUsed_takesWeightsOfTheNodeOfTheChunk() {
        final var scene = scene(new double[]{1.0, 1.0}, new double[]{OVER_ONE, 0.0});
        final var chunk = chunk();
        chunk.setNode(scene.getNode(1));
        final var pose = new ScenePose(scene);
        final var morpher = new ChunkMorpher();
        final var rest = new float[LENGTH];
        final var changed = new float[LENGTH];

        morpher.morph(chunk, pose, rest, 0, null, 0);
        pose.setMorphWeights(1, new double[]{HALF, NEGATIVE}, 0);
        morpher.morph(chunk, pose, changed, 0, null, 0);

        assertAll(
                () -> assertArrayEquals(new float[]{1.0f, 6.0f, 0.0f, 0.0f, 1.0f, 12.0f}, rest, TOLERANCE),
                () -> assertArrayEquals(new float[]{-1.0f, -1.0f, -2.0f, -4.0f, 1.0f, 2.0f}, changed, TOLERANCE));
    }

    /**
     * A weight of the pose out of the range of a float does not change the coordinates whose delta is 0.
     */
    @Test
    void morph_whenWeightOfPoseExceedsFloatRange_keepsCoordinatesWithoutDelta() {
        final var scene = scene(new double[]{Double.MAX_VALUE});
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(new float[]{1.0f, 2.0f, 3.0f});
        chunk.setMorphTargets(List.of(new MorphTarget(null, 0.0, new float[]{0.0f, 1.0f, 0.0f}, null)));
        chunk.setNode(scene.getNode(0));
        final var positions = new float[SIZE];

        new ChunkMorpher().morph(chunk, new ScenePose(scene), positions, 0, null, 0);

        assertArrayEquals(new float[]{1.0f, Float.MAX_VALUE, 3.0f}, positions);
    }

    /**
     * With all weights 0, the data of the chunk is copied, without normalising its normals.
     */
    @Test
    void morph_whenAllWeightsAreZero_copiesData() {
        final var chunk = chunk();
        chunk.setNormalsData(new float[]{0.0f, 0.0f, 2.0f, 3.0f, 0.0f, 0.0f});
        final var positions = new float[LENGTH];
        final var normals = new float[LENGTH];

        new ChunkMorpher().morph(chunk, new float[2], positions, 0, normals, 0);

        assertAll(
                () -> assertArrayEquals(chunk.getVerticesCoordinatesData(), positions),
                () -> assertArrayEquals(chunk.getNormalsData(), normals));
    }

    /**
     * If no active target has normal deltas, normals are copied as they are.
     */
    @Test
    void morph_whenActiveTargetsHaveNoNormalDeltas_copiesNormals() {
        final var chunk = chunk();
        chunk.setNormalsData(new float[]{0.0f, 0.0f, 2.0f, 3.0f, 0.0f, 0.0f});
        final var normals = new float[LENGTH];

        new ChunkMorpher().morph(chunk, new float[]{0.0f, 1.0f}, new float[LENGTH], 0, normals, 0);

        assertArrayEquals(chunk.getNormalsData(), normals);
    }

    /**
     * A morphed normal of length 0 is not normalised.
     */
    @Test
    void morph_whenMorphedNormalIsZero_givesZeroNormal() {
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(new float[SIZE]);
        chunk.setNormalsData(new float[]{1.0f, 0.0f, 0.0f});
        chunk.setMorphTargets(List.of(new MorphTarget(null, 0.0, null, new float[]{-1.0f, 0.0f, 0.0f})));
        final var normals = untouched(SIZE);

        new ChunkMorpher().morph(chunk, new float[]{1.0f}, new float[SIZE], 0, normals, 0);

        assertArrayEquals(new float[SIZE], normals);
    }

    /**
     * A chunk without targets gives a copy of its data and needs no node.
     */
    @Test
    void morph_whenChunkHasNoTargets_copiesData() {
        final var chunk = chunk();
        chunk.setMorphTargets(null);
        final var morpher = new ChunkMorpher();
        final var positions = new float[LENGTH];
        final var normals = new float[LENGTH];
        final var posePositions = new float[LENGTH];
        final var poseNormals = new float[LENGTH];

        morpher.morph(chunk, new float[0], positions, 0, normals, 0);
        morpher.morph(chunk, new ScenePose(scene(new double[0])), posePositions, 0, poseNormals, 0);

        assertAll(
                () -> assertArrayEquals(chunk.getVerticesCoordinatesData(), positions),
                () -> assertArrayEquals(chunk.getNormalsData(), normals),
                () -> assertArrayEquals(chunk.getVerticesCoordinatesData(), posePositions),
                () -> assertArrayEquals(chunk.getNormalsData(), poseNormals));
    }

    /**
     * Without an array of normals, the normals of the chunk and its targets are not needed.
     */
    @Test
    void morph_whenNormalsAreNull_computesPositionsOnly() {
        final var chunk = chunk();
        chunk.setNormalsData(null);
        chunk.setMorphTargets(List.of(new MorphTarget(null, 0.0, new float[]{1.0f, 0.0f, 0.0f, 0.0f, 1.0f, 0.0f},
                new float[0])));
        final var positions = new float[LENGTH];

        new ChunkMorpher().morph(chunk, new float[]{1.0f}, positions, 0, null, -1);

        assertArrayEquals(new float[]{2.0f, 0.0f, 0.0f, 0.0f, 2.0f, 0.0f}, positions, TOLERANCE);
    }

    /**
     * Only the ranges of the results are written, and the chunk does not change.
     */
    @Test
    void morph_whenResultsHaveOffsets_writesOnlyTheirRanges() {
        final var chunk = chunk();
        final var positions = untouched(OFFSET + LENGTH + 1);
        final var normals = untouched(NORMALS_OFFSET + LENGTH + 1);

        new ChunkMorpher().morph(chunk, new float[]{OVER_ONE, 0.0f}, positions, OFFSET, normals, NORMALS_OFFSET);

        final var expectedPositions = untouched(positions.length);
        System.arraycopy(new float[]{1.0f, 6.0f, 0.0f, 0.0f, 1.0f, 12.0f}, 0, expectedPositions, OFFSET, LENGTH);
        final var expectedNormals = untouched(normals.length);
        final var norm = Math.sqrt(10.0);
        System.arraycopy(new float[]{(float) (1.0 / norm), (float) (3.0 / norm), 0.0f, 0.0f, 0.0f, 1.0f}, 0,
                expectedNormals, NORMALS_OFFSET, LENGTH);
        assertAll(
                () -> assertArrayEquals(expectedPositions, positions, TOLERANCE),
                () -> assertArrayEquals(expectedNormals, normals, TOLERANCE),
                () -> assertArrayEquals(chunk().getVerticesCoordinatesData(), chunk.getVerticesCoordinatesData()),
                () -> assertArrayEquals(chunk().getNormalsData(), chunk.getNormalsData()));
    }

    /**
     * The arrays of the chunk can be the destination.
     */
    @Test
    void morph_whenDestinationsAreArraysOfChunk_overwritesBaseShape() {
        final var chunk = chunk();

        new ChunkMorpher().morph(chunk, new float[]{HALF, NEGATIVE}, chunk.getVerticesCoordinatesData(), 0,
                chunk.getNormalsData(), 0);

        final var norm = Math.sqrt(1.25);
        assertAll(
                () -> assertArrayEquals(new float[]{-1.0f, -1.0f, -2.0f, -4.0f, 1.0f, 2.0f},
                        chunk.getVerticesCoordinatesData(), TOLERANCE),
                () -> assertArrayEquals(new float[]{(float) (1.0 / norm), (float) (0.5 / norm), 0.0f, 0.0f, 0.0f,
                    1.0f}, chunk.getNormalsData(), TOLERANCE));
    }

    /**
     * A morpher can be used with chunks with more and with less targets than the previous one.
     */
    @Test
    void morph_whenChunksHaveDifferentNumberOfTargets_usesTargetsOfEachChunk() {
        final var single = chunk();
        single.setMorphTargets(List.of(single.getMorphTargets().get(1)));
        final var morpher = new ChunkMorpher();
        final var first = new float[LENGTH];
        final var second = new float[LENGTH];
        final var third = new float[LENGTH];

        morpher.morph(single, new float[]{1.0f}, first, 0, null, 0);
        morpher.morph(chunk(), new float[]{HALF, NEGATIVE}, second, 0, null, 0);
        morpher.morph(single, new float[]{1.0f}, third, 0, null, 0);

        final var expected = new float[]{2.0f, 1.0f, 1.0f, 2.0f, 1.0f, 0.0f};
        assertAll(
                () -> assertArrayEquals(expected, first, TOLERANCE),
                () -> assertArrayEquals(new float[]{-1.0f, -1.0f, -2.0f, -4.0f, 1.0f, 2.0f}, second, TOLERANCE),
                () -> assertArrayEquals(expected, third, TOLERANCE));
    }

    /**
     * Results are the same as those of the computations of a shader, made with only the public API.
     */
    @Test
    void morph_whenPoseIsRandom_givesSameResultsAsAShader() {
        final var randomizer = new UniformRandomizer(new Random(SEED));
        final var scene = scene(new double[RANDOM_TARGETS]);
        final var chunk = randomChunk(randomizer);
        chunk.setNode(scene.getNode(0));
        final var pose = new ScenePose(scene);
        final var weights = new double[RANDOM_TARGETS];
        for (var i = 1; i < RANDOM_TARGETS; i++) {
            weights[i] = randomizer.nextDouble(-WEIGHT_LIMIT, WEIGHT_LIMIT);
        }
        pose.setMorphWeights(0, weights, 0);
        final var expectedPositions = new float[RANDOM_VERTICES * SIZE];
        final var expectedNormals = new float[expectedPositions.length];
        shader(chunk, pose, expectedPositions, expectedNormals);
        final var positions = new float[expectedPositions.length];
        final var normals = new float[expectedPositions.length];

        new ChunkMorpher().morph(chunk, pose, positions, 0, normals, 0);

        assertAll(
                () -> assertArrayEquals(expectedPositions, positions, TOLERANCE),
                () -> assertArrayEquals(expectedNormals, normals, TOLERANCE));
    }

    /**
     * A null chunk, pose or array of weights is rejected.
     */
    @Test
    void morph_whenArgumentIsNull_throwsIllegalArgumentException() {
        final var chunk = chunk();
        final var pose = new ScenePose(scene(new double[2]));
        final var morpher = new ChunkMorpher();
        final var positions = untouched(LENGTH);

        assertThrows(IllegalArgumentException.class,
                () -> morpher.morph(null, pose, positions, 0, null, 0));
        assertThrows(IllegalArgumentException.class,
                () -> morpher.morph(chunk, (ScenePose) null, positions, 0, null, 0));
        assertThrows(IllegalArgumentException.class,
                () -> morpher.morph(null, new float[2], positions, 0, null, 0));
        assertThrows(IllegalArgumentException.class,
                () -> morpher.morph(chunk, (float[]) null, positions, 0, null, 0));

        assertArrayEquals(untouched(LENGTH), positions);
    }

    /**
     * There must be exactly one weight for each target.
     */
    @Test
    void morph_whenNumberOfWeightsIsWrong_throwsIllegalArgumentException() {
        final var chunk = chunk();
        final var morpher = new ChunkMorpher();
        final var positions = untouched(LENGTH);

        assertThrows(IllegalArgumentException.class,
                () -> morpher.morph(chunk, new float[1], positions, 0, null, 0));
        assertThrows(IllegalArgumentException.class,
                () -> morpher.morph(chunk, new float[SIZE], positions, 0, null, 0));

        assertArrayEquals(untouched(LENGTH), positions);
    }

    /**
     * The chunk must have positions, normals if they are asked, and a delta for each vertex in every target.
     */
    @Test
    void morph_whenChunkLacksData_throwsIllegalArgumentException() {
        final var withoutPositions = chunk();
        withoutPositions.setVerticesCoordinatesData(null);
        final var withoutNormals = chunk();
        withoutNormals.setNormalsData(null);
        final var shortNormals = chunk();
        shortNormals.setNormalsData(new float[SIZE]);
        final var shortPositionDeltas = chunk();
        shortPositionDeltas.setMorphTargets(List.of(new MorphTarget(null, 0.0, new float[SIZE], null)));
        final var shortNormalDeltas = chunk();
        shortNormalDeltas.setMorphTargets(List.of(new MorphTarget(null, 0.0, null, new float[SIZE])));
        final var morpher = new ChunkMorpher();
        final var positions = untouched(LENGTH);
        final var normals = untouched(LENGTH);

        assertThrows(IllegalArgumentException.class,
                () -> morpher.morph(withoutPositions, new float[2], positions, 0, null, 0));
        assertThrows(IllegalArgumentException.class,
                () -> morpher.morph(withoutNormals, new float[2], positions, 0, normals, 0));
        assertThrows(IllegalArgumentException.class,
                () -> morpher.morph(shortNormals, new float[2], positions, 0, normals, 0));
        assertThrows(IllegalArgumentException.class,
                () -> morpher.morph(shortPositionDeltas, new float[1], positions, 0, null, 0));
        assertThrows(IllegalArgumentException.class,
                () -> morpher.morph(shortNormalDeltas, new float[1], positions, 0, normals, 0));

        assertArrayEquals(untouched(LENGTH), positions);
        assertArrayEquals(untouched(LENGTH), normals);
    }

    /**
     * A chunk with targets needs a node of the scene of the pose with as many weights as targets.
     */
    @Test
    void morph_whenNodeIsNotValid_throwsIllegalArgumentException() {
        final var scene = scene(new double[2], new double[1]);
        final var withoutNode = chunk();
        final var otherScene = chunk();
        otherScene.setNode(scene(new double[2]).getNode(0));
        final var beyondScene = chunk();
        beyondScene.setNode(scene(new double[2], new double[2], new double[2]).getNode(2));
        final var otherCount = chunk();
        otherCount.setNode(scene.getNode(1));
        final var pose = new ScenePose(scene);
        final var morpher = new ChunkMorpher();
        final var positions = untouched(LENGTH);

        for (final var chunk : Arrays.asList(withoutNode, otherScene, beyondScene, otherCount)) {
            assertThrows(IllegalArgumentException.class, () -> morpher.morph(chunk, pose, positions, 0, null, 0));
        }

        assertArrayEquals(untouched(LENGTH), positions);
    }

    /**
     * Destination arrays must have room for all the vertices.
     */
    @Test
    void morph_whenDestinationsAreTooShort_throwsIllegalArgumentException() {
        final var chunk = chunk();
        final var weights = new float[]{1.0f, 1.0f};
        final var morpher = new ChunkMorpher();
        final var positions = untouched(LENGTH);
        final var normals = untouched(LENGTH);
        final var shortArray = untouched(LENGTH - 1);

        assertThrows(IllegalArgumentException.class, () -> morpher.morph(chunk, weights, null, 0, null, 0));
        assertThrows(IllegalArgumentException.class, () -> morpher.morph(chunk, weights, shortArray, 0, null, 0));
        assertThrows(IllegalArgumentException.class, () -> morpher.morph(chunk, weights, positions, -1, null, 0));
        assertThrows(IllegalArgumentException.class, () -> morpher.morph(chunk, weights, positions, 1, null, 0));
        assertThrows(IllegalArgumentException.class,
                () -> morpher.morph(chunk, weights, positions, 0, shortArray, 0));
        assertThrows(IllegalArgumentException.class,
                () -> morpher.morph(chunk, weights, positions, 0, normals, 1));

        assertArrayEquals(untouched(LENGTH), positions);
        assertArrayEquals(untouched(LENGTH), normals);
        assertArrayEquals(untouched(LENGTH - 1), shortArray);
    }

    /**
     * After the first call, morphing allocates no memory.
     */
    @Test
    void morph_whenCalledRepeatedly_allocatesNoMemory() {
        final var bean = ManagementFactory.getThreadMXBean();
        assumeTrue(bean instanceof ThreadMXBean);
        final var threads = (ThreadMXBean) bean;
        assumeTrue(threads.isThreadAllocatedMemorySupported() && threads.isThreadAllocatedMemoryEnabled());
        final var scene = scene(new double[]{1.0, 1.0});
        final var chunk = chunk();
        chunk.setNode(scene.getNode(0));
        final var pose = new ScenePose(scene);
        final var morpher = new ChunkMorpher();
        final var positions = new float[LENGTH];
        final var normals = new float[LENGTH];
        final var threadId = Thread.currentThread().threadId();
        morphRepeatedly(morpher, chunk, pose, positions, normals, WARM_UP);

        final var before = threads.getThreadAllocatedBytes(threadId);
        morphRepeatedly(morpher, chunk, pose, positions, normals, ITERATIONS);
        final var allocated = threads.getThreadAllocatedBytes(threadId) - before;

        assertTrue(allocated < ITERATIONS, () -> "allocated bytes: " + allocated);
    }

    /**
     * Morphs a chunk several times.
     *
     * @param morpher    morpher.
     * @param chunk      chunk.
     * @param pose       pose.
     * @param positions  array of positions.
     * @param normals    array of normals.
     * @param iterations number of times.
     */
    private static void morphRepeatedly(final ChunkMorpher morpher, final DataChunk chunk, final ScenePose pose,
                                        final float[] positions, final float[] normals, final int iterations) {
        for (var i = 0; i < iterations; i++) {
            morpher.morph(chunk, pose, positions, 0, normals, 0);
        }
    }

    /**
     * Computes what a vertex shader computes for a morphed chunk, with only the public API.
     *
     * @param chunk     chunk with normals and a node.
     * @param pose      pose.
     * @param positions array where positions are stored.
     * @param normals   array where normals are stored.
     */
    private static void shader(final DataChunk chunk, final ScenePose pose, final float[] positions,
                               final float[] normals) {
        final var node = chunk.getNode().getIndex();
        final var weights = new float[pose.getMorphTargetCount(node)];
        pose.getMorphWeights(node, weights, 0);
        for (var i = 0; i < positions.length; i++) {
            positions[i] = chunk.getVerticesCoordinatesData()[i];
            normals[i] = chunk.getNormalsData()[i];
            for (var target = 0; target < weights.length; target++) {
                final var morphTarget = chunk.getMorphTargets().get(target);
                positions[i] += weights[target] * morphTarget.getPositionDeltas()[i];
                normals[i] += weights[target] * morphTarget.getNormalDeltas()[i];
            }
        }
        for (var i = 0; i < normals.length; i += SIZE) {
            final var norm = (float) Math.sqrt(normals[i] * normals[i] + normals[i + 1] * normals[i + 1]
                    + normals[i + 2] * normals[i + 2]);
            for (var k = i; k < i + SIZE; k++) {
                normals[k] /= norm;
            }
        }
    }

    /**
     * Creates a scene with a root node for each array of morph weights.
     *
     * @param weights rest weights of each node.
     * @return the scene.
     */
    private static Scene scene(final double[]... weights) {
        final var builder = new Scene.Builder();
        for (var i = 0; i < weights.length; i++) {
            final var node = builder.addNode("node" + i, Scene.NO_PARENT, NodeTransform.IDENTITY);
            builder.setNodeMorphWeights(node, weights[i]);
        }
        return builder.build();
    }

    /**
     * Creates a chunk with two vertices and two targets, only the first of which changes normals.
     *
     * @return the chunk.
     */
    private static DataChunk chunk() {
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(new float[]{1.0f, 0.0f, 0.0f, 0.0f, 1.0f, 0.0f});
        chunk.setNormalsData(new float[]{1.0f, 0.0f, 0.0f, 0.0f, 0.0f, 1.0f});
        chunk.setMorphTargets(List.of(
                new MorphTarget("first", 0.0, new float[]{0.0f, 2.0f, 0.0f, 0.0f, 0.0f, 4.0f},
                        new float[]{0.0f, 1.0f, 0.0f, 0.0f, 0.0f, 0.0f}),
                new MorphTarget("second", 0.0, new float[]{1.0f, 1.0f, 1.0f, 2.0f, 0.0f, 0.0f}, null)));
        return chunk;
    }

    /**
     * Creates a chunk with random vertices and targets.
     *
     * @param randomizer source of random values.
     * @return the chunk.
     */
    private static DataChunk randomChunk(final UniformRandomizer randomizer) {
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(randomValues(randomizer));
        chunk.setNormalsData(randomValues(randomizer));
        final var targets = new ArrayList<MorphTarget>();
        for (var i = 0; i < RANDOM_TARGETS; i++) {
            targets.add(new MorphTarget(null, 0.0, randomValues(randomizer), randomValues(randomizer)));
        }
        chunk.setMorphTargets(targets);
        return chunk;
    }

    /**
     * Creates random values for all the vertices of a random chunk.
     *
     * @param randomizer source of random values.
     * @return the values.
     */
    private static float[] randomValues(final UniformRandomizer randomizer) {
        final var result = new float[RANDOM_VERTICES * SIZE];
        for (var i = 0; i < result.length; i++) {
            result[i] = (float) randomizer.nextDouble(-RANDOM_LIMIT, RANDOM_LIMIT);
        }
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
