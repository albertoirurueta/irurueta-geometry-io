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
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.irurueta.geometry.Transform4x4;
import com.irurueta.geometry.io.AnimationChannel.Interpolation;
import com.irurueta.geometry.io.AnimationChannel.Property;
import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Tests of {@link AnimationSampler}.
 */
class AnimationSamplerTest {

    /**
     * Tolerance of the values of the matrices.
     */
    private static final float TOLERANCE = 1e-5f;

    /**
     * Number of values of a matrix.
     */
    private static final int LENGTH = Transform4x4.MATRIX_LENGTH;

    /**
     * Number of values of a quaternion.
     */
    private static final int QUATERNION_LENGTH = 4;

    /**
     * Translation of a node that does not move.
     */
    private static final double[] NO_TRANSLATION = {0.0, 0.0, 0.0};

    /**
     * Number of channels that animate all the properties of a node.
     */
    private static final int CHANNEL_COUNT = 3;

    /**
     * Length of the array that receives a translation, longer than needed.
     */
    private static final int TRANSLATION_ARRAY_LENGTH = 5;

    /**
     * Length of the array that receives a rotation, longer than needed.
     */
    private static final int ROTATION_ARRAY_LENGTH = 6;

    /**
     * Fraction of a segment at its middle.
     */
    private static final double MIDDLE_FRACTION = 0.5;

    /**
     * Time of the first keyframe.
     */
    private static final double FIRST_TIME = 1.0;

    /**
     * Time of the last keyframe.
     */
    private static final double LAST_TIME = 3.0;

    /**
     * Times of the two keyframes.
     */
    private static final double[] TIMES = {FIRST_TIME, LAST_TIME};

    /**
     * Time before the first keyframe.
     */
    private static final double BEFORE = 0.0;

    /**
     * Time at a quarter of the segment.
     */
    private static final double QUARTER_TIME = 1.5;

    /**
     * Time at the middle of the segment.
     */
    private static final double MIDDLE_TIME = 2.0;

    /**
     * Time after the last keyframe.
     */
    private static final double AFTER = 4.0;

    /**
     * Times out of order, which go backwards and jump.
     */
    private static final double[] JUMPS = {3.5, 2.9, 1.1, 2.0, 0.5, 3.0, 1.0, 2.5, 2.4, 10.0, -10.0, 1.7};

    /**
     * Values of two translations.
     */
    private static final double[] TRANSLATIONS = {0.0, 0.0, 0.0, 2.0, 4.0, 6.0};

    /**
     * Values of two scales, which are the translations plus one.
     */
    private static final double[] SCALES = {1.0, 1.0, 1.0, 3.0, 5.0, 7.0};

    /**
     * Incoming tangents of the translations and scales.
     */
    private static final double[] IN_TANGENTS = {0.0, 0.0, 0.0, 0.0, 4.0, 0.0};

    /**
     * Outgoing tangents of the translations and scales.
     */
    private static final double[] OUT_TANGENTS = {1.0, 0.0, 0.0, 0.0, 0.0, 0.0};

    /**
     * Times of the control points, at one third and two thirds of the segment.
     */
    private static final double[] START_CONTROL_TIMES = {5.0 / 3.0};

    /**
     * Times of the second control point.
     */
    private static final double[] END_CONTROL_TIMES = {7.0 / 3.0};

    /**
     * Values of the first control point of the translations.
     */
    private static final double[] START_CONTROL = {0.0, 3.0, 1.0};

    /**
     * Values of the second control point of the translations.
     */
    private static final double[] END_CONTROL = {0.0, 3.0, 2.0};

    /**
     * Cosine and sine of 45 degrees.
     */
    private static final double HALF_SQRT_2 = Math.sqrt(2.0) / 2.0;

    /**
     * Quaternions of the identity and of a rotation of 90 degrees around the z axis.
     */
    private static final double[] ROTATIONS = {1.0, 0.0, 0.0, 0.0, HALF_SQRT_2, 0.0, 0.0, HALF_SQRT_2};

    /**
     * Value of the d component of the outgoing tangent of the first rotation.
     */
    private static final double ROTATION_TANGENT = 0.5;

    /**
     * Weight of the second rotation at a quarter of a cubic segment with flat ends.
     */
    private static final double CUBIC_QUARTER_WEIGHT = 0.15625;

    /**
     * Weight of the outgoing tangent of a Hermite spline at a quarter of the segment.
     */
    private static final double TANGENT_QUARTER_WEIGHT = 0.140625;

    /**
     * Weight of the outgoing tangent of a Hermite spline at the middle of the segment.
     */
    private static final double TANGENT_MIDDLE_WEIGHT = 0.125;

    /**
     * Rest translation of the animated node.
     */
    private static final double[] REST_TRANSLATION = {5.0, -2.0, 1.5};

    /**
     * Rest rotation of the animated node: 90 degrees around the z axis.
     */
    private static final double[] REST_ROTATION = {HALF_SQRT_2, 0.0, 0.0, HALF_SQRT_2};

    /**
     * Rest scale of the animated node.
     */
    private static final double[] REST_SCALE = {2.0, 3.0, 4.0};

    /**
     * Shear value of a matrix that cannot be decomposed, stored at row 0 of column 1.
     */
    private static final double SHEAR = 0.7;

    /**
     * Position of the shear in a matrix.
     */
    private static final int SHEAR_POSITION = 4;

    /**
     * Iterations run before the allocated memory is measured.
     */
    private static final int WARM_UP = 20_000;

    /**
     * Iterations whose allocated memory is measured.
     */
    private static final int ITERATIONS = 100_000;

    /**
     * Number of different times used when sampling repeatedly.
     */
    private static final int TIME_STEPS = 97;

    /**
     * Time between two samples when sampling repeatedly.
     */
    private static final double TIME_STEP = 0.05;

    /**
     * Number of threads that sample at the same time.
     */
    private static final int THREADS = 8;

    /**
     * Number of times sampled by each thread.
     */
    private static final int SAMPLES_PER_THREAD = 2_000;

    /**
     * The constructor rejects null arguments.
     */
    @Test
    void constructor_whenArgumentIsNull_throwsIllegalArgumentException() {
        final var scene = singleNodeScene(restTransform());
        final var animation = new Animation(null, List.of());

        assertAll(
                () -> assertThrows(IllegalArgumentException.class, () -> new AnimationSampler(null, animation)),
                () -> assertThrows(IllegalArgumentException.class, () -> new AnimationSampler(scene, null)));
    }

    /**
     * The constructor rejects an animation of a node that does not exist.
     */
    @Test
    void constructor_whenNodeDoesNotExist_throwsIllegalArgumentException() {
        final var scene = singleNodeScene(restTransform());
        final var animation = animationOf(AnimationChannel.step(1, Property.SCALE, TIMES, SCALES));

        assertThrows(IllegalArgumentException.class, () -> new AnimationSampler(scene, animation));
    }

    /**
     * A node that cannot be decomposed is rejected if one of its properties has no channel.
     *
     * @param missing property without a channel.
     */
    @ParameterizedTest
    @EnumSource(Property.class)
    void constructor_whenNodeCannotBeDecomposedAndAPropertyIsMissing_throwsIllegalArgumentException(
            final Property missing) {
        final var scene = singleNodeScene(NodeTransform.ofMatrix(shearMatrix()));
        final var channels = new ArrayList<>(allProperties(0, Interpolation.LINEAR));
        channels.removeIf(channel -> channel.getProperty() == missing);
        final var animation = new Animation(null, channels);

        final var exception = assertThrows(IllegalArgumentException.class,
                () -> new AnimationSampler(scene, animation));

        assertTrue(exception.getMessage().contains("node 0"));
    }

    /**
     * A node that cannot be decomposed is accepted if its three properties have channels.
     */
    @Test
    void constructor_whenNodeCannotBeDecomposedButAllPropertiesHaveChannels_samplesThem() {
        final var scene = singleNodeScene(NodeTransform.ofMatrix(shearMatrix()));
        final var sampler = new AnimationSampler(scene,
                new Animation(null, allProperties(0, Interpolation.LINEAR)));
        final var pose = new ScenePose(scene);

        sampler.sample(FIRST_TIME, pose);

        assertArrayEquals(matrix(NO_TRANSLATION, 0.0, new double[]{1.0, 1.0, 1.0}), local(pose, 0), TOLERANCE);
    }

    /**
     * The scene and the animation are the ones given, although the animation is not one of the scene.
     */
    @Test
    void getScene_whenSamplerIsCreated_returnsItsSceneAndAnimation() {
        final var scene = singleNodeScene(restTransform());
        final var animation = animationOf(AnimationChannel.step(0, Property.SCALE, TIMES, SCALES));

        final var sampler = new AnimationSampler(scene, animation);

        assertAll(
                () -> assertSame(scene, sampler.getScene()),
                () -> assertSame(animation, sampler.getAnimation()));
    }

    /**
     * A translation follows its interpolation and holds its ends.
     *
     * @param interpolation interpolation of the channel.
     */
    @ParameterizedTest
    @EnumSource(Interpolation.class)
    void sample_whenChannelIsTranslation_interpolatesIt(final Interpolation interpolation) {
        final var scene = singleNodeScene(restTransform());
        final var sampler = new AnimationSampler(scene,
                animationOf(channel(0, Property.TRANSLATION, interpolation)));
        final var pose = new ScenePose(scene);
        final var first = new double[]{0.0, 0.0, 0.0};
        final var last = new double[]{2.0, 4.0, 6.0};
        final var quarter = quarterVector(interpolation);
        final var middle = middleVector(interpolation);

        assertAll(
                () -> assertTranslation(sampler, pose, BEFORE, first),
                () -> assertTranslation(sampler, pose, FIRST_TIME, first),
                () -> assertTranslation(sampler, pose, QUARTER_TIME, quarter),
                () -> assertTranslation(sampler, pose, MIDDLE_TIME, middle),
                () -> assertTranslation(sampler, pose, LAST_TIME, last),
                () -> assertTranslation(sampler, pose, AFTER, last));
    }

    /**
     * A scale follows its interpolation and holds its ends.
     *
     * @param interpolation interpolation of the channel.
     */
    @ParameterizedTest
    @EnumSource(Interpolation.class)
    void sample_whenChannelIsScale_interpolatesIt(final Interpolation interpolation) {
        final var scene = singleNodeScene(restTransform());
        final var sampler = new AnimationSampler(scene,
                animationOf(channel(0, Property.SCALE, interpolation)));
        final var pose = new ScenePose(scene);
        final var first = new double[]{1.0, 1.0, 1.0};
        final var last = new double[]{3.0, 5.0, 7.0};
        final var quarter = plusOne(quarterVector(interpolation));
        final var middle = plusOne(middleVector(interpolation));

        assertAll(
                () -> assertScale(sampler, pose, BEFORE, first),
                () -> assertScale(sampler, pose, FIRST_TIME, first),
                () -> assertScale(sampler, pose, QUARTER_TIME, quarter),
                () -> assertScale(sampler, pose, MIDDLE_TIME, middle),
                () -> assertScale(sampler, pose, LAST_TIME, last),
                () -> assertScale(sampler, pose, AFTER, last));
    }

    /**
     * A rotation follows its interpolation and holds its ends.
     *
     * @param interpolation interpolation of the channel.
     */
    @ParameterizedTest
    @EnumSource(Interpolation.class)
    void sample_whenChannelIsRotation_interpolatesIt(final Interpolation interpolation) {
        final var scene = singleNodeScene(restTransform());
        final var sampler = new AnimationSampler(scene,
                animationOf(channel(0, Property.ROTATION, interpolation)));
        final var pose = new ScenePose(scene);
        final var quarter = quarterAngle(interpolation);
        final var middle = middleAngle(interpolation);

        assertAll(
                () -> assertRotation(sampler, pose, BEFORE, 0.0),
                () -> assertRotation(sampler, pose, FIRST_TIME, 0.0),
                () -> assertRotation(sampler, pose, QUARTER_TIME, quarter),
                () -> assertRotation(sampler, pose, MIDDLE_TIME, middle),
                () -> assertRotation(sampler, pose, LAST_TIME, Math.PI / 2.0),
                () -> assertRotation(sampler, pose, AFTER, Math.PI / 2.0));
    }

    /**
     * A channel with a single keyframe is constant.
     *
     * @param interpolation interpolation of the channels.
     */
    @ParameterizedTest
    @EnumSource(Interpolation.class)
    void sample_whenChannelsHaveOneKeyframe_holdsIt(final Interpolation interpolation) {
        final var scene = singleNodeScene(NodeTransform.IDENTITY);
        final var time = new double[]{MIDDLE_TIME};
        final var animation = new Animation(null, List.of(
                singleKeyframe(Property.TRANSLATION, interpolation, time, REST_TRANSLATION),
                singleKeyframe(Property.ROTATION, interpolation, time, REST_ROTATION),
                singleKeyframe(Property.SCALE, interpolation, time, REST_SCALE)));
        final var sampler = new AnimationSampler(scene, animation);
        final var pose = new ScenePose(scene);
        final var expected = matrix(REST_TRANSLATION, Math.PI / 2.0, REST_SCALE);

        for (final var sampled : new double[]{BEFORE, MIDDLE_TIME, AFTER}) {
            pose.reset();
            sampler.sample(sampled, pose);

            assertArrayEquals(expected, local(pose, 0), TOLERANCE);
        }
    }

    /**
     * A quaternion and its opposite are the same rotation, so nothing turns between them.
     *
     * @param interpolation interpolation of the channel.
     */
    @ParameterizedTest
    @EnumSource(value = Interpolation.class, names = {"STEP", "LINEAR"})
    void sample_whenNextRotationIsTheOpposite_doesNotTurn(final Interpolation interpolation) {
        final var scene = singleNodeScene(NodeTransform.IDENTITY);
        final var values = new double[]{HALF_SQRT_2, 0.0, 0.0, HALF_SQRT_2, -HALF_SQRT_2, 0.0, 0.0, -HALF_SQRT_2};
        final var channel = interpolation == Interpolation.STEP
                ? AnimationChannel.step(0, Property.ROTATION, TIMES, values)
                : AnimationChannel.linear(0, Property.ROTATION, TIMES, values);
        final var sampler = new AnimationSampler(scene, animationOf(channel));
        final var pose = new ScenePose(scene);

        assertAll(
                () -> assertRotationOnly(sampler, pose, QUARTER_TIME, Math.PI / 2.0),
                () -> assertRotationOnly(sampler, pose, MIDDLE_TIME, Math.PI / 2.0),
                () -> assertRotationOnly(sampler, pose, LAST_TIME, Math.PI / 2.0));
    }

    /**
     * Properties without a channel take the rest value, even if the pose was changed before.
     */
    @Test
    void sample_whenPropertiesHaveNoChannel_restoresTheirRestValues() {
        final var scene = singleNodeScene(restTransform());
        final var sampler = new AnimationSampler(scene,
                animationOf(channel(0, Property.TRANSLATION, Interpolation.LINEAR)));
        final var pose = new ScenePose(scene);
        pose.setLocalTransform(0, NodeTransform.IDENTITY);

        sampler.sample(MIDDLE_TIME, pose);

        assertArrayEquals(matrix(new double[]{1.0, 2.0, 3.0}, Math.PI / 2.0, REST_SCALE), local(pose, 0),
                TOLERANCE);
    }

    /**
     * Nodes without channels keep what the pose had, and descendants of animated nodes follow them.
     */
    @Test
    void sample_whenNodeHasNoChannel_leavesItsLocalTransformAndFollowsItsParent() {
        final var builder = new Scene.Builder();
        final var parent = builder.addNode("parent", Scene.NO_PARENT, NodeTransform.IDENTITY);
        final var child = builder.addNode("child", parent, restTransform());
        final var other = builder.addNode("other", Scene.NO_PARENT, restTransform());
        final var scene = builder.build();
        final var sampler = new AnimationSampler(scene,
                animationOf(channel(parent, Property.TRANSLATION, Interpolation.LINEAR)));
        final var pose = new ScenePose(scene);
        pose.setLocalTransform(other, NodeTransform.IDENTITY);
        final var childLocal = local(pose, child);
        final var otherLocal = local(pose, other);
        pose.getGlobalMatrix(child, new float[LENGTH], 0);

        sampler.sample(LAST_TIME, pose);

        final var childGlobal = new float[LENGTH];
        pose.getGlobalMatrix(child, childGlobal, 0);
        assertAll(
                () -> assertArrayEquals(childLocal, local(pose, child)),
                () -> assertArrayEquals(otherLocal, local(pose, other)),
                () -> assertArrayEquals(matrix(new double[]{7.0, 2.0, 7.5}, Math.PI / 2.0, REST_SCALE), childGlobal,
                        TOLERANCE));
    }

    /**
     * Rest transforms given as a matrix or as operations are decomposed.
     *
     * @param type type of the rest transform.
     */
    @ParameterizedTest
    @EnumSource(NodeTransform.Type.class)
    void sample_whenRestTransformHasAnyType_keepsItsUnanimatedValues(final NodeTransform.Type type) {
        final var scene = singleNodeScene(restTransform(type));
        final var sampler = new AnimationSampler(scene,
                animationOf(channel(0, Property.TRANSLATION, Interpolation.LINEAR)));
        final var pose = new ScenePose(scene);

        sampler.sample(LAST_TIME, pose);

        assertArrayEquals(matrix(new double[]{2.0, 4.0, 6.0}, Math.PI / 2.0, REST_SCALE), local(pose, 0),
                TOLERANCE);
    }

    /**
     * The result of a time does not depend on the times sampled before.
     *
     * @param interpolation interpolation of the channels.
     */
    @ParameterizedTest
    @EnumSource(Interpolation.class)
    void sample_whenTimesGoBackwardsAndJump_returnsSameAsANewSampler(final Interpolation interpolation) {
        final var scene = singleNodeScene(restTransform());
        final var animation = new Animation(null, allProperties(0, interpolation));
        final var sampler = new AnimationSampler(scene, animation);
        final var pose = new ScenePose(scene);

        for (final var time : JUMPS) {
            sampler.sample(time, pose);
            final var expected = new ScenePose(scene);
            new AnimationSampler(scene, animation).sample(time, expected);

            assertArrayEquals(local(expected, 0), local(pose, 0));
        }
    }

    /**
     * An animation without channels changes nothing.
     */
    @Test
    void sample_whenAnimationHasNoChannels_leavesPoseUnchanged() {
        final var scene = singleNodeScene(restTransform());
        final var sampler = new AnimationSampler(scene, new Animation(null, List.of()));
        final var pose = new ScenePose(scene);
        pose.setLocalTransform(0, NodeTransform.IDENTITY);
        final var before = local(pose, 0);

        sampler.sample(MIDDLE_TIME, pose);

        assertAll(
                () -> assertArrayEquals(before, local(pose, 0)),
                () -> assertThrows(IllegalArgumentException.class, () -> sampler.sample(Double.NaN, pose)));
    }

    /**
     * A NaN time, a null pose and a pose of another scene are rejected without changing the pose.
     */
    @Test
    void sample_whenArgumentsAreInvalid_leavesPoseUnchanged() {
        final var scene = singleNodeScene(restTransform());
        final var sampler = new AnimationSampler(scene,
                new Animation(null, allProperties(0, Interpolation.LINEAR)));
        final var pose = new ScenePose(scene);
        final var foreign = new ScenePose(singleNodeScene(restTransform()));
        final var rest = local(pose, 0);

        assertAll(
                () -> assertThrows(IllegalArgumentException.class, () -> sampler.sample(Double.NaN, pose)),
                () -> assertThrows(IllegalArgumentException.class, () -> sampler.sample(MIDDLE_TIME, null)),
                () -> assertThrows(IllegalArgumentException.class, () -> sampler.sample(MIDDLE_TIME, foreign)),
                () -> assertArrayEquals(rest, local(pose, 0)),
                () -> assertArrayEquals(rest, local(foreign, 0)));
    }

    /**
     * One channel is written at the given position, with as many values as its property has.
     */
    @Test
    void sampleChannel_whenResultHasOffset_writesOnlyItsValues() {
        final var scene = singleNodeScene(restTransform());
        final var sampler = new AnimationSampler(scene,
                new Animation(null, allProperties(0, Interpolation.LINEAR)));
        final var translation = new double[TRANSLATION_ARRAY_LENGTH];
        final var rotation = new double[ROTATION_ARRAY_LENGTH];

        sampler.sampleChannel(0, MIDDLE_TIME, translation, 1);
        sampler.sampleChannel(1, AFTER, rotation, 1);

        assertAll(
                () -> assertArrayEquals(new double[]{0.0, 1.0, 2.0, 3.0, 0.0}, translation, TOLERANCE),
                () -> assertArrayEquals(new double[]{0.0, HALF_SQRT_2, 0.0, 0.0, HALF_SQRT_2, 0.0}, rotation,
                        TOLERANCE));
    }

    /**
     * Invalid channels, times and ranges are rejected without writing anything.
     */
    @Test
    void sampleChannel_whenArgumentsAreInvalid_writesNothing() {
        final var scene = singleNodeScene(restTransform());
        final var sampler = new AnimationSampler(scene,
                new Animation(null, allProperties(0, Interpolation.LINEAR)));
        final var result = new double[QUATERNION_LENGTH];

        assertAll(
                () -> assertThrows(IllegalArgumentException.class,
                        () -> sampler.sampleChannel(-1, MIDDLE_TIME, result, 0)),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> sampler.sampleChannel(CHANNEL_COUNT, MIDDLE_TIME, result, 0)),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> sampler.sampleChannel(0, Double.NaN, result, 0)),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> sampler.sampleChannel(0, MIDDLE_TIME, null, 0)),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> sampler.sampleChannel(0, MIDDLE_TIME, result, -1)),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> sampler.sampleChannel(0, MIDDLE_TIME, result, 2)),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> sampler.sampleChannel(1, MIDDLE_TIME, result, 1)),
                () -> assertArrayEquals(new double[QUATERNION_LENGTH], result));
    }

    /**
     * Sampling every interpolation, evaluating channels, blending and reading the matrices allocates no memory.
     */
    @Test
    void sample_whenCalledRepeatedly_allocatesNoMemory() {
        final var bean = ManagementFactory.getThreadMXBean();
        assumeTrue(bean instanceof ThreadMXBean);
        final var threads = (ThreadMXBean) bean;
        assumeTrue(threads.isThreadAllocatedMemorySupported() && threads.isThreadAllocatedMemoryEnabled());
        final var scene = chainScene();
        final var sampler = new AnimationSampler(scene, chainAnimation());
        final var first = new ScenePose(scene);
        final var second = new ScenePose(scene);
        final var blended = new ScenePose(scene);
        final var value = new double[QUATERNION_LENGTH];
        final var globals = new float[scene.getNodeCount() * LENGTH];
        final var threadId = Thread.currentThread().threadId();
        playRepeatedly(sampler, WARM_UP, first, second, blended, value, globals);

        final var before = threads.getThreadAllocatedBytes(threadId);
        playRepeatedly(sampler, ITERATIONS, first, second, blended, value, globals);
        final var allocated = threads.getThreadAllocatedBytes(threadId) - before;

        assertTrue(allocated < ITERATIONS, () -> "allocated bytes: " + allocated);
    }

    /**
     * Threads with their own sampler and pose over one scene get exactly the matrices of a single thread.
     *
     * @throws InterruptedException never.
     * @throws ExecutionException   never.
     */
    @Test
    void sample_whenSeveralThreadsShareTheScene_returnsSameAsOneThread()
            throws InterruptedException, ExecutionException {
        final var scene = chainScene();
        final var animation = chainAnimation();
        final var expected = sampleMany(scene, animation);
        final var tasks = new ArrayList<Callable<float[]>>();
        for (var i = 0; i < THREADS; i++) {
            tasks.add(() -> sampleMany(scene, animation));
        }

        try (final var executor = Executors.newFixedThreadPool(THREADS)) {
            for (final var result : executor.invokeAll(tasks)) {
                assertArrayEquals(expected, result.get());
            }
        }
    }

    /**
     * Samples an animation at many times and collects the global matrices.
     *
     * @param scene     the scene.
     * @param animation the animation.
     * @return the matrices of all the nodes at all the times.
     */
    private static float[] sampleMany(final Scene scene, final Animation animation) {
        final var sampler = new AnimationSampler(scene, animation);
        final var pose = new ScenePose(scene);
        final var length = scene.getNodeCount() * LENGTH;
        final var result = new float[SAMPLES_PER_THREAD * length];
        for (var i = 0; i < SAMPLES_PER_THREAD; i++) {
            sampler.sample((i % TIME_STEPS) * TIME_STEP, pose);
            pose.getGlobalMatrices(result, i * length);
        }
        return result;
    }

    /**
     * Samples two poses, evaluates a channel, blends the poses and reads the matrices.
     *
     * @param sampler    the sampler.
     * @param iterations number of times.
     * @param first      first pose.
     * @param second     second pose.
     * @param blended    pose where the two poses are blended.
     * @param value      result of a channel.
     * @param globals    result of all the global matrices.
     */
    private static void playRepeatedly(
            final AnimationSampler sampler, final int iterations, final ScenePose first, final ScenePose second,
            final ScenePose blended, final double[] value, final float[] globals) {
        final var channels = sampler.getAnimation().getChannels().size();
        for (var i = 0; i < iterations; i++) {
            final var time = (i % TIME_STEPS) * TIME_STEP;
            sampler.sample(time, first);
            sampler.sample(time + TIME_STEP, second);
            sampler.sampleChannel(i % channels, time, value, 0);
            blended.blend(first, second, TIME_STEP);
            blended.getGlobalMatrices(globals, 0);
        }
    }

    /**
     * Creates a chain with one node per interpolation.
     *
     * @return the scene.
     */
    private static Scene chainScene() {
        final var builder = new Scene.Builder();
        var parent = Scene.NO_PARENT;
        for (var i = 0; i < Interpolation.values().length; i++) {
            parent = builder.addNode(null, parent, restTransform());
        }
        return builder.build();
    }

    /**
     * Creates an animation of the three properties of each node of {@link #chainScene()}, each node with a different
     * interpolation.
     *
     * @return the animation.
     */
    private static Animation chainAnimation() {
        final var channels = new ArrayList<AnimationChannel>();
        for (final var interpolation : Interpolation.values()) {
            channels.addAll(allProperties(interpolation.ordinal(), interpolation));
        }
        return new Animation("chain", channels);
    }

    /**
     * Creates the translation, rotation and scale channels of a node, in that order.
     *
     * @param node          index of the node.
     * @param interpolation interpolation of the channels.
     * @return the channels.
     */
    private static List<AnimationChannel> allProperties(final int node, final Interpolation interpolation) {
        return Arrays.stream(Property.values()).map(property -> channel(node, property, interpolation)).toList();
    }

    /**
     * Creates a channel of two keyframes.
     *
     * @param node          index of the node.
     * @param property      animated property.
     * @param interpolation interpolation.
     * @return the channel.
     */
    private static AnimationChannel channel(final int node, final Property property,
                                            final Interpolation interpolation) {
        final var rotation = property == Property.ROTATION;
        final var values = switch (property) {
            case TRANSLATION -> TRANSLATIONS;
            case ROTATION -> ROTATIONS;
            case SCALE -> SCALES;
        };
        final var in = rotation ? new double[ROTATIONS.length] : IN_TANGENTS;
        final var out = rotation ? new double[]{0.0, 0.0, 0.0, ROTATION_TANGENT, 0.0, 0.0, 0.0, 0.0} : OUT_TANGENTS;
        return switch (interpolation) {
            case STEP -> AnimationChannel.step(node, property, TIMES, values);
            case LINEAR -> AnimationChannel.linear(node, property, TIMES, values);
            case CUBICSPLINE -> AnimationChannel.cubicSpline(node, property, TIMES, values, in, out);
            case HERMITE -> AnimationChannel.hermite(node, property, TIMES, values, in, out);
            case BEZIER -> AnimationChannel.bezier(node, property, TIMES, values, START_CONTROL_TIMES,
                    startControl(property), END_CONTROL_TIMES, endControl(property));
        };
    }

    /**
     * Gets the values of the first control point of a property.
     *
     * @param property animated property.
     * @return the values.
     */
    private static double[] startControl(final Property property) {
        return switch (property) {
            case TRANSLATION -> START_CONTROL;
            // the first control point of a rotation is its first keyframe
            case ROTATION -> Arrays.copyOfRange(ROTATIONS, 0, QUATERNION_LENGTH);
            case SCALE -> plusOne(START_CONTROL);
        };
    }

    /**
     * Gets the values of the second control point of a property.
     *
     * @param property animated property.
     * @return the values.
     */
    private static double[] endControl(final Property property) {
        return switch (property) {
            case TRANSLATION -> END_CONTROL;
            // the second control point of a rotation is its last keyframe
            case ROTATION -> Arrays.copyOfRange(ROTATIONS, QUATERNION_LENGTH, ROTATIONS.length);
            case SCALE -> plusOne(END_CONTROL);
        };
    }

    /**
     * Creates a channel of one keyframe.
     *
     * @param property      animated property.
     * @param interpolation interpolation.
     * @param time          time of the keyframe.
     * @param value         value of the keyframe.
     * @return the channel.
     */
    private static AnimationChannel singleKeyframe(final Property property, final Interpolation interpolation,
                                                   final double[] time, final double[] value) {
        final var zeros = new double[value.length];
        final var none = new double[0];
        return switch (interpolation) {
            case STEP -> AnimationChannel.step(0, property, time, value);
            case LINEAR -> AnimationChannel.linear(0, property, time, value);
            case CUBICSPLINE -> AnimationChannel.cubicSpline(0, property, time, value, zeros, zeros);
            case HERMITE -> AnimationChannel.hermite(0, property, time, value, zeros, zeros);
            case BEZIER -> AnimationChannel.bezier(0, property, time, value, none, none, none, none);
        };
    }

    /**
     * Gets the translation at a quarter of the segment, computed by hand.
     *
     * @param interpolation interpolation.
     * @return the translation.
     */
    private static double[] quarterVector(final Interpolation interpolation) {
        return switch (interpolation) {
            case STEP -> new double[]{0.0, 0.0, 0.0};
            case LINEAR -> new double[]{0.5, 1.0, 1.5};
            case CUBICSPLINE -> new double[]{0.59375, 0.25, 0.9375};
            case HERMITE -> new double[]{0.453125, 0.4375, 0.9375};
            case BEZIER -> new double[]{0.03125, 1.75, 0.796875};
        };
    }

    /**
     * Gets the translation at the middle of the segment, computed by hand.
     *
     * @param interpolation interpolation.
     * @return the translation.
     */
    private static double[] middleVector(final Interpolation interpolation) {
        return switch (interpolation) {
            case STEP -> new double[]{0.0, 0.0, 0.0};
            case LINEAR -> new double[]{1.0, 2.0, 3.0};
            case CUBICSPLINE -> new double[]{1.25, 1.0, 3.0};
            case HERMITE -> new double[]{1.125, 1.5, 3.0};
            case BEZIER -> new double[]{0.25, 2.75, 1.875};
        };
    }

    /**
     * Gets the angle around the z axis at a quarter of the segment. Cubic splines have a tangent in the d component
     * of the first quaternion, per second for CUBICSPLINE, so it is multiplied by the length of the segment.
     *
     * @param interpolation interpolation.
     * @return the angle in radians.
     */
    private static double quarterAngle(final Interpolation interpolation) {
        return switch (interpolation) {
            case STEP -> 0.0;
            case LINEAR -> Math.PI / 8.0;
            case CUBICSPLINE -> cubicAngle(CUBIC_QUARTER_WEIGHT,
                    TANGENT_QUARTER_WEIGHT * ROTATION_TANGENT * (LAST_TIME - FIRST_TIME));
            case HERMITE -> cubicAngle(CUBIC_QUARTER_WEIGHT, TANGENT_QUARTER_WEIGHT * ROTATION_TANGENT);
            case BEZIER -> cubicAngle(CUBIC_QUARTER_WEIGHT, 0.0);
        };
    }

    /**
     * Gets the angle around the z axis at the middle of the segment.
     *
     * @param interpolation interpolation.
     * @return the angle in radians.
     */
    private static double middleAngle(final Interpolation interpolation) {
        return switch (interpolation) {
            case STEP -> 0.0;
            case LINEAR, BEZIER -> Math.PI / 4.0;
            case CUBICSPLINE -> cubicAngle(MIDDLE_FRACTION,
                    TANGENT_MIDDLE_WEIGHT * ROTATION_TANGENT * (LAST_TIME - FIRST_TIME));
            case HERMITE -> cubicAngle(MIDDLE_FRACTION, TANGENT_MIDDLE_WEIGHT * ROTATION_TANGENT);
        };
    }

    /**
     * Computes the angle of a normalised cubic interpolation of the two rotations.
     *
     * @param weight  weight of the second rotation; the first one has the rest up to 1.
     * @param tangent value added to the d component by the tangent.
     * @return the angle in radians.
     */
    private static double cubicAngle(final double weight, final double tangent) {
        final var a = 1.0 - weight + weight * HALF_SQRT_2;
        final var d = weight * HALF_SQRT_2 + tangent;
        return 2.0 * Math.atan2(d, a);
    }

    /**
     * Checks the local matrix of the node when only its translation is animated.
     *
     * @param sampler     the sampler.
     * @param pose        the pose.
     * @param time        time to sample.
     * @param translation expected translation.
     */
    private static void assertTranslation(final AnimationSampler sampler, final ScenePose pose, final double time,
                                          final double[] translation) {
        sampler.sample(time, pose);

        assertArrayEquals(matrix(translation, Math.PI / 2.0, REST_SCALE), local(pose, 0), TOLERANCE);
    }

    /**
     * Checks the local matrix of the node when only its scale is animated.
     *
     * @param sampler the sampler.
     * @param pose    the pose.
     * @param time    time to sample.
     * @param scale   expected scale.
     */
    private static void assertScale(final AnimationSampler sampler, final ScenePose pose, final double time,
                                    final double[] scale) {
        sampler.sample(time, pose);

        assertArrayEquals(matrix(REST_TRANSLATION, Math.PI / 2.0, scale), local(pose, 0), TOLERANCE);
    }

    /**
     * Checks the local matrix of the node when only its rotation is animated.
     *
     * @param sampler the sampler.
     * @param pose    the pose.
     * @param time    time to sample.
     * @param angle   expected angle around the z axis.
     */
    private static void assertRotation(final AnimationSampler sampler, final ScenePose pose, final double time,
                                       final double angle) {
        sampler.sample(time, pose);

        assertArrayEquals(matrix(REST_TRANSLATION, angle, REST_SCALE), local(pose, 0), TOLERANCE);
    }

    /**
     * Checks the local matrix of a node whose rest transform is the identity and only its rotation is animated.
     *
     * @param sampler the sampler.
     * @param pose    the pose.
     * @param time    time to sample.
     * @param angle   expected angle around the z axis.
     */
    private static void assertRotationOnly(final AnimationSampler sampler, final ScenePose pose, final double time,
                                           final double angle) {
        sampler.sample(time, pose);

        assertArrayEquals(matrix(NO_TRANSLATION, angle, new double[]{1.0, 1.0, 1.0}), local(pose, 0), TOLERANCE);
    }

    /**
     * Writes by hand the matrix of a scale, a rotation around the z axis and a translation.
     *
     * @param translation translation.
     * @param angle       angle of the rotation in radians.
     * @param scale       scale.
     * @return the 16 values in column-major order.
     */
    private static float[] matrix(final double[] translation, final double angle, final double[] scale) {
        final var cos = Math.cos(angle);
        final var sin = Math.sin(angle);
        return new float[]{
                (float) (cos * scale[0]), (float) (sin * scale[0]), 0.0f, 0.0f,
                (float) (-sin * scale[1]), (float) (cos * scale[1]), 0.0f, 0.0f,
                0.0f, 0.0f, (float) scale[2], 0.0f,
                (float) translation[0], (float) translation[1], (float) translation[2], 1.0f};
    }

    /**
     * Adds one to each value.
     *
     * @param values the values.
     * @return a new array.
     */
    private static double[] plusOne(final double[] values) {
        return Arrays.stream(values).map(value -> value + 1.0).toArray();
    }

    /**
     * Creates the rest transform of the animated node.
     *
     * @return the transform.
     */
    private static NodeTransform restTransform() {
        return NodeTransform.ofTranslationRotationScale(REST_TRANSLATION, REST_ROTATION, REST_SCALE);
    }

    /**
     * Creates the rest transform of the animated node, defined in a given way.
     *
     * @param type way of defining it.
     * @return the transform.
     */
    private static NodeTransform restTransform(final NodeTransform.Type type) {
        return switch (type) {
            case TRANSLATION_ROTATION_SCALE -> restTransform();
            case MATRIX -> {
                final var values = new double[LENGTH];
                restTransform().getMatrix(values, 0);
                yield NodeTransform.ofMatrix(values);
            }
            case OPERATIONS -> NodeTransform.ofOperations(List.of(
                    TransformOperation.translation(null, REST_TRANSLATION[0], REST_TRANSLATION[1],
                            REST_TRANSLATION[2]),
                    TransformOperation.quaternionRotation(null, REST_ROTATION[0], REST_ROTATION[1],
                            REST_ROTATION[2], REST_ROTATION[3]),
                    TransformOperation.scale(null, REST_SCALE[0], REST_SCALE[1], REST_SCALE[2])));
        };
    }

    /**
     * Creates a matrix with shear, which cannot be decomposed.
     *
     * @return the 16 values in column-major order.
     */
    private static double[] shearMatrix() {
        final var result = new double[LENGTH];
        NodeTransform.IDENTITY.getMatrix(result, 0);
        result[SHEAR_POSITION] = SHEAR;
        return result;
    }

    /**
     * Creates a scene with one node.
     *
     * @param transform rest transform of the node.
     * @return the scene.
     */
    private static Scene singleNodeScene(final NodeTransform transform) {
        final var builder = new Scene.Builder();
        builder.addNode("node", Scene.NO_PARENT, transform);
        return builder.build();
    }

    /**
     * Creates an animation of one channel.
     *
     * @param channel the channel.
     * @return the animation.
     */
    private static Animation animationOf(final AnimationChannel channel) {
        return new Animation(null, List.of(channel));
    }

    /**
     * Gets the local matrix of a node.
     *
     * @param pose the pose.
     * @param node index of the node.
     * @return the matrix.
     */
    private static float[] local(final ScenePose pose, final int node) {
        final var result = new float[LENGTH];
        pose.getLocalMatrix(node, result, 0);
        return result;
    }
}
