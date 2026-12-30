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

import com.irurueta.geometry.Quaternion;
import com.irurueta.geometry.Transform4x4;
import com.irurueta.geometry.io.Animation;
import com.irurueta.geometry.io.AnimationChannel;
import com.irurueta.geometry.io.AnimationSampler;
import com.irurueta.geometry.io.AnimationTarget;
import com.irurueta.geometry.io.GeometryFeature;
import com.irurueta.geometry.io.NodeTransform;
import com.irurueta.geometry.io.Scene;
import com.irurueta.geometry.io.ScenePose;
import com.irurueta.geometry.io.TransformOperation;
import com.irurueta.statistics.UniformRandomizer;
import java.util.EnumSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests of {@link GLTFNodeTrackConverter}.
 */
class GLTFNodeTrackConverterTest {

    /**
     * Number of values of a vector.
     */
    private static final int VECTOR = 3;

    /**
     * Position of the angle among the values of the axis rotation.
     */
    private static final int ANGLE = 3;

    /**
     * Height of the eye of the look-at.
     */
    private static final double EYE = 5.0;

    /**
     * Fewest keyframes of a whole turn.
     */
    private static final int TURN_KEYFRAMES = 9;

    /**
     * Angle of too many turns.
     */
    private static final double MANY_TURNS = 400.0 * Math.PI;

    /**
     * Keyframes of an interval that is divided in quarters.
     */
    private static final int QUARTER_KEYFRAMES = 5;

    /**
     * Angle of a constant rotation.
     */
    private static final double CONSTANT_ANGLE = 1.0;

    /**
     * Keyframes that a smooth function does not need.
     */
    private static final int MANY_KEYFRAMES = 100;

    /**
     * Value of a step channel after its jump.
     */
    private static final float STEP_VALUE = 5.0f;

    /**
     * Value of a cut channel at the end.
     */
    private static final float CUT_VALUE = 3.0f;

    /**
     * Seed of random times.
     */
    private static final long SEED = 11L;

    /**
     * Number of random times where tracks are compared with their source.
     */
    private static final int TIMES = 200;

    /**
     * Duration of the animations.
     */
    private static final double DURATION = 2.0;

    /**
     * Error that is accepted between matrices, a few times the tolerance of the converter.
     */
    private static final double ERROR = 2e-3;

    /**
     * Error of keyframes.
     */
    private static final double KEYFRAME_ERROR = 1e-5;

    /**
     * Times of the channels.
     */
    private static final double[] KEYS = {0.0, DURATION};

    /**
     * Position of the translation operation.
     */
    private static final int TRANSLATION = 0;

    /**
     * Position of the axis rotation operation.
     */
    private static final int ROTATION = 1;

    /**
     * Position of the quaternion operation.
     */
    private static final int QUATERNION_ROTATION = 2;

    /**
     * Position of the scale operation.
     */
    private static final int SCALE = 3;

    /**
     * Position of the matrix operation.
     */
    private static final int MATRIX = 4;

    /**
     * Position of the skew operation.
     */
    private static final int SKEW = 5;

    /**
     * Position of the look-at operation.
     */
    private static final int LOOK_AT = 6;

    /**
     * Operations of the node.
     */
    private static final List<TransformOperation> OPERATIONS = List.of(
            TransformOperation.translation("translate", 1.0, 2.0, 3.0),
            TransformOperation.axisRotation("rotate", 0.0, 0.0, 1.0, 0.0),
            TransformOperation.quaternionRotation("quaternion", 1.0, 0.0, 0.0, 0.0),
            TransformOperation.scale("scale", 1.0, 1.0, 1.0),
            TransformOperation.matrix("matrix", new double[]{1.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0,
                    0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 0.0, 1.0}),
            TransformOperation.skew("skew", 0.0, new double[]{0.0, 1.0, 0.0}, new double[]{1.0, 0.0, 0.0}),
            TransformOperation.lookAt("lookat", new double[]{0.0, 0.0, EYE}, new double[VECTOR],
                    new double[]{0.0, 1.0, 0.0}));

    /**
     * A linear translation gives only a translation track with its keyframes.
     */
    @Test
    void convert_whenTranslationIsAnimated_givesTranslationTrack() {
        final var lost = EnumSet.noneOf(GeometryFeature.class);

        final var tracks = check(lost, linear(TRANSLATION, 0, new double[]{0.0, 0.0, 0.0, 4.0, 5.0, 6.0}));

        assertNotNull(tracks.translation());
        assertNull(tracks.rotation());
        assertNull(tracks.scale());
        assertTrue(lost.isEmpty());
    }

    /**
     * A whole turn between two keyframes keeps its keyframes at most 45 degrees apart.
     */
    @Test
    void convert_whenRotationTurnsOnce_doesNotMissTheTurn() {
        final var lost = EnumSet.noneOf(GeometryFeature.class);

        final var tracks = check(lost, linear(ROTATION, ANGLE, new double[]{0.0, 2.0 * Math.PI}));

        assertTrue(tracks.rotation().getKeyframeCount() >= TURN_KEYFRAMES);
        assertNull(tracks.scale());
        assertTrue(lost.isEmpty());
    }

    /**
     * Turns that need more keyframes than the limit are reported.
     */
    @Test
    void convert_whenRotationTurnsTooMuch_reportsAnimations() {
        final var lost = EnumSet.noneOf(GeometryFeature.class);

        convert(lost, linear(ROTATION, ANGLE, new double[]{0.0, MANY_TURNS}));

        assertEquals(Set.of(GeometryFeature.ANIMATIONS), lost);
    }

    /**
     * An animated axis is resampled.
     */
    @Test
    void convert_whenAxisIsAnimated_followsIt() {
        final var lost = EnumSet.noneOf(GeometryFeature.class);

        check(lost, linear(ROTATION, 0, new double[]{0.0, 0.0, 1.0, 1.0, 1.0, 0.0, 1.0, 2.0}));

        assertTrue(lost.isEmpty());
    }

    /**
     * A quaternion that goes to its opposite turns once.
     */
    @Test
    void convert_whenQuaternionIsAnimated_followsIt() {
        final var lost = EnumSet.noneOf(GeometryFeature.class);

        final var tracks = check(lost, linear(QUATERNION_ROTATION, 0,
                new double[]{1.0, 0.0, 0.0, 0.0, -1.0, 0.1, 0.0, 0.0}));

        assertNotNull(tracks.rotation());
        assertTrue(lost.isEmpty());
    }

    /**
     * A quaternion that is zero at a keyframe does not fail.
     */
    @Test
    void convert_whenQuaternionIsZero_givesTracks() {
        final var tracks = convert(EnumSet.noneOf(GeometryFeature.class), linear(QUATERNION_ROTATION, 0,
                new double[]{0.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0}));

        assertNotNull(tracks.rotation());
    }

    /**
     * A scale that goes to 0 while the node rotates is followed.
     */
    @Test
    void convert_whenScaleGoesToZero_isExact() {
        final var lost = EnumSet.noneOf(GeometryFeature.class);

        final var tracks = check(lost, linear(ROTATION, ANGLE, new double[]{0.0, 1.0}),
                linear(SCALE, 0, new double[]{1.0, 1.0, 1.0, 0.0, 0.0, 0.0}));

        final var scale = tracks.scale().getValues();
        assertArrayEquals(new float[VECTOR], new float[]{scale[scale.length - VECTOR], scale[scale.length - 2],
                scale[scale.length - 1]});
        assertTrue(lost.isEmpty());
    }

    /**
     * A scale that starts at 0 takes the rotation of the following keyframes.
     */
    @Test
    void convert_whenScaleStartsAtZero_doesNotTurn() {
        final var lost = EnumSet.noneOf(GeometryFeature.class);

        final var tracks = check(lost, channel(ROTATION, ANGLE, new double[]{CONSTANT_ANGLE, CONSTANT_ANGLE}),
                linear(SCALE, 0, new double[]{0.0, 0.0, 0.0, 1.0, 1.0, 1.0}));

        // the rotation is constant: there is one keyframe per quarter of the only segment
        assertEquals(QUARTER_KEYFRAMES, tracks.rotation().getKeyframeCount());
        final var rotation = tracks.rotation().getValues();
        assertEquals(Math.sin(CONSTANT_ANGLE / 2.0), rotation[2], KEYFRAME_ERROR);
        assertTrue(lost.isEmpty());
    }

    /**
     * A scale that goes to 0 at one keyframe in the middle is followed.
     */
    @Test
    void convert_whenOneScaleCrossesZero_keepsRotation() {
        final var lost = EnumSet.noneOf(GeometryFeature.class);

        final var tracks = check(lost, linear(SCALE, 1, new double[]{1.0, -1.0}));

        assertNull(tracks.rotation());
        final var scale = tracks.scale().getValues();
        assertEquals(-1.0f, scale[scale.length - 2]);
        assertTrue(lost.isEmpty());
    }

    /**
     * A mirrored scale is followed.
     */
    @Test
    void convert_whenScaleIsMirrored_isExact() {
        final var lost = EnumSet.noneOf(GeometryFeature.class);

        check(lost, linear(SCALE, 0, new double[]{-1.0, 1.0, 1.0, -2.0, 1.0, 1.0}),
                linear(ROTATION, ANGLE, new double[]{0.0, 1.0}));

        assertTrue(lost.isEmpty());
    }

    /**
     * Shear is removed and reported.
     */
    @Test
    void convert_whenSkewIsAnimated_reportsAnimations() {
        final var lost = EnumSet.noneOf(GeometryFeature.class);

        final var tracks = convert(lost, linear(SKEW, 0, new double[]{0.0, 0.5}));

        assertEquals(Set.of(GeometryFeature.ANIMATIONS), lost);
        // closest transforms are reached without the largest number of keyframes
        assertTrue(tracks.scale() == null || tracks.scale().getKeyframeCount() < MANY_KEYFRAMES);
    }

    /**
     * An animated matrix is followed.
     */
    @Test
    void convert_whenMatrixIsAnimated_followsIt() {
        final var lost = EnumSet.noneOf(GeometryFeature.class);

        final var tracks = check(lost, linear(MATRIX, 12, new double[]{0.0, 3.0}));

        assertNotNull(tracks.translation());
        assertTrue(lost.isEmpty());
    }

    /**
     * A moving look-at is followed.
     */
    @Test
    void convert_whenLookAtIsAnimated_followsIt() {
        final var lost = EnumSet.noneOf(GeometryFeature.class);

        final var tracks = check(lost, linear(LOOK_AT, 0, new double[]{0.0, 0.0, 5.0, 4.0, 3.0, 1.0}));

        assertNotNull(tracks.rotation());
        assertTrue(lost.isEmpty());
    }

    /**
     * A step channel gives a jump.
     */
    @Test
    void convert_whenChannelIsStep_jumps() {
        final var tracks = convert(EnumSet.noneOf(GeometryFeature.class), AnimationChannel.step(
                AnimationTarget.ofOperation(0, TRANSLATION, 0, 1), new double[]{0.0, 1.0, DURATION},
                new double[]{0.0, STEP_VALUE, STEP_VALUE}));

        final var times = tracks.translation().getTimes();
        final var values = tracks.translation().getValues();
        for (var k = 0; k < times.length; k++) {
            assertEquals(times[k] < 1.0f ? 0.0f : STEP_VALUE, values[k * VECTOR]);
        }
        assertTrue(java.util.Arrays.binarySearch(times, Math.nextDown(1.0f)) >= 0);
    }

    /**
     * Channels are cut to the duration.
     */
    @Test
    void convert_whenKeyframesAreOutOfDuration_cutsThem() {
        final var tracks = convert(EnumSet.noneOf(GeometryFeature.class), AnimationChannel.linear(
                AnimationTarget.ofOperation(0, TRANSLATION, 0, 1), new double[]{-1.0, 3.0},
                new double[]{0.0, 4.0}));

        final var times = tracks.translation().getTimes();
        final var values = tracks.translation().getValues();
        assertEquals(0.0f, times[0]);
        assertEquals((float) DURATION, times[times.length - 1]);
        assertEquals(1.0f, values[0], KEYFRAME_ERROR);
        assertEquals(CUT_VALUE, values[values.length - VECTOR], KEYFRAME_ERROR);
    }

    /**
     * Several cubic channels match the sampler.
     */
    @Test
    void convert_whenSeveralChannels_matchesSamplerAtRandomTimes() {
        final var times = new double[]{0.0, 0.7, DURATION};
        check(EnumSet.noneOf(GeometryFeature.class),
                AnimationChannel.cubicSpline(AnimationTarget.ofOperation(0, TRANSLATION, 0, 1), times,
                        new double[]{0.0, 3.0, -1.0}, new double[]{0.0, 1.0, 0.0},
                        new double[]{2.0, -1.0, 0.0}),
                AnimationChannel.linear(AnimationTarget.ofOperation(0, ROTATION, ANGLE, 1), times,
                        new double[]{0.0, 4.0, 1.0}),
                AnimationChannel.linear(AnimationTarget.ofOperation(0, SCALE, 0, VECTOR), times,
                        new double[]{1.0, 1.0, 1.0, 2.0, 2.0, 2.0, 1.0, 1.0, 1.0}));
    }

    /**
     * Channels that do not change anything give no tracks, and channels of other nodes are ignored.
     */
    @Test
    void convert_whenValuesAreTheRestOnes_givesNoTracks() {
        final var lost = EnumSet.noneOf(GeometryFeature.class);
        final var tracks = convert(lost, channel(TRANSLATION, 0, new double[]{1.0, 1.0}),
                channel(ROTATION, ANGLE, new double[]{0.0, 0.0}),
                AnimationChannel.linear(1, AnimationChannel.Property.TRANSLATION, KEYS,
                        new double[VECTOR * KEYS.length]));

        assertNull(tracks.translation());
        assertNull(tracks.rotation());
        assertNull(tracks.scale());
        assertTrue(lost.isEmpty());
    }

    /**
     * Values that do not fit in a float are rejected.
     */
    @Test
    void convert_whenValueDoesNotFitInFloat_throwsIllegalArgumentException() {
        final var lost = EnumSet.noneOf(GeometryFeature.class);
        final var channel = channel(TRANSLATION, 0, new double[]{0.0, 1e300});

        assertThrows(IllegalArgumentException.class, () -> convert(lost, channel));
    }

    /**
     * Arguments must be valid.
     */
    @Test
    void convert_whenArgumentsAreNotValid_throwsIllegalArgumentException() {
        final var converter = new GLTFNodeTrackConverter(scene());
        final var lost = EnumSet.noneOf(GeometryFeature.class);
        final var animation = new Animation(null, List.of(channel(TRANSLATION, 0, new double[]{0.0, 1.0})));

        assertThrows(IllegalArgumentException.class, () -> converter.convert(null, 0, DURATION, lost));
        assertThrows(IllegalArgumentException.class, () -> converter.convert(animation, 0, DURATION, null));
        assertThrows(IllegalArgumentException.class, () -> converter.convert(animation, 1, DURATION, lost));
        assertThrows(IllegalArgumentException.class, () -> converter.convert(animation, 0, Double.NaN, lost));
        assertThrows(IllegalArgumentException.class, () -> converter.convert(animation, 0, -1.0, lost));
    }

    /**
     * A scene is required.
     */
    @Test
    void constructor_whenSceneIsNull_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class, () -> new GLTFNodeTrackConverter(null));
    }

    /**
     * Creates a scene with a node of operations and another node.
     *
     * @return the scene.
     */
    private static Scene scene() {
        final var builder = new Scene.Builder();
        builder.addNode("operations", Scene.NO_PARENT, NodeTransform.ofOperations(OPERATIONS));
        builder.addNode("other", Scene.NO_PARENT, NodeTransform.IDENTITY);
        return builder.build();
    }

    /**
     * Creates a linear channel of values of an operation between the limits of the animation.
     *
     * @param operation position of the operation.
     * @param first     first value of the operation that is animated.
     * @param values    values of both keyframes.
     * @return the channel.
     */
    private static AnimationChannel linear(final int operation, final int first, final double[] values) {
        return AnimationChannel.linear(AnimationTarget.ofOperation(0, operation, first, values.length / KEYS.length),
                KEYS, values);
    }

    /**
     * Creates a linear channel of one value of an operation.
     *
     * @param operation position of the operation.
     * @param first     value of the operation that is animated.
     * @param values    values of both keyframes.
     * @return the channel.
     */
    private static AnimationChannel channel(final int operation, final int first, final double[] values) {
        return linear(operation, first, values);
    }

    /**
     * Converts the channels of the node of operations.
     *
     * @param lost     set of losses.
     * @param channels channels.
     * @return the tracks.
     */
    private static GLTFNodeTrackConverter.Tracks convert(final Set<GeometryFeature> lost,
                                                         final AnimationChannel... channels) {
        return new GLTFNodeTrackConverter(scene())
                .convert(new Animation(null, List.of(channels)), 0, DURATION, lost);
    }

    /**
     * Converts channels and compares the composed tracks with the sampler at random times.
     *
     * @param lost     set of losses.
     * @param channels channels.
     * @return the tracks.
     */
    private static GLTFNodeTrackConverter.Tracks check(final Set<GeometryFeature> lost,
                                                       final AnimationChannel... channels) {
        final var tracks = convert(lost, channels);
        final var scene = scene();
        final var sampler = new AnimationSampler(scene, new Animation(null, List.of(channels)));
        final var pose = new ScenePose(scene);
        final var rest = GLTFTransforms.rest(scene.getNode(0).getLocalTransform());
        final var randomizer = new UniformRandomizer(new Random(SEED));
        final var expected = new float[Transform4x4.MATRIX_LENGTH];
        final var actual = new double[Transform4x4.MATRIX_LENGTH];
        for (var i = 0; i < TIMES; i++) {
            final var time = randomizer.nextDouble(0.0, DURATION);
            sampler.sample(time, pose);
            pose.getLocalMatrix(0, expected, 0);
            Transform4x4.compose(value(tracks.translation(), time, rest.getTranslation()), 0,
                    value(tracks.rotation(), time, rest.getRotation()), 0,
                    value(tracks.scale(), time, rest.getScale()), 0, actual, 0);
            for (var j = 0; j < actual.length; j++) {
                assertEquals(expected[j], actual[j], ERROR, "time " + time + " value " + j);
            }
        }
        return tracks;
    }

    /**
     * Evaluates a linear track as a glTF viewer does.
     *
     * @param track track, or null.
     * @param time  time.
     * @param rest  value without track, with rotations (a, b, c, d).
     * @return the value, with rotations (a, b, c, d).
     */
    private static double[] value(final GLTFTrack track, final double time, final double[] rest) {
        if (track == null) {
            return rest;
        }
        final var times = track.getTimes();
        final var values = track.getValues();
        var k = 0;
        while (k < times.length - 2 && times[k + 1] <= time) {
            k++;
        }
        final var next = Math.min(k + 1, times.length - 1);
        final var fraction = next == k ? 0.0
                : Math.clamp((time - times[k]) / (times[next] - times[k]), 0.0, 1.0);
        final var from = keyframe(values, k, rest.length, track.isRotation());
        final var to = keyframe(values, next, rest.length, track.isRotation());
        final var result = new double[rest.length];
        if (track.isRotation()) {
            Quaternion.slerp(from, 0, to, 0, fraction, result, 0);
        } else {
            for (var i = 0; i < result.length; i++) {
                result[i] = from[i] + (to[i] - from[i]) * fraction;
            }
        }
        return result;
    }

    /**
     * Gets a keyframe of a track, moving the scalar part of quaternions to the front.
     *
     * @param values     values of the track.
     * @param keyframe   position of the keyframe.
     * @param components number of values.
     * @param rotation   whether they are quaternions.
     * @return the values.
     */
    private static double[] keyframe(final float[] values, final int keyframe, final int components,
                                     final boolean rotation) {
        final var result = new double[components];
        for (var i = 0; i < components; i++) {
            result[i] = values[keyframe * components + (rotation ? (i + components - 1) % components : i)];
        }
        return result;
    }
}
