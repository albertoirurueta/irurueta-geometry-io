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
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
import java.util.stream.Stream;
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
     * Index of the perspective camera in the scene with contents.
     */
    private static final int PERSPECTIVE_CAMERA = 0;

    /**
     * Index of the orthographic camera in the scene with contents.
     */
    private static final int ORTHOGRAPHIC_CAMERA = 1;

    /**
     * First values of the colour channels, of which colours without opacity use three.
     */
    private static final double[] FIRST_COLOR = {0.0, 0.25, 0.5, 1.0};

    /**
     * Last values of the colour channels, of which colours without opacity use three.
     */
    private static final double[] LAST_COLOR = {1.0, 0.75, 1.5, 0.0};

    /**
     * First value of the camera channels.
     */
    private static final double FIRST_PARAMETER = 0.5;

    /**
     * Last value of the camera channels.
     */
    private static final double LAST_PARAMETER = 1.5;

    /**
     * Fraction of the segment at {@link #QUARTER_TIME}.
     */
    private static final double QUARTER_FRACTION = 0.25;

    /**
     * Vertical field of view of the perspective camera.
     */
    private static final double FIELD_OF_VIEW = 1.0;

    /**
     * Aspect ratio of the perspective camera.
     */
    private static final double ASPECT_RATIO = 2.0;

    /**
     * Half width and half height of the orthographic camera.
     */
    private static final double HALF_SIZE = 3.0;

    /**
     * Near distance of the cameras.
     */
    private static final double NEAR = 1.0;

    /**
     * Far distance of the cameras.
     */
    private static final double FAR = 100.0;

    /**
     * Near distance beyond the far one.
     */
    private static final double BEYOND_FAR = 200.0;

    /**
     * Value of a colour set in a pose, exactly representable as a float.
     */
    private static final float POSE_COLOR = 0.125f;

    /**
     * Length of the array that receives a visibility, longer than needed.
     */
    private static final int VISIBILITY_ARRAY_LENGTH = 3;

    /**
     * Morph weights of the first keyframe, more than the values of any other property.
     */
    private static final double[] FIRST_WEIGHTS = {0.0, 1.0, -0.5, 0.25, 2.0};

    /**
     * Morph weights of the last keyframe.
     */
    private static final double[] LAST_WEIGHTS = {1.0, -1.0, 1.5, 0.75, 4.0};

    /**
     * Morph weights of the node in the scene.
     */
    private static final double[] REST_WEIGHTS = {0.5, 0.5, 0.5, 0.5, 0.5};

    /**
     * Length of the array that receives morph weights, longer than needed.
     */
    private static final int WEIGHTS_ARRAY_LENGTH = 7;

    /**
     * Number of weights smaller than the number of targets.
     */
    private static final int FEWER_WEIGHTS = 1;

    /**
     * Number of weights one less than the number of targets.
     */
    private static final int ONE_WEIGHT_SHORT = 4;

    /**
     * Number of weights one more than the number of targets.
     */
    private static final int ONE_WEIGHT_EXTRA = 6;

    /**
     * Position of the x translation in a matrix.
     */
    private static final int MATRIX_TRANSLATION = 12;

    /**
     * Number of values of a translation or a scale.
     */
    private static final int VECTOR_LENGTH = 3;

    /**
     * Position of the angle in the values of a rotation around an axis.
     */
    private static final int ANGLE_POSITION = 3;

    /**
     * Distance from the camera of a look-at to its interest point in the middle of its keyframes.
     */
    private static final int LOOK_AT_DISTANCE = 10;

    /**
     * Translation in the middle of the two translations.
     */
    private static final double[] MIDDLE_TRANSLATION = {1.0, 2.0, 3.0};

    /**
     * Translation of the last keyframe of an operation of any type.
     */
    private static final double[] TYPED_TRANSLATION = {2.0, 4.0, 6.0};

    /**
     * Scale of the last keyframe of an operation of any type.
     */
    private static final double[] TYPED_SCALE = {3.0, 5.0, 7.0};

    /**
     * Scale in the middle of the identity and {@link #TYPED_SCALE}.
     */
    private static final double[] MIDDLE_SCALE = {2.0, 3.0, 4.0};

    /**
     * Half turn in radians.
     */
    private static final double HALF_TURN = Math.PI;

    /**
     * Opacity of the first keyframe.
     */
    private static final double FIRST_OPACITY = 0.25;

    /**
     * Opacity of the last keyframe.
     */
    private static final double LAST_OPACITY = 0.75;

    /**
     * Horizontal field of view of the first keyframe.
     */
    private static final double FIRST_HORIZONTAL_FIELD_OF_VIEW = 0.5;

    /**
     * Horizontal field of view of the last keyframe.
     */
    private static final double LAST_HORIZONTAL_FIELD_OF_VIEW = 1.5;

    /**
     * Position of the green component of a colour.
     */
    private static final int GREEN = 1;

    /**
     * Value of the green component set by a channel.
     */
    private static final double GREEN_VALUE = 0.5;

    /**
     * Number of morph targets of a node with more targets than the bits of an integer.
     */
    private static final int MANY_TARGETS = 40;

    /**
     * A weight of that node after the first 32.
     */
    private static final int HIGH_WEIGHT = 35;

    /**
     * Rest value of all the weights of that node.
     */
    private static final double MANY_REST_WEIGHT = 0.5;

    /**
     * Weight of the second of two channels of weights when it is half way between its keyframes.
     */
    private static final float MIDDLE_HIGH_WEIGHT = 6.0f;

    /**
     * Value that a channel of one weight holds.
     */
    private static final float CHANNEL_WEIGHT = 3.0f;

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
    @EnumSource(value = Property.class, names = {"TRANSLATION", "ROTATION", "SCALE"})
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
     * A visibility is held until the next keyframe.
     */
    @Test
    void sample_whenChannelIsVisibility_holdsEachValue() {
        final var scene = contentScene(restTransform());
        final var sampler = new AnimationSampler(scene, animationOf(visibilityChannel()));
        final var pose = new ScenePose(scene);

        assertAll(
                () -> assertVisibility(sampler, pose, BEFORE, true),
                () -> assertVisibility(sampler, pose, FIRST_TIME, true),
                () -> assertVisibility(sampler, pose, MIDDLE_TIME, true),
                () -> assertVisibility(sampler, pose, LAST_TIME, false),
                () -> assertVisibility(sampler, pose, AFTER, false),
                () -> assertVisibility(sampler, pose, QUARTER_TIME, true));
    }

    /**
     * A colour is interpolated and holds its ends.
     *
     * @param property a colour property.
     */
    @ParameterizedTest
    @EnumSource(value = Property.class,
            names = {"BASE_COLOR", "EMISSIVE_COLOR", "AMBIENT_COLOR", "DIFFUSE_COLOR", "SPECULAR_COLOR"})
    void sample_whenChannelIsColor_interpolatesIt(final Property property) {
        final var scene = contentScene(restTransform());
        final var sampler = new AnimationSampler(scene, animationOf(colorChannel(property)));
        final var pose = new ScenePose(scene);

        assertAll(
                () -> assertColor(sampler, pose, property, BEFORE, 0.0),
                () -> assertColor(sampler, pose, property, FIRST_TIME, 0.0),
                () -> assertColor(sampler, pose, property, QUARTER_TIME, QUARTER_FRACTION),
                () -> assertColor(sampler, pose, property, MIDDLE_TIME, MIDDLE_FRACTION),
                () -> assertColor(sampler, pose, property, LAST_TIME, 1.0),
                () -> assertColor(sampler, pose, property, AFTER, 1.0));
    }

    /**
     * A camera parameter is interpolated and holds its ends.
     *
     * @param property a camera property.
     */
    @ParameterizedTest
    @EnumSource(value = Property.class, names = {"VERTICAL_FIELD_OF_VIEW", "ASPECT_RATIO", "HALF_WIDTH",
            "HALF_HEIGHT", "NEAR", "FAR"})
    void sample_whenChannelIsCameraParameter_interpolatesIt(final Property property) {
        final var camera = property == Property.HALF_WIDTH || property == Property.HALF_HEIGHT
                ? ORTHOGRAPHIC_CAMERA : PERSPECTIVE_CAMERA;
        final var scene = contentScene(restTransform());
        final var sampler = new AnimationSampler(scene, animationOf(AnimationChannel.linear(camera, property, TIMES,
                new double[]{FIRST_PARAMETER, LAST_PARAMETER})));
        final var pose = new ScenePose(scene);

        assertAll(
                () -> assertParameter(sampler, pose, camera, property, BEFORE, 0.0),
                () -> assertParameter(sampler, pose, camera, property, FIRST_TIME, 0.0),
                () -> assertParameter(sampler, pose, camera, property, QUARTER_TIME, QUARTER_FRACTION),
                () -> assertParameter(sampler, pose, camera, property, MIDDLE_TIME, MIDDLE_FRACTION),
                () -> assertParameter(sampler, pose, camera, property, LAST_TIME, 1.0),
                () -> assertParameter(sampler, pose, camera, property, AFTER, 1.0));
    }

    /**
     * Colours and camera parameters without a channel keep the values of the pose.
     */
    @Test
    void sample_whenOtherValuesHaveNoChannel_keepsThoseOfThePose() {
        final var scene = contentScene(restTransform());
        final var sampler = new AnimationSampler(scene, animationOf(colorChannel(Property.EMISSIVE_COLOR)));
        final var pose = new ScenePose(scene);
        pose.setMaterialColor(0, Property.DIFFUSE_COLOR,
                new double[]{POSE_COLOR, POSE_COLOR, POSE_COLOR}, 0);
        pose.setCameraParameter(PERSPECTIVE_CAMERA, Property.NEAR, FIRST_PARAMETER);
        pose.setLocalVisible(0, false);
        pose.setLocalTransform(0, NodeTransform.IDENTITY);
        final var rest = local(pose, 0);

        sampler.sample(MIDDLE_TIME, pose);

        final var diffuse = new float[Property.DIFFUSE_COLOR.getComponentCount()];
        pose.getMaterialColor(0, Property.DIFFUSE_COLOR, diffuse, 0);
        assertAll(
                () -> assertArrayEquals(new float[]{POSE_COLOR, POSE_COLOR, POSE_COLOR}, diffuse),
                () -> assertEquals(FIRST_PARAMETER,
                        pose.getCameraParameter(PERSPECTIVE_CAMERA, Property.NEAR)),
                () -> assertFalse(pose.isLocalVisible(0)),
                () -> assertArrayEquals(rest, local(pose, 0)));
    }

    /**
     * A node with only a visibility channel keeps the transform of the pose.
     */
    @Test
    void sample_whenNodeHasOnlyVisibility_keepsTheTransformOfThePose() {
        final var scene = contentScene(restTransform());
        final var sampler = new AnimationSampler(scene, animationOf(visibilityChannel()));
        final var pose = new ScenePose(scene);
        pose.setLocalTransform(0, NodeTransform.IDENTITY);
        final var before = local(pose, 0);

        sampler.sample(LAST_TIME, pose);

        assertAll(
                () -> assertFalse(pose.isLocalVisible(0)),
                () -> assertArrayEquals(before, local(pose, 0)));
    }

    /**
     * A node that cannot be decomposed can have only a visibility channel.
     */
    @Test
    void sample_whenNodeWithOnlyVisibilityCannotBeDecomposed_keepsItsMatrix() {
        final var scene = contentScene(NodeTransform.ofMatrix(shearMatrix()));
        final var sampler = new AnimationSampler(scene, animationOf(visibilityChannel()));
        final var pose = new ScenePose(scene);
        final var rest = local(pose, 0);

        sampler.sample(LAST_TIME, pose);

        assertAll(
                () -> assertFalse(pose.isLocalVisible(0)),
                () -> assertArrayEquals(rest, local(pose, 0)));
    }

    /**
     * The visibility and the transform of a node can be animated at the same time.
     */
    @Test
    void sample_whenNodeHasVisibilityAndTransform_writesBoth() {
        final var scene = contentScene(restTransform());
        final var sampler = new AnimationSampler(scene, new Animation(null,
                List.of(visibilityChannel(), channel(0, Property.TRANSLATION, Interpolation.LINEAR))));
        final var pose = new ScenePose(scene);

        sampler.sample(LAST_TIME, pose);

        assertAll(
                () -> assertFalse(pose.isLocalVisible(0)),
                () -> assertArrayEquals(matrix(new double[]{2.0, 4.0, 6.0}, Math.PI / 2.0, REST_SCALE),
                        local(pose, 0), TOLERANCE));
    }

    /**
     * A camera whose animated parameters are not valid has no projection, and nothing fails.
     */
    @Test
    void sample_whenCameraParametersBecomeInvalid_givesNoProjection() {
        final var scene = contentScene(restTransform());
        final var sampler = new AnimationSampler(scene, animationOf(AnimationChannel.linear(PERSPECTIVE_CAMERA,
                Property.NEAR, TIMES, new double[]{NEAR, BEYOND_FAR})));
        final var pose = new ScenePose(scene);
        final var projection = new float[LENGTH];

        sampler.sample(FIRST_TIME, pose);
        final var valid = pose.getProjectionMatrix(PERSPECTIVE_CAMERA, projection, 0);
        sampler.sample(LAST_TIME, pose);
        final var invalid = pose.getProjectionMatrix(PERSPECTIVE_CAMERA, projection, 0);

        assertAll(
                () -> assertTrue(valid),
                () -> assertFalse(invalid),
                () -> assertArrayEquals(new float[LENGTH], projection));
    }

    /**
     * Huge keyframes whose interpolation overflows do not make the sampler fail.
     */
    @Test
    void sample_whenInterpolationOverflows_doesNotThrow() {
        final var scene = contentScene(restTransform());
        final var huge = Double.MAX_VALUE;
        final var colorTimes = new double[]{FIRST_TIME, LAST_TIME};
        final var sampler = new AnimationSampler(scene, new Animation(null, List.of(
                AnimationChannel.cubicSpline(0, Property.EMISSIVE_COLOR, colorTimes,
                        new double[]{huge, -huge, huge, huge, -huge, -huge},
                        new double[]{0.0, 0.0, 0.0, -huge, huge, huge},
                        new double[]{huge, -huge, -huge, 0.0, 0.0, 0.0}),
                AnimationChannel.cubicSpline(PERSPECTIVE_CAMERA, Property.NEAR, colorTimes,
                        new double[]{huge, huge}, new double[]{0.0, -huge}, new double[]{huge, 0.0}))));
        final var pose = new ScenePose(scene);
        final var color = new float[Property.EMISSIVE_COLOR.getComponentCount()];
        final var projection = new float[LENGTH];

        sampler.sample(MIDDLE_TIME, pose);

        pose.getMaterialColor(0, Property.EMISSIVE_COLOR, color, 0);
        assertAll(
                () -> assertFalse(pose.getProjectionMatrix(PERSPECTIVE_CAMERA, projection, 0)),
                () -> assertFalse(Float.isNaN(color[0]) || Float.isNaN(color[1]) || Float.isNaN(color[2])));
    }

    /**
     * Channels of materials and cameras that do not exist are rejected.
     *
     * @param property a property of a material or a camera.
     */
    @ParameterizedTest
    @EnumSource(value = Property.class, names = {"BASE_COLOR", "NEAR", "VISIBILITY"})
    void constructor_whenTargetDoesNotExist_throwsIllegalArgumentException(final Property property) {
        final var scene = contentScene(restTransform());
        final var values = new double[property.getComponentCount() * TIMES.length];
        final var animation = animationOf(AnimationChannel.step(2, property, TIMES, values));

        assertThrows(IllegalArgumentException.class, () -> new AnimationSampler(scene, animation));
    }

    /**
     * A property of the other type of camera is rejected.
     *
     * @param property a property that only one type of camera has.
     */
    @ParameterizedTest
    @EnumSource(value = Property.class,
            names = {"VERTICAL_FIELD_OF_VIEW", "ASPECT_RATIO", "HALF_WIDTH", "HALF_HEIGHT"})
    void constructor_whenPropertyIsOfTheOtherTypeOfCamera_throwsIllegalArgumentException(final Property property) {
        final var camera = property == Property.HALF_WIDTH || property == Property.HALF_HEIGHT
                ? PERSPECTIVE_CAMERA : ORTHOGRAPHIC_CAMERA;
        final var scene = contentScene(restTransform());
        final var animation = animationOf(AnimationChannel.step(camera, property, TIMES,
                new double[]{FIRST_PARAMETER, LAST_PARAMETER}));

        assertThrows(IllegalArgumentException.class, () -> new AnimationSampler(scene, animation));
    }

    /**
     * Channels of one and four values are written with as many values as they have.
     */
    @Test
    void sampleChannel_whenChannelHasOneOrFourValues_writesOnlyThem() {
        final var scene = contentScene(restTransform());
        final var sampler = new AnimationSampler(scene,
                new Animation(null, List.of(visibilityChannel(), colorChannel(Property.BASE_COLOR))));
        final var visibility = new double[VISIBILITY_ARRAY_LENGTH];
        final var color = new double[ROTATION_ARRAY_LENGTH];

        sampler.sampleChannel(0, BEFORE, visibility, 1);
        sampler.sampleChannel(1, AFTER, color, 1);

        assertAll(
                () -> assertArrayEquals(new double[]{0.0, 1.0, 0.0}, visibility),
                () -> assertArrayEquals(new double[]{0.0, 1.0, 0.75, 1.5, 0.0, 0.0}, color, TOLERANCE),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> sampler.sampleChannel(0, BEFORE, visibility, VISIBILITY_ARRAY_LENGTH)),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> sampler.sampleChannel(1, BEFORE, color, VISIBILITY_ARRAY_LENGTH)));
    }

    /**
     * Sampling visibility, colours and camera parameters allocates no memory.
     */
    @Test
    void sample_whenEveryPropertyIsAnimatedRepeatedly_allocatesNoMemory() {
        final var bean = ManagementFactory.getThreadMXBean();
        assumeTrue(bean instanceof ThreadMXBean);
        final var threads = (ThreadMXBean) bean;
        assumeTrue(threads.isThreadAllocatedMemorySupported() && threads.isThreadAllocatedMemoryEnabled());
        final var scene = contentScene(restTransform());
        final var sampler = new AnimationSampler(scene, contentAnimation());
        final var pose = new ScenePose(scene);
        final var value = new double[QUATERNION_LENGTH];
        final var result = new float[LENGTH];
        final var threadId = Thread.currentThread().threadId();
        sampleContents(sampler, WARM_UP, pose, value, result);

        final var before = threads.getThreadAllocatedBytes(threadId);
        sampleContents(sampler, ITERATIONS, pose, value, result);
        final var allocated = threads.getThreadAllocatedBytes(threadId) - before;

        assertTrue(allocated < ITERATIONS, () -> "allocated bytes: " + allocated);
    }

    /**
     * Threads that sample every property of one scene get exactly the values of a single thread.
     *
     * @throws InterruptedException never.
     * @throws ExecutionException   never.
     */
    @Test
    void sample_whenSeveralThreadsSampleEveryProperty_returnsSameAsOneThread()
            throws InterruptedException, ExecutionException {
        final var scene = contentScene(restTransform());
        final var animation = contentAnimation();
        final var expected = sampleManyContents(scene, animation);
        final var tasks = new ArrayList<Callable<float[]>>();
        for (var i = 0; i < THREADS; i++) {
            tasks.add(() -> sampleManyContents(scene, animation));
        }

        try (final var executor = Executors.newFixedThreadPool(THREADS)) {
            for (final var result : executor.invokeAll(tasks)) {
                assertArrayEquals(expected, result.get());
            }
        }
    }

    /**
     * Morph weights follow their interpolation and hold their ends.
     *
     * @param interpolation interpolation of the channel.
     */
    @ParameterizedTest
    @EnumSource(Interpolation.class)
    void sample_whenChannelIsMorphWeights_interpolatesEveryWeight(final Interpolation interpolation) {
        final var scene = morphScene(restTransform());
        final var sampler = new AnimationSampler(scene, animationOf(weightsChannel(interpolation)));
        final var pose = new ScenePose(scene);

        assertAll(
                () -> assertWeights(sampler, pose, BEFORE, 0.0),
                () -> assertWeights(sampler, pose, FIRST_TIME, 0.0),
                () -> assertWeights(sampler, pose, QUARTER_TIME, quarterWeight(interpolation)),
                () -> assertWeights(sampler, pose, MIDDLE_TIME, middleWeight(interpolation)),
                () -> assertWeights(sampler, pose, LAST_TIME, 1.0),
                () -> assertWeights(sampler, pose, AFTER, 1.0));
    }

    /**
     * Infinite times give the morph weights of the first and last keyframes.
     *
     * @param interpolation interpolation of the channel.
     */
    @ParameterizedTest
    @EnumSource(Interpolation.class)
    void sample_whenTimeOfMorphWeightsIsInfinite_holdsTheEndWeights(final Interpolation interpolation) {
        final var scene = morphScene(restTransform());
        final var sampler = new AnimationSampler(scene, animationOf(weightsChannel(interpolation)));
        final var pose = new ScenePose(scene);

        assertAll(
                () -> assertWeights(sampler, pose, Double.POSITIVE_INFINITY, 1.0),
                () -> assertWeights(sampler, pose, Double.NEGATIVE_INFINITY, 0.0));
    }

    /**
     * The transform, visibility and morph weights of one node are written each by its channel.
     */
    @Test
    void sample_whenNodeHasTransformVisibilityAndMorphWeights_writesEach() {
        final var scene = morphScene(restTransform());
        final var sampler = new AnimationSampler(scene, new Animation(null, List.of(
                weightsChannel(Interpolation.LINEAR), visibilityChannel(),
                channel(0, Property.TRANSLATION, Interpolation.LINEAR))));
        final var pose = new ScenePose(scene);

        assertAll(
                () -> assertWeights(sampler, pose, MIDDLE_TIME, MIDDLE_FRACTION),
                () -> assertTrue(pose.isLocalVisible(0)),
                () -> assertArrayEquals(matrix(new double[]{1.0, 2.0, 3.0}, Math.PI / 2.0, REST_SCALE),
                        local(pose, 0), TOLERANCE),
                () -> assertWeights(sampler, pose, LAST_TIME, 1.0),
                () -> assertFalse(pose.isLocalVisible(0)));
    }

    /**
     * A channel of morph weights keeps the transform and visibility that the node has in the pose, even if its
     * transform cannot be decomposed.
     */
    @Test
    void sample_whenNodeHasOnlyMorphWeights_keepsItsTransformAndVisibility() {
        final var scene = morphScene(NodeTransform.ofMatrix(shearMatrix()));
        final var sampler = new AnimationSampler(scene, animationOf(weightsChannel(Interpolation.LINEAR)));
        final var pose = new ScenePose(scene);
        pose.setLocalVisible(0, false);
        final var expected = local(pose, 0);

        sampler.sample(LAST_TIME, pose);

        assertAll(
                () -> assertFalse(pose.isLocalVisible(0)),
                () -> assertArrayEquals(expected, local(pose, 0), TOLERANCE));
    }

    /**
     * One channel of morph weights writes one value per target at the offset.
     */
    @Test
    void sampleChannel_whenChannelIsMorphWeights_writesOnlyItsValues() {
        final var scene = morphScene(restTransform());
        final var sampler = new AnimationSampler(scene, animationOf(weightsChannel(Interpolation.LINEAR)));
        final var result = new double[WEIGHTS_ARRAY_LENGTH];
        Arrays.fill(result, SHEAR);

        sampler.sampleChannel(0, MIDDLE_TIME, result, 1);

        assertArrayEquals(new double[]{SHEAR, 0.5, 0.0, 0.5, 0.5, 3.0, SHEAR}, result, TOLERANCE);
    }

    /**
     * Morph weights that do not fit in the result are rejected and nothing is written.
     */
    @Test
    void sampleChannel_whenMorphWeightsDoNotFit_writesNothing() {
        final var scene = morphScene(restTransform());
        final var sampler = new AnimationSampler(scene, animationOf(weightsChannel(Interpolation.LINEAR)));
        final var result = new double[FIRST_WEIGHTS.length];

        assertThrows(IllegalArgumentException.class, () -> sampler.sampleChannel(0, MIDDLE_TIME, result, 1));

        assertArrayEquals(new double[FIRST_WEIGHTS.length], result);
    }

    /**
     * Channels whose number of weights is not the number of targets of the node are rejected.
     *
     * @param count number of weights of the channel.
     */
    @ParameterizedTest
    @ValueSource(ints = {FEWER_WEIGHTS, ONE_WEIGHT_SHORT, ONE_WEIGHT_EXTRA})
    void constructor_whenWeightCountIsNotTargetCount_throwsIllegalArgumentException(final int count) {
        final var scene = morphScene(restTransform());
        final var animation = animationOf(AnimationChannel.step(0, Property.MORPH_WEIGHTS, TIMES,
                new double[TIMES.length * count]));

        assertThrows(IllegalArgumentException.class, () -> new AnimationSampler(scene, animation));
    }

    /**
     * A channel of morph weights of a node without morph targets is rejected.
     */
    @Test
    void constructor_whenNodeHasNoMorphTargets_throwsIllegalArgumentException() {
        final var scene = singleNodeScene(restTransform());
        final var animation = animationOf(weightsChannel(Interpolation.LINEAR));

        assertThrows(IllegalArgumentException.class, () -> new AnimationSampler(scene, animation));
    }

    /**
     * Huge morph weights whose interpolation overflows are made finite.
     */
    @Test
    void sample_whenMorphWeightsOverflow_setsNumbers() {
        final var scene = morphScene(restTransform());
        final var count = FIRST_WEIGHTS.length;
        final var values = new double[TIMES.length * count];
        Arrays.fill(values, Double.MAX_VALUE);
        final var outTangents = new double[values.length];
        Arrays.fill(outTangents, 0, count, Double.MAX_VALUE);
        final var inTangents = new double[values.length];
        Arrays.fill(inTangents, count, values.length, -Double.MAX_VALUE);
        final var sampler = new AnimationSampler(scene, animationOf(AnimationChannel.cubicSpline(0,
                Property.MORPH_WEIGHTS, TIMES, values, inTangents, outTangents)));
        final var pose = new ScenePose(scene);
        final var weights = new float[count];

        sampler.sample(MIDDLE_TIME, pose);

        pose.getMorphWeights(0, weights, 0);
        for (final var weight : weights) {
            assertFalse(Float.isNaN(weight));
        }
    }

    /**
     * Sampling morph weights allocates no memory.
     */
    @Test
    void sample_whenMorphWeightsAreSampledRepeatedly_allocatesNoMemory() {
        final var bean = ManagementFactory.getThreadMXBean();
        assumeTrue(bean instanceof ThreadMXBean);
        final var threads = (ThreadMXBean) bean;
        assumeTrue(threads.isThreadAllocatedMemorySupported() && threads.isThreadAllocatedMemoryEnabled());
        final var scene = morphScene(restTransform());
        final var sampler = new AnimationSampler(scene, animationOf(weightsChannel(Interpolation.LINEAR)));
        final var pose = new ScenePose(scene);
        final var value = new double[FIRST_WEIGHTS.length];
        final var result = new float[FIRST_WEIGHTS.length];
        final var threadId = Thread.currentThread().threadId();
        sampleWeights(sampler, WARM_UP, pose, value, result);

        final var before = threads.getThreadAllocatedBytes(threadId);
        sampleWeights(sampler, ITERATIONS, pose, value, result);
        final var allocated = threads.getThreadAllocatedBytes(threadId) - before;

        assertTrue(allocated < ITERATIONS, () -> "allocated bytes: " + allocated);
    }

    /**
     * A channel of a whole translation operation interpolates it, at, between and outside keyframes.
     *
     * @param interpolation interpolation of the channel.
     */
    @ParameterizedTest
    @EnumSource(Interpolation.class)
    void sample_whenChannelAnimatesWholeOperation_interpolatesIt(final Interpolation interpolation) {
        final var scene = operationScene(TransformOperation.translation(null, 0.0, 0.0, 0.0));
        final var sampler = new AnimationSampler(scene, animationOf(operationChannel(
                AnimationTarget.ofOperation(0, 0, 0, VECTOR_LENGTH), interpolation, 0, VECTOR_LENGTH)));
        final var pose = new ScenePose(scene);

        assertAll(
                () -> assertLocal(sampler, pose, BEFORE, translationMatrix(0.0, 0.0, 0.0)),
                () -> assertLocal(sampler, pose, FIRST_TIME, translationMatrix(0.0, 0.0, 0.0)),
                () -> assertLocal(sampler, pose, QUARTER_TIME, translationMatrix(quarterVector(interpolation))),
                () -> assertLocal(sampler, pose, MIDDLE_TIME, translationMatrix(middleVector(interpolation))),
                () -> assertLocal(sampler, pose, LAST_TIME, translationMatrix(lastTranslation())),
                () -> assertLocal(sampler, pose, AFTER, translationMatrix(lastTranslation())));
    }

    /**
     * A channel of one member of an operation only changes that value.
     *
     * @param interpolation interpolation of the channel.
     */
    @ParameterizedTest
    @EnumSource(Interpolation.class)
    void sample_whenChannelAnimatesSingleMember_keepsTheOtherValues(final Interpolation interpolation) {
        final var scene = operationScene(TransformOperation.translation(null, REST_TRANSLATION[0],
                REST_TRANSLATION[1], REST_TRANSLATION[2]));
        final var sampler = new AnimationSampler(scene, animationOf(operationChannel(
                AnimationTarget.ofOperation(0, 0, 1, 1), interpolation, 1, 1)));
        final var pose = new ScenePose(scene);
        final var x = REST_TRANSLATION[0];
        final var z = REST_TRANSLATION[2];

        assertAll(
                () -> assertLocal(sampler, pose, BEFORE, translationMatrix(x, 0.0, z)),
                () -> assertLocal(sampler, pose, QUARTER_TIME,
                        translationMatrix(x, quarterVector(interpolation)[1], z)),
                () -> assertLocal(sampler, pose, MIDDLE_TIME,
                        translationMatrix(x, middleVector(interpolation)[1], z)),
                () -> assertLocal(sampler, pose, AFTER, translationMatrix(x, lastTranslation()[1], z)));
    }

    /**
     * A channel of one element of a matrix only changes that element.
     *
     * @param interpolation interpolation of the channel.
     */
    @ParameterizedTest
    @EnumSource(Interpolation.class)
    void sample_whenChannelAnimatesMatrixElement_keepsTheOtherElements(final Interpolation interpolation) {
        final var scene = operationScene(TransformOperation.matrix(null, identityMatrix()));
        final var sampler = new AnimationSampler(scene, animationOf(operationChannel(
                AnimationTarget.ofOperation(0, 0, MATRIX_TRANSLATION, 1), interpolation, 0, 1)));
        final var pose = new ScenePose(scene);

        assertAll(
                () -> assertLocal(sampler, pose, BEFORE, translationMatrix(0.0, 0.0, 0.0)),
                () -> assertLocal(sampler, pose, QUARTER_TIME,
                        translationMatrix(quarterVector(interpolation)[0], 0.0, 0.0)),
                () -> assertLocal(sampler, pose, MIDDLE_TIME,
                        translationMatrix(middleVector(interpolation)[0], 0.0, 0.0)),
                () -> assertLocal(sampler, pose, AFTER, translationMatrix(lastTranslation()[0], 0.0, 0.0)));
    }

    /**
     * A channel of a whole matrix interpolates it element by element.
     *
     * @param interpolation interpolation of the channel.
     */
    @ParameterizedTest
    @EnumSource(Interpolation.class)
    void sample_whenChannelAnimatesWholeMatrix_interpolatesEveryElement(final Interpolation interpolation) {
        final var scene = operationScene(TransformOperation.matrix(null, identityMatrix()));
        final var sampler = new AnimationSampler(scene, animationOf(matrixChannel(interpolation)));
        final var pose = new ScenePose(scene);

        assertAll(
                () -> assertLocal(sampler, pose, BEFORE, translationMatrix(0.0, 0.0, 0.0)),
                () -> assertLocal(sampler, pose, QUARTER_TIME, translationMatrix(quarterVector(interpolation))),
                () -> assertLocal(sampler, pose, MIDDLE_TIME, translationMatrix(middleVector(interpolation))),
                () -> assertLocal(sampler, pose, AFTER, translationMatrix(lastTranslation())));
    }

    /**
     * Each type of operation is computed from its interpolated values.
     *
     * @param type type of the operation.
     */
    @ParameterizedTest
    @EnumSource(TransformOperation.Type.class)
    void sample_whenOperationHasAnyType_computesItsMatrix(final TransformOperation.Type type) {
        final var first = typedOperation(type, false);
        final var last = typedOperation(type, true).getValues();
        final var values = Arrays.copyOf(first.getValues(), 2 * last.length);
        System.arraycopy(last, 0, values, last.length, last.length);
        final var scene = operationScene(first);
        final var sampler = new AnimationSampler(scene, animationOf(AnimationChannel.linear(
                AnimationTarget.ofOperation(0, 0, 0, last.length), TIMES, values)));
        final var pose = new ScenePose(scene);

        assertLocal(sampler, pose, MIDDLE_TIME, middleMatrix(type));
    }

    /**
     * A rotation from 0 to 360 degrees is at 180 degrees in the middle.
     */
    @Test
    void sample_whenRotationMakesAFullTurn_isAtHalfTurnInTheMiddle() {
        final var scene = operationScene(TransformOperation.axisRotation(null, 0.0, 0.0, 1.0, 0.0));
        final var sampler = new AnimationSampler(scene, animationOf(AnimationChannel.linear(
                AnimationTarget.ofOperation(0, 0, ANGLE_POSITION, 1), TIMES, new double[]{0.0, 2.0 * HALF_TURN})));
        final var pose = new ScenePose(scene);

        assertAll(
                () -> assertLocal(sampler, pose, BEFORE, rotationMatrix(0.0)),
                () -> assertLocal(sampler, pose, MIDDLE_TIME, rotationMatrix(HALF_TURN)),
                () -> assertLocal(sampler, pose, AFTER, rotationMatrix(0.0)));
    }

    /**
     * Several channels of the values of one operation, and channels of other operations, are applied in the order of
     * the operations, and operations without a channel keep their value.
     */
    @Test
    void sample_whenSeveralChannelsAnimateOperations_multipliesThemInOrder() {
        final var scene = operationScene(
                TransformOperation.translation(null, 0.0, REST_TRANSLATION[1], 0.0),
                TransformOperation.axisRotation(null, 0.0, 0.0, 1.0, HALF_TURN / 2.0),
                TransformOperation.scale(null, REST_SCALE[0], REST_SCALE[1], REST_SCALE[2]));
        final var sampler = new AnimationSampler(scene, new Animation(null, List.of(
                AnimationChannel.linear(AnimationTarget.ofOperation(0, 0, 0, 1), TIMES, new double[]{0.0, 2.0}),
                AnimationChannel.linear(AnimationTarget.ofOperation(0, 2, 2, 1), TIMES, new double[]{2.0, 4.0}),
                AnimationChannel.linear(AnimationTarget.ofOperation(0, 0, 2, 1), TIMES,
                        new double[]{4.0, 8.0}))));
        final var pose = new ScenePose(scene);

        assertLocal(sampler, pose, MIDDLE_TIME, matrix(new double[]{1.0, REST_TRANSLATION[1], 6.0},
                HALF_TURN / 2.0, new double[]{REST_SCALE[0], REST_SCALE[1], 3.0}));
    }

    /**
     * A node with channels of operations follows its operations whatever the pose had, and can have a channel of its
     * visibility. Another node can have a channel of translation.
     */
    @Test
    void sample_whenPoseWasChanged_replacesTheMatrixOfTheNodeWithOperations() {
        final var builder = new Scene.Builder();
        builder.addNode(null, Scene.NO_PARENT, NodeTransform.ofOperations(
                List.of(TransformOperation.translation(null, 0.0, 0.0, 0.0))));
        builder.addNode(null, Scene.NO_PARENT, restTransform());
        final var scene = builder.build();
        final var sampler = new AnimationSampler(scene, new Animation(null, List.of(
                AnimationChannel.linear(AnimationTarget.ofOperation(0, 0, 0, VECTOR_LENGTH), TIMES, TRANSLATIONS),
                visibilityChannel(),
                channel(1, Property.TRANSLATION, Interpolation.LINEAR))));
        final var pose = new ScenePose(scene);
        pose.setLocalMatrix(0, shearMatrix(), 0);

        sampler.sample(AFTER, pose);

        assertAll(
                () -> assertArrayEquals(translationMatrix(lastTranslation()), local(pose, 0), TOLERANCE),
                () -> assertFalse(pose.isLocalVisible(0)),
                () -> assertArrayEquals(matrix(lastTranslation(), HALF_TURN / 2.0, REST_SCALE), local(pose, 1),
                        TOLERANCE));
    }

    /**
     * A rotation whose axis becomes null is the identity.
     */
    @Test
    void sample_whenRotationAxisBecomesNull_givesTheIdentity() {
        final var scene = operationScene(TransformOperation.axisRotation(null, 0.0, 0.0, 1.0, HALF_TURN / 2.0));
        final var sampler = new AnimationSampler(scene, animationOf(AnimationChannel.linear(
                AnimationTarget.ofOperation(0, 0, 0, VECTOR_LENGTH), TIMES,
                new double[]{0.0, 0.0, 1.0, 0.0, 0.0, 0.0})));
        final var pose = new ScenePose(scene);

        assertAll(
                () -> assertLocal(sampler, pose, FIRST_TIME, rotationMatrix(HALF_TURN / 2.0)),
                () -> assertLocal(sampler, pose, LAST_TIME, translationMatrix(0.0, 0.0, 0.0)));
    }

    /**
     * Huge keyframes of an operation whose interpolation overflows do not give values that are not numbers.
     */
    @Test
    void sample_whenOperationInterpolationOverflows_givesNumbers() {
        final var huge = Double.MAX_VALUE;
        final var scene = operationScene(TransformOperation.translation(null, 0.0, 0.0, 0.0));
        final var sampler = new AnimationSampler(scene, animationOf(AnimationChannel.cubicSpline(
                AnimationTarget.ofOperation(0, 0, 0, VECTOR_LENGTH), TIMES,
                new double[]{huge, -huge, huge, huge, -huge, -huge},
                new double[]{0.0, 0.0, 0.0, -huge, huge, huge},
                new double[]{huge, -huge, -huge, 0.0, 0.0, 0.0})));
        final var pose = new ScenePose(scene);

        sampler.sample(MIDDLE_TIME, pose);

        for (final var value : local(pose, 0)) {
            assertFalse(Float.isNaN(value));
        }
    }

    /**
     * Two poses given by operations can be blended.
     */
    @Test
    void sample_whenTwoPosesOfOperationsAreBlended_interpolatesThem() {
        final var scene = operationScene(TransformOperation.translation(null, 0.0, 0.0, 0.0),
                TransformOperation.axisRotation(null, 0.0, 0.0, 1.0, 0.0));
        final var sampler = new AnimationSampler(scene, new Animation(null, List.of(
                AnimationChannel.linear(AnimationTarget.ofOperation(0, 0, 0, VECTOR_LENGTH), TIMES, TRANSLATIONS),
                AnimationChannel.linear(AnimationTarget.ofOperation(0, 1, ANGLE_POSITION, 1), TIMES,
                        new double[]{0.0, HALF_TURN / 2.0}))));
        final var first = new ScenePose(scene);
        final var last = new ScenePose(scene);
        final var blended = new ScenePose(scene);
        sampler.sample(FIRST_TIME, first);
        sampler.sample(LAST_TIME, last);

        blended.blend(first, last, MIDDLE_FRACTION);

        assertArrayEquals(matrix(MIDDLE_TRANSLATION, HALF_TURN / 4.0, new double[]{1.0, 1.0, 1.0}),
                local(blended, 0), TOLERANCE);
    }

    /**
     * A channel of an operation is evaluated on its own with as many values as it has.
     */
    @Test
    void sampleChannel_whenChannelAnimatesAnOperation_writesOnlyItsValues() {
        final var scene = operationScene(TransformOperation.translation(null, 0.0, 0.0, 0.0));
        final var sampler = new AnimationSampler(scene, animationOf(AnimationChannel.linear(
                AnimationTarget.ofOperation(0, 0, 1, 1), TIMES, new double[]{0.0, 2.0})));
        final var result = new double[VECTOR_LENGTH];

        sampler.sampleChannel(0, MIDDLE_TIME, result, 1);

        assertArrayEquals(new double[]{0.0, 1.0, 0.0}, result, TOLERANCE);
    }

    /**
     * A channel of some values of a colour keeps the others, and the opacity does not change the base colour.
     */
    @Test
    void sample_whenChannelsAnimatePartOfAColorAndOpacity_keepsTheRest() {
        final var scene = contentScene(restTransform());
        final var sampler = new AnimationSampler(scene, new Animation(null, List.of(
                AnimationChannel.linear(AnimationTarget.ofColor(Property.BASE_COLOR, 0, GREEN, 1), TIMES,
                        new double[]{GREEN_VALUE, GREEN_VALUE}),
                AnimationChannel.linear(0, Property.OPACITY, TIMES,
                        new double[]{FIRST_OPACITY, LAST_OPACITY}))));
        final var pose = new ScenePose(scene);
        final var expected = new float[QUATERNION_LENGTH];
        pose.getMaterialColor(0, Property.BASE_COLOR, expected, 0);
        expected[GREEN] = (float) GREEN_VALUE;
        final var color = new float[QUATERNION_LENGTH];
        final var opacity = new float[1];

        sampler.sample(MIDDLE_TIME, pose);

        assertAll(
                () -> assertTrue(pose.getMaterialColor(0, Property.BASE_COLOR, color, 0)),
                () -> assertArrayEquals(expected, color, TOLERANCE),
                () -> assertTrue(pose.getMaterialColor(0, Property.OPACITY, opacity, 0)),
                () -> assertEquals((float) MIDDLE_FRACTION, opacity[0], TOLERANCE));
    }

    /**
     * A channel of the horizontal field of view changes that of a horizontal camera.
     */
    @Test
    void sample_whenChannelIsHorizontalFieldOfView_interpolatesIt() {
        final var builder = new Scene.Builder();
        builder.addCamera(SceneCamera.perspectiveHorizontal(null, FIELD_OF_VIEW, ASPECT_RATIO, NEAR, FAR));
        final var scene = builder.build();
        final var sampler = new AnimationSampler(scene, animationOf(AnimationChannel.linear(0,
                Property.HORIZONTAL_FIELD_OF_VIEW, TIMES,
                new double[]{FIRST_HORIZONTAL_FIELD_OF_VIEW, LAST_HORIZONTAL_FIELD_OF_VIEW})));
        final var pose = new ScenePose(scene);

        sampler.sample(MIDDLE_TIME, pose);

        assertEquals((FIRST_HORIZONTAL_FIELD_OF_VIEW + LAST_HORIZONTAL_FIELD_OF_VIEW) / 2.0,
                pose.getCameraParameter(0, Property.HORIZONTAL_FIELD_OF_VIEW), TOLERANCE);
    }

    /**
     * A node cannot have channels of operations and of translation, rotation or scale.
     *
     * @param property a property of the transform of a node.
     */
    @ParameterizedTest
    @EnumSource(value = Property.class, names = {"TRANSLATION", "ROTATION", "SCALE"})
    void constructor_whenNodeHasOperationAndTransformChannels_throwsIllegalArgumentException(
            final Property property) {
        final var scene = singleNodeScene(restTransform(NodeTransform.Type.OPERATIONS));
        final var animation = new Animation(null, List.of(
                channel(0, property, Interpolation.LINEAR),
                AnimationChannel.linear(AnimationTarget.ofOperation(0, 0, 0, 1), TIMES, new double[]{0.0, 1.0})));

        final var exception = assertThrows(IllegalArgumentException.class,
                () -> new AnimationSampler(scene, animation));

        assertTrue(exception.getMessage().contains("node 0"));
    }

    /**
     * A channel of an operation that the node does not have is rejected.
     */
    @Test
    void constructor_whenOperationDoesNotExist_throwsIllegalArgumentException() {
        final var scene = operationScene(TransformOperation.translation(null, 0.0, 0.0, 0.0));
        final var animation = animationOf(AnimationChannel.linear(AnimationTarget.ofOperation(0, 1, 0, 1), TIMES,
                new double[]{0.0, 1.0}));

        assertThrows(IllegalArgumentException.class, () -> new AnimationSampler(scene, animation));
    }

    /**
     * Sampling operations of every type, partial colours and opacities allocates no memory.
     */
    @Test
    void sample_whenOperationsAreSampledRepeatedly_allocatesNoMemory() {
        final var bean = ManagementFactory.getThreadMXBean();
        assumeTrue(bean instanceof ThreadMXBean);
        final var threads = (ThreadMXBean) bean;
        assumeTrue(threads.isThreadAllocatedMemorySupported() && threads.isThreadAllocatedMemoryEnabled());
        final var operations = Arrays.stream(TransformOperation.Type.values())
                .map(type -> typedOperation(type, false)).toList();
        final var builder = new Scene.Builder();
        builder.addNode(null, Scene.NO_PARENT, NodeTransform.ofOperations(operations));
        builder.addMaterial(new Material());
        final var scene = builder.build();
        final var channels = new ArrayList<AnimationChannel>();
        for (var i = 0; i < operations.size(); i++) {
            final var last = typedOperation(operations.get(i).getType(), true).getValues();
            final var values = Arrays.copyOf(operations.get(i).getValues(), 2 * last.length);
            System.arraycopy(last, 0, values, last.length, last.length);
            channels.add(AnimationChannel.linear(AnimationTarget.ofOperation(0, i, 0, last.length), TIMES, values));
        }
        channels.add(AnimationChannel.linear(AnimationTarget.ofColor(Property.BASE_COLOR, 0, GREEN, 1), TIMES,
                new double[]{0.0, 1.0}));
        channels.add(AnimationChannel.linear(0, Property.OPACITY, TIMES, new double[]{0.0, 1.0}));
        final var sampler = new AnimationSampler(scene, new Animation(null, channels));
        final var pose = new ScenePose(scene);
        final var threadId = Thread.currentThread().threadId();
        sampleRepeatedly(sampler, WARM_UP, pose);

        final var before = threads.getThreadAllocatedBytes(threadId);
        sampleRepeatedly(sampler, ITERATIONS, pose);
        final var allocated = threads.getThreadAllocatedBytes(threadId) - before;

        assertTrue(allocated < ITERATIONS, () -> "allocated bytes: " + allocated);
    }

    /**
     * Two channels of different weights, each with its own times, write their weight and keep the others at rest.
     */
    @Test
    void sample_whenChannelsAnimateDifferentWeights_writesEachAndKeepsTheOthers() {
        final var scene = manyWeightsScene();
        final var sampler = new AnimationSampler(scene, new Animation(null, List.of(
                AnimationChannel.linear(AnimationTarget.ofMorphWeights(0, 0, 1),
                        new double[]{FIRST_TIME, LAST_TIME}, new double[]{0.0, 2.0}),
                AnimationChannel.linear(AnimationTarget.ofMorphWeights(0, HIGH_WEIGHT, 2),
                        new double[]{MIDDLE_TIME, AFTER}, new double[]{-1.0, 4.0, 1.0, 8.0}))));
        final var pose = new ScenePose(scene);
        final var weights = new float[MANY_TARGETS];
        final var expected = new float[MANY_TARGETS];
        Arrays.fill(expected, (float) MANY_REST_WEIGHT);
        expected[0] = 2.0f;
        expected[HIGH_WEIGHT] = 0.0f;
        expected[HIGH_WEIGHT + 1] = MIDDLE_HIGH_WEIGHT;

        sampler.sample(LAST_TIME, pose);
        pose.getMorphWeights(0, weights, 0);

        assertArrayEquals(expected, weights, TOLERANCE);
    }

    /**
     * A weight without a channel keeps the value that it has in the pose.
     */
    @Test
    void sample_whenWeightHasNoChannel_keepsItsValueInThePose() {
        final var scene = manyWeightsScene();
        final var sampler = new AnimationSampler(scene, animationOf(AnimationChannel.step(
                AnimationTarget.ofMorphWeights(0, 1, 1), TIMES, new double[]{CHANNEL_WEIGHT, CHANNEL_WEIGHT})));
        final var pose = new ScenePose(scene);
        final var changed = new double[MANY_TARGETS];
        Arrays.fill(changed, 2.0);
        pose.setMorphWeights(0, changed, 0);
        final var weights = new float[MANY_TARGETS];

        sampler.sample(MIDDLE_TIME, pose);
        pose.getMorphWeights(0, weights, 0);

        assertAll(
                () -> assertEquals(2.0f, weights[0], TOLERANCE),
                () -> assertEquals(CHANNEL_WEIGHT, weights[1], TOLERANCE),
                () -> assertEquals(2.0f, weights[2], TOLERANCE));
    }

    /**
     * A channel of some weights that are not in its node is rejected.
     */
    @Test
    void constructor_whenWeightsOfTheChannelAreNotInTheNode_throwsIllegalArgumentException() {
        final var scene = manyWeightsScene();
        final var animation = animationOf(AnimationChannel.step(
                AnimationTarget.ofMorphWeights(0, MANY_TARGETS, 1), TIMES, new double[TIMES.length]));

        assertThrows(IllegalArgumentException.class, () -> new AnimationSampler(scene, animation));
    }

    /**
     * Sampling some morph weights allocates no memory.
     */
    @Test
    void sample_whenSomeMorphWeightsAreSampledRepeatedly_allocatesNoMemory() {
        final var bean = ManagementFactory.getThreadMXBean();
        assumeTrue(bean instanceof ThreadMXBean);
        final var threads = (ThreadMXBean) bean;
        assumeTrue(threads.isThreadAllocatedMemorySupported() && threads.isThreadAllocatedMemoryEnabled());
        final var scene = manyWeightsScene();
        final var sampler = new AnimationSampler(scene, animationOf(AnimationChannel.linear(
                AnimationTarget.ofMorphWeights(0, HIGH_WEIGHT, 1), TIMES, new double[]{0.0, 1.0})));
        final var pose = new ScenePose(scene);
        final var value = new double[1];
        final var result = new float[MANY_TARGETS];
        final var threadId = Thread.currentThread().threadId();
        sampleWeights(sampler, WARM_UP, pose, value, result);

        final var before = threads.getThreadAllocatedBytes(threadId);
        sampleWeights(sampler, ITERATIONS, pose, value, result);
        final var allocated = threads.getThreadAllocatedBytes(threadId) - before;

        assertTrue(allocated < ITERATIONS, () -> "allocated bytes: " + allocated);
    }

    /**
     * Samples an animation at many times.
     *
     * @param sampler    the sampler.
     * @param iterations number of samples.
     * @param pose       the pose.
     */
    private static void sampleRepeatedly(final AnimationSampler sampler, final int iterations, final ScenePose pose) {
        for (var i = 0; i < iterations; i++) {
            sampler.sample((i % TIME_STEPS) * TIME_STEP, pose);
        }
    }

    /**
     * Creates a scene with one node whose rest transform is a list of operations.
     *
     * @param operations the operations.
     * @return the scene.
     */
    private static Scene operationScene(final TransformOperation... operations) {
        return singleNodeScene(NodeTransform.ofOperations(List.of(operations)));
    }

    /**
     * Creates a channel of two keyframes of some values of an operation, taken from those of the translations.
     *
     * @param target        what the channel animates.
     * @param interpolation interpolation.
     * @param first         first component of the translations that is used.
     * @param count         number of components that are used.
     * @return the channel.
     */
    private static AnimationChannel operationChannel(final AnimationTarget target, final Interpolation interpolation,
                                                     final int first, final int count) {
        final var values = components(TRANSLATIONS, first, count);
        final var in = components(IN_TANGENTS, first, count);
        final var out = components(OUT_TANGENTS, first, count);
        return switch (interpolation) {
            case STEP -> AnimationChannel.step(target, TIMES, values);
            case LINEAR -> AnimationChannel.linear(target, TIMES, values);
            case CUBICSPLINE -> AnimationChannel.cubicSpline(target, TIMES, values, in, out);
            case HERMITE -> AnimationChannel.hermite(target, TIMES, values, in, out);
            case BEZIER -> AnimationChannel.bezier(target, TIMES, values, START_CONTROL_TIMES,
                    components(START_CONTROL, first, count), END_CONTROL_TIMES,
                    components(END_CONTROL, first, count));
        };
    }

    /**
     * Creates a channel of a whole matrix, whose translation is that of the translation channels.
     *
     * @param interpolation interpolation.
     * @return the channel.
     */
    private static AnimationChannel matrixChannel(final Interpolation interpolation) {
        final var target = AnimationTarget.ofOperation(0, 0, 0, LENGTH);
        final var identity = identityMatrix();
        final var zeros = new double[LENGTH];
        final var values = matrices(identity, TRANSLATIONS);
        final var in = matrices(zeros, IN_TANGENTS);
        final var out = matrices(zeros, OUT_TANGENTS);
        return switch (interpolation) {
            case STEP -> AnimationChannel.step(target, TIMES, values);
            case LINEAR -> AnimationChannel.linear(target, TIMES, values);
            case CUBICSPLINE -> AnimationChannel.cubicSpline(target, TIMES, values, in, out);
            case HERMITE -> AnimationChannel.hermite(target, TIMES, values, in, out);
            case BEZIER -> AnimationChannel.bezier(target, TIMES, values, START_CONTROL_TIMES,
                    matrices(identity, START_CONTROL), END_CONTROL_TIMES, matrices(identity, END_CONTROL));
        };
    }

    /**
     * Copies a matrix for each vector and writes the vector as its translation.
     *
     * @param base    values of each matrix outside its translation.
     * @param vectors translations, three values each.
     * @return the matrices.
     */
    private static double[] matrices(final double[] base, final double[] vectors) {
        final var count = vectors.length / VECTOR_LENGTH;
        final var result = new double[count * LENGTH];
        for (var i = 0; i < count; i++) {
            System.arraycopy(base, 0, result, i * LENGTH, LENGTH);
            System.arraycopy(vectors, i * VECTOR_LENGTH, result, i * LENGTH + MATRIX_TRANSLATION, VECTOR_LENGTH);
        }
        return result;
    }

    /**
     * Takes some components of each vector.
     *
     * @param vectors vectors of three values.
     * @param first   first component.
     * @param count   number of components.
     * @return the components.
     */
    private static double[] components(final double[] vectors, final int first, final int count) {
        final var vectorCount = vectors.length / VECTOR_LENGTH;
        final var result = new double[vectorCount * count];
        for (var i = 0; i < vectorCount; i++) {
            System.arraycopy(vectors, i * VECTOR_LENGTH + first, result, i * count, count);
        }
        return result;
    }

    /**
     * Gets the translation of the last keyframe.
     *
     * @return the translation.
     */
    private static double[] lastTranslation() {
        return Arrays.copyOfRange(TRANSLATIONS, VECTOR_LENGTH, TRANSLATIONS.length);
    }

    /**
     * Creates an identity matrix.
     *
     * @return the 16 values in column-major order.
     */
    private static double[] identityMatrix() {
        final var result = new double[LENGTH];
        NodeTransform.IDENTITY.getMatrix(result, 0);
        return result;
    }

    /**
     * Writes by hand the matrix of a translation.
     *
     * @param translation the translation.
     * @return the 16 values in column-major order.
     */
    private static float[] translationMatrix(final double... translation) {
        return matrix(translation, 0.0, new double[]{1.0, 1.0, 1.0});
    }

    /**
     * Writes by hand the matrix of a rotation around the z axis.
     *
     * @param angle angle in radians.
     * @return the 16 values in column-major order.
     */
    private static float[] rotationMatrix(final double angle) {
        return matrix(NO_TRANSLATION, angle, new double[]{1.0, 1.0, 1.0});
    }

    /**
     * Creates an operation of a type with the values of the first or the last keyframe.
     *
     * @param type type of the operation.
     * @param last whether the values are those of the last keyframe.
     * @return the operation.
     */
    private static TransformOperation typedOperation(final TransformOperation.Type type, final boolean last) {
        return switch (type) {
            case TRANSLATION -> last ? TransformOperation.translation(null, TYPED_TRANSLATION[0], TYPED_TRANSLATION[1],
                    TYPED_TRANSLATION[2])
                    : TransformOperation.translation(null, 0.0, 0.0, 0.0);
            case AXIS_ROTATION -> TransformOperation.axisRotation(null, 0.0, 0.0, 1.0, last ? HALF_TURN / 2.0 : 0.0);
            case QUATERNION_ROTATION -> last
                    ? TransformOperation.quaternionRotation(null, HALF_SQRT_2, 0.0, 0.0, HALF_SQRT_2)
                    : TransformOperation.quaternionRotation(null, 1.0, 0.0, 0.0, 0.0);
            case SCALE -> last ? TransformOperation.scale(null, TYPED_SCALE[0], TYPED_SCALE[1], TYPED_SCALE[2])
                    : TransformOperation.scale(null, 1.0, 1.0, 1.0);
            case MATRIX -> TransformOperation.matrix(null,
                    last ? matrices(identityMatrix(), TYPED_TRANSLATION) : identityMatrix());
            case SKEW -> TransformOperation.skew(null, last ? HALF_TURN / 2.0 : 0.0, new double[]{0.0, 1.0, 0.0},
                    new double[]{1.0, 0.0, 0.0});
            case LOOK_AT -> TransformOperation.lookAt(null,
                    new double[]{last ? LOOK_AT_DISTANCE + LOOK_AT_DISTANCE / 2.0 : LOOK_AT_DISTANCE / 2.0, 0.0,
                        0.0}, NO_TRANSLATION, new double[]{0.0, 1.0, 0.0});
        };
    }

    /**
     * Writes by hand the matrix of {@link #typedOperation(TransformOperation.Type, boolean)} in the middle of its two
     * keyframes.
     *
     * @param type type of the operation.
     * @return the 16 values in column-major order.
     */
    private static float[] middleMatrix(final TransformOperation.Type type) {
        return switch (type) {
            case TRANSLATION, MATRIX -> translationMatrix(MIDDLE_TRANSLATION);
            case AXIS_ROTATION, QUATERNION_ROTATION -> rotationMatrix(HALF_TURN / 4.0);
            case SCALE -> matrix(NO_TRANSLATION, 0.0, MIDDLE_SCALE);
            // the tangent of an eighth of a turn is 1
            case SKEW -> new float[]{
                    1.0f, 0.0f, 0.0f, 0.0f,
                    1.0f, 1.0f, 0.0f, 0.0f,
                    0.0f, 0.0f, 1.0f, 0.0f,
                    0.0f, 0.0f, 0.0f, 1.0f};
            // a camera on the x axis that looks at the origin
            case LOOK_AT -> new float[]{
                    0.0f, 0.0f, -1.0f, 0.0f,
                    0.0f, 1.0f, 0.0f, 0.0f,
                    1.0f, 0.0f, 0.0f, 0.0f,
                    LOOK_AT_DISTANCE, 0.0f, 0.0f, 1.0f};
        };
    }

    /**
     * Checks the local matrix of the first node at a time.
     *
     * @param sampler  the sampler.
     * @param pose     the pose.
     * @param time     time to sample.
     * @param expected expected matrix.
     */
    private static void assertLocal(final AnimationSampler sampler, final ScenePose pose, final double time,
                                    final float[] expected) {
        sampler.sample(time, pose);

        assertArrayEquals(expected, local(pose, 0), TOLERANCE);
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
     * Samples every property repeatedly, evaluating channels and reading what they change.
     *
     * @param sampler    the sampler.
     * @param iterations number of times.
     * @param pose       the pose.
     * @param value      result of a channel.
     * @param result     result of the matrices and colours.
     */
    private static void sampleContents(final AnimationSampler sampler, final int iterations, final ScenePose pose,
                                       final double[] value, final float[] result) {
        final var channels = sampler.getAnimation().getChannels().size();
        for (var i = 0; i < iterations; i++) {
            final var time = (i % TIME_STEPS) * TIME_STEP;
            sampler.sample(time, pose);
            sampler.sampleChannel(i % channels, time, value, 0);
            pose.isGlobalVisible(0);
            pose.getMaterialColor(0, Property.BASE_COLOR, result, 0);
            pose.getProjectionMatrix(PERSPECTIVE_CAMERA, result, 0);
            pose.getViewMatrix(0, result, 0);
        }
    }

    /**
     * Samples every property at many times and collects what they change.
     *
     * @param scene     the scene.
     * @param animation the animation.
     * @return visibility, base colour and projections at all the times.
     */
    private static float[] sampleManyContents(final Scene scene, final Animation animation) {
        final var sampler = new AnimationSampler(scene, animation);
        final var pose = new ScenePose(scene);
        // visibility, base colour and a matrix for each camera
        final var length = 1 + QUATERNION_LENGTH + 2 * LENGTH;
        final var result = new float[SAMPLES_PER_THREAD * length];
        for (var i = 0; i < SAMPLES_PER_THREAD; i++) {
            sampler.sample((i % TIME_STEPS) * TIME_STEP, pose);
            final var position = i * length;
            result[position] = pose.isGlobalVisible(0) ? 1.0f : 0.0f;
            pose.getMaterialColor(0, Property.BASE_COLOR, result, position + 1);
            pose.getProjectionMatrix(PERSPECTIVE_CAMERA, result, position + 1 + QUATERNION_LENGTH);
            pose.getProjectionMatrix(ORTHOGRAPHIC_CAMERA, result, position + 1 + QUATERNION_LENGTH + LENGTH);
        }
        return result;
    }

    /**
     * Creates a scene with one node, one material, a perspective camera and an orthographic one.
     *
     * @param transform rest transform of the node.
     * @return the scene.
     */
    private static Scene contentScene(final NodeTransform transform) {
        final var builder = new Scene.Builder();
        builder.addNode("node", Scene.NO_PARENT, transform);
        builder.addMaterial(new Material());
        builder.addCamera(SceneCamera.perspective(null, FIELD_OF_VIEW, ASPECT_RATIO, NEAR, FAR));
        builder.addCamera(SceneCamera.orthographic(null, HALF_SIZE, HALF_SIZE, NEAR, FAR));
        return builder.build();
    }

    /**
     * Creates an animation of every property of the contents of {@link #contentScene(NodeTransform)}.
     *
     * @return the animation.
     */
    private static Animation contentAnimation() {
        final var channels = new ArrayList<>(allProperties(0, Interpolation.LINEAR));
        channels.add(visibilityChannel());
        for (final var property : Property.values()) {
            switch (property.getTargetType()) {
                case MATERIAL -> channels.add(colorChannel(property));
                case CAMERA -> {
                    // the cameras of the content scene are not horizontal
                    if (property == Property.HORIZONTAL_FIELD_OF_VIEW) {
                        continue;
                    }
                    final var camera = property == Property.HALF_WIDTH || property == Property.HALF_HEIGHT
                            ? ORTHOGRAPHIC_CAMERA : PERSPECTIVE_CAMERA;
                    channels.add(AnimationChannel.linear(camera, property, TIMES,
                            new double[]{FIRST_PARAMETER, LAST_PARAMETER}));
                }
                case NODE -> {
                    // node channels have been added already
                }
            }
        }
        return new Animation(null, channels);
    }

    /**
     * Creates a channel that shows the first node and hides it at the last keyframe.
     *
     * @return the channel.
     */
    private static AnimationChannel visibilityChannel() {
        return AnimationChannel.step(0, Property.VISIBILITY, TIMES, new double[]{1.0, 0.0});
    }

    /**
     * Creates a linear channel of a colour of the first material.
     *
     * @param property a colour property.
     * @return the channel.
     */
    private static AnimationChannel colorChannel(final Property property) {
        final var count = property.getComponentCount();
        final var values = Arrays.copyOf(FIRST_COLOR, 2 * count);
        System.arraycopy(LAST_COLOR, 0, values, count, count);
        return AnimationChannel.linear(0, property, TIMES, values);
    }

    /**
     * Checks the visibility of the first node at a time.
     *
     * @param sampler the sampler.
     * @param pose    the pose.
     * @param time    time to sample.
     * @param visible expected visibility.
     */
    private static void assertVisibility(final AnimationSampler sampler, final ScenePose pose, final double time,
                                         final boolean visible) {
        sampler.sample(time, pose);

        assertEquals(visible, pose.isLocalVisible(0));
    }

    /**
     * Checks a colour of the first material at a time.
     *
     * @param sampler  the sampler.
     * @param pose     the pose.
     * @param property a colour property.
     * @param time     time to sample.
     * @param fraction expected fraction of the way from the first colour to the last one.
     */
    private static void assertColor(final AnimationSampler sampler, final ScenePose pose, final Property property,
                                    final double time, final double fraction) {
        sampler.sample(time, pose);

        final var expected = new float[property.getComponentCount()];
        for (var i = 0; i < expected.length; i++) {
            expected[i] = (float) (FIRST_COLOR[i] + fraction * (LAST_COLOR[i] - FIRST_COLOR[i]));
        }
        final var color = new float[expected.length];
        assertTrue(pose.getMaterialColor(0, property, color, 0));
        assertArrayEquals(expected, color, TOLERANCE);
    }

    /**
     * Checks a parameter of a camera at a time.
     *
     * @param sampler  the sampler.
     * @param pose     the pose.
     * @param camera   index of the camera.
     * @param property a camera property.
     * @param time     time to sample.
     * @param fraction expected fraction of the way from the first value to the last one.
     */
    private static void assertParameter(final AnimationSampler sampler, final ScenePose pose, final int camera,
                                        final Property property, final double time, final double fraction) {
        sampler.sample(time, pose);

        assertEquals(FIRST_PARAMETER + fraction * (LAST_PARAMETER - FIRST_PARAMETER),
                pose.getCameraParameter(camera, property), TOLERANCE);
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
        return Stream.of(Property.TRANSLATION, Property.ROTATION, Property.SCALE)
                .map(property -> channel(node, property, interpolation)).toList();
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
            default -> throw new IllegalArgumentException("unsupported property: " + property);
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
            default -> throw new IllegalArgumentException("unsupported property: " + property);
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
            default -> throw new IllegalArgumentException("unsupported property: " + property);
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

    /**
     * Creates a scene with one node that has morph targets.
     *
     * @param transform rest transform of the node.
     * @return the scene.
     */
    private static Scene morphScene(final NodeTransform transform) {
        final var builder = new Scene.Builder();
        builder.addNode("node", Scene.NO_PARENT, transform);
        builder.setNodeMorphWeights(0, REST_WEIGHTS);
        return builder.build();
    }

    /**
     * Creates a channel of the morph weights of the first node, whose cubic forms have flat ends.
     *
     * @param interpolation interpolation.
     * @return the channel.
     */
    private static AnimationChannel weightsChannel(final Interpolation interpolation) {
        final var values = Arrays.copyOf(FIRST_WEIGHTS, TIMES.length * FIRST_WEIGHTS.length);
        System.arraycopy(LAST_WEIGHTS, 0, values, FIRST_WEIGHTS.length, LAST_WEIGHTS.length);
        final var zeros = new double[values.length];
        return switch (interpolation) {
            case STEP -> AnimationChannel.step(0, Property.MORPH_WEIGHTS, TIMES, values);
            case LINEAR -> AnimationChannel.linear(0, Property.MORPH_WEIGHTS, TIMES, values);
            case CUBICSPLINE -> AnimationChannel.cubicSpline(0, Property.MORPH_WEIGHTS, TIMES, values, zeros, zeros);
            case HERMITE -> AnimationChannel.hermite(0, Property.MORPH_WEIGHTS, TIMES, values, zeros, zeros);
            case BEZIER -> AnimationChannel.bezier(0, Property.MORPH_WEIGHTS, TIMES, values, START_CONTROL_TIMES,
                    FIRST_WEIGHTS, END_CONTROL_TIMES, LAST_WEIGHTS);
        };
    }

    /**
     * Gets the fraction of the way to the last weights at a quarter of the segment.
     *
     * @param interpolation interpolation.
     * @return the fraction.
     */
    private static double quarterWeight(final Interpolation interpolation) {
        return switch (interpolation) {
            case STEP -> 0.0;
            case LINEAR -> QUARTER_FRACTION;
            case CUBICSPLINE, HERMITE, BEZIER -> CUBIC_QUARTER_WEIGHT;
        };
    }

    /**
     * Gets the fraction of the way to the last weights at the middle of the segment.
     *
     * @param interpolation interpolation.
     * @return the fraction.
     */
    private static double middleWeight(final Interpolation interpolation) {
        return interpolation == Interpolation.STEP ? 0.0 : MIDDLE_FRACTION;
    }

    /**
     * Samples at a time and checks the morph weights of the first node.
     *
     * @param sampler  the sampler.
     * @param pose     the pose.
     * @param time     time to sample.
     * @param fraction expected fraction of the way from the first weights to the last ones.
     */
    private static void assertWeights(final AnimationSampler sampler, final ScenePose pose, final double time,
                                      final double fraction) {
        sampler.sample(time, pose);
        final var expected = new float[FIRST_WEIGHTS.length];
        for (var i = 0; i < expected.length; i++) {
            expected[i] = (float) (FIRST_WEIGHTS[i] + fraction * (LAST_WEIGHTS[i] - FIRST_WEIGHTS[i]));
        }
        final var actual = new float[FIRST_WEIGHTS.length];
        pose.getMorphWeights(0, actual, 0);
        assertArrayEquals(expected, actual, TOLERANCE);
    }

    /**
     * Samples morph weights repeatedly into a pose and into an array.
     *
     * @param sampler    the sampler.
     * @param iterations number of samples.
     * @param pose       the pose.
     * @param value      receives the values of the channel.
     * @param result     receives the weights of the pose.
     */
    private static void sampleWeights(final AnimationSampler sampler, final int iterations, final ScenePose pose,
                                      final double[] value, final float[] result) {
        for (var i = 0; i < iterations; i++) {
            final var time = (i % TIME_STEPS) * TIME_STEP;
            sampler.sample(time, pose);
            sampler.sampleChannel(0, time, value, 0);
            pose.getMorphWeights(0, result, 0);
        }
    }

    /**
     * Creates a scene with one node that has many morph targets.
     *
     * @return the scene.
     */
    private static Scene manyWeightsScene() {
        final var builder = new Scene.Builder();
        builder.addNode("morphed", Scene.NO_PARENT, NodeTransform.IDENTITY);
        final var weights = new double[MANY_TARGETS];
        Arrays.fill(weights, MANY_REST_WEIGHT);
        builder.setNodeMorphWeights(0, weights);
        return builder.build();
    }
}
