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
package com.irurueta.geometry.io.internal.collada;

import com.irurueta.geometry.io.Animation;
import com.irurueta.geometry.io.AnimationChannel;
import com.irurueta.geometry.io.AnimationSampler;
import com.irurueta.geometry.io.AnimationTarget;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.Scene;
import com.irurueta.geometry.io.ScenePose;
import com.irurueta.geometry.io.internal.core.XmlReaders;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link COLLADAAnimationBuilder}.
 */
class COLLADAAnimationBuilderTest {

    /**
     * Memory limit of the stager.
     */
    private static final long BUFFERED_INTS = 65_536L;

    /**
     * Tolerance used to compare doubles.
     */
    private static final double TOLERANCE = 1e-6;

    /**
     * Radians in a degree.
     */
    private static final double RADIANS = Math.PI / 180.0;

    /**
     * Times of most animations.
     */
    private static final double[] TIMES = {0.0, 1.0};

    /**
     * Number of copies of an instanced node whose keyframes would be too large if they were not shared.
     */
    private static final int MANY_COPIES = 600;

    /**
     * Number of keyframes of a long animation.
     */
    private static final int MANY_KEYFRAMES = 1000;

    /**
     * Number of clips of a long animation whose keyframes are too large.
     */
    private static final int MANY_CLIPS = 700;

    /**
     * Small limit of channels.
     */
    private static final int LIMIT = 2;

    /**
     * Position of the third value.
     */
    private static final int Z_POSITION = 2;

    /**
     * Position of the angle of a rotation, or of the alpha of a color.
     */
    private static final int ANGLE_POSITION = 3;

    /**
     * Number of values of a vector.
     */
    private static final int VECTOR = 3;

    /**
     * Number of values of a rotation or of a color with alpha.
     */
    private static final int ROTATION_VALUES = 4;

    /**
     * Number of values of a matrix.
     */
    private static final int MATRIX_VALUES = 16;

    /**
     * Number of values of a skew.
     */
    private static final int SKEW_VALUES = 7;

    /**
     * Position of the matrix among the operations.
     */
    private static final int MATRIX = 4;

    /**
     * Position of the skew among the operations.
     */
    private static final int SKEW = 5;

    /**
     * Position of the look-at among the operations.
     */
    private static final int LOOK_AT = 6;

    /**
     * Position of the translation along X of a matrix.
     */
    private static final int TRANSLATION_X = 12;

    /**
     * Position of row 2 of column 1 of a matrix.
     */
    private static final int ROW_TWO_OF_COLUMN_ONE = 6;

    /**
     * Position of the scale among the operations.
     */
    private static final int SCALE = 3;

    /**
     * Value of a quarter.
     */
    private static final double QUARTER = 0.25;

    /**
     * Value of a half.
     */
    private static final double HALF = 0.5;

    /**
     * Duration of the second clip.
     */
    private static final double SHORT_CLIP = 1.5;

    /**
     * Duration of the animation of what no clip uses.
     */
    private static final double LONG_CLIP = 3.0;

    /**
     * Time of the last keyframe of a nested animation.
     */
    private static final double LAST_TIME = 4.0;

    /**
     * Opacity of an alpha of 0.8 with a transparency of 0.5.
     */
    private static final double OPAQUE_ALPHA = 0.4;

    /**
     * Opacity of a luminance of 0.5 with a transparency of 0.8.
     */
    private static final double LUMINANCE_AMOUNT = 0.6;

    /**
     * Opacity of a red of 0.5.
     */
    private static final double LUMINANCE_RED = 0.75;

    /**
     * Number of weights of a morph with many targets.
     */
    private static final int MANY_WEIGHTS = 40;

    /**
     * Position of a weight that does not fit in the bits of an int.
     */
    private static final int WEIGHT_32 = 32;

    /**
     * Position of the last of many weights.
     */
    private static final int LAST_WEIGHT = 39;

    /**
     * Matrix written by rows whose values are their positions.
     */
    private static final String ROWS = "0 1 2 3 4 5 6 7 8 9 10 11 12 13 14 15";

    /**
     * Nodes with every kind of operation.
     */
    private static final String NODE = "<node id='n'><translate sid='t'>0 0 0</translate>"
            + "<rotate sid='r'>0 0 1 0</rotate><rotate sid='null'>0 0 0 90</rotate><scale sid='s'>1 1 1</scale>"
            + "<matrix sid='m'>1 0 0 0 0 1 0 0 0 0 1 0 0 0 0 1</matrix><skew sid='k'>0 0 1 0 1 0 0</skew>"
            + "<lookat sid='l'>0 0 5 0 0 0 0 1 0</lookat></node>";

    /**
     * Verifies that the identifier of the weight source and that of its array animate all the weights of the node.
     *
     * @param target target of the channel.
     * @throws Exception if the animations cannot be built.
     */
    @ParameterizedTest
    @ValueSource(strings = {"mw", "mw-array"})
    void build_whenAllMorphWeightsAreAnimated_createsChannelOfAllOfThem(final String target) throws Exception {
        final var libraries = morph(2) + animation("a", target, TIMES, "0 0.25 0.5 1", 2);

        final var channel = channel(build(libraries, "", morphInstance()));

        assertAll(
                () -> assertEquals(AnimationTarget.ofMorphWeights(0, 0, 2), channel.getTarget()),
                () -> assertArrayEquals(new double[]{0.0, QUARTER}, firstValues(channel), TOLERANCE));
    }

    /**
     * Verifies that more than 32 weights can be animated, each one on its own and with its own times.
     *
     * @throws Exception if the animations cannot be built.
     */
    @Test
    void build_whenWeightsAboveThirtyTwoHaveDifferentTimes_createsOneChannelForEach() throws Exception {
        final var libraries = morph(MANY_WEIGHTS) + "<library_animations>"
                + element("a", "mw(0)", TIMES, "0 1", 1)
                + element("b", "mw(32)", new double[]{0.0, LONG_CLIP}, "0 0.5", 1)
                + element("c", "mw(39)", TIMES, "0 0.25", 1)
                + "</library_animations>";

        final var channels = build(libraries, "", morphInstance()).getAnimations().getFirst().getChannels();

        assertAll(
                () -> assertEquals(List.of(AnimationTarget.ofMorphWeights(0, 0, 1),
                                AnimationTarget.ofMorphWeights(0, WEIGHT_32, 1),
                                AnimationTarget.ofMorphWeights(0, LAST_WEIGHT, 1)),
                        channels.stream().map(AnimationChannel::getTarget).toList()),
                () -> assertArrayEquals(new double[]{0.0, LONG_CLIP}, channels.get(1).getTimes(), TOLERANCE));
    }

    /**
     * Verifies that a weight that is animated by two channels is rejected, whether they select it alone or with all
     * the others.
     *
     * @param first  target of the first channel.
     * @param second target of the second channel.
     * @param values number of values of the first channel.
     * @throws Exception if the document cannot be read.
     */
    @ParameterizedTest
    @CsvSource({"mw(39), mw(39), 1", "mw, mw(39), 40", "mw, mw(0), 40"})
    void build_whenMorphWeightIsRepeated_throwsGeometryDataException(final String first, final String second,
                                                                     final int values) throws Exception {
        final var libraries = morph(MANY_WEIGHTS) + "<library_animations>"
                + element("a", first, TIMES, "0 ".repeat(2 * values), values)
                + element("b", second, TIMES, "0 1", 1)
                + "</library_animations>";

        assertError("is animated by more than one channel", libraries, morphInstance());
    }

    /**
     * Verifies that a channel of all the weights after one of a single weight is rejected.
     *
     * @throws Exception if the document cannot be read.
     */
    @Test
    void build_whenAllMorphWeightsFollowOneOfThem_throwsGeometryDataException() throws Exception {
        final var libraries = morph(2) + "<library_animations>" + element("a", "mw(1)", TIMES, "0 1", 1)
                + element("b", "mw", TIMES, "0 0 1 1", 2) + "</library_animations>";

        assertError("is animated by more than one channel", libraries, morphInstance());
    }

    /**
     * Verifies that each node that instances a controller gets a channel, and that all of them share keyframes.
     *
     * @throws Exception if the animations cannot be built.
     */
    @Test
    void build_whenControllerIsInstancedTwice_createsChannelForEachNode() throws Exception {
        final var libraries = morph(2) + animation("a", "mw(1)", TIMES, "0 1", 1);

        final var channels = build(libraries, "", morphInstance() + morphInstance()).getAnimations().getFirst()
                .getChannels();

        assertAll(
                () -> assertEquals(List.of(AnimationTarget.ofMorphWeights(0, 1, 1),
                                AnimationTarget.ofMorphWeights(1, 1, 1)),
                        channels.stream().map(AnimationChannel::getTarget).toList()),
                () -> assertArrayEquals(channels.getFirst().getValues(), channels.getLast().getValues(), TOLERANCE));
    }

    /**
     * Verifies that a clip cuts the keyframes of a morph weight and shifts them to start at 0.
     *
     * @throws Exception if the animations cannot be built.
     */
    @Test
    void build_whenMorphWeightIsInAClip_cutsItsKeyframes() throws Exception {
        final var libraries = morph(2) + animation("a", "mw(0)",
                new double[]{0.0, 1.0, LAST_TIME, LAST_TIME + 1.0}, "0 0.25 0.5 1", 1)
                + "<library_animation_clips>" + clip("c", "start='1' end='4'", "a") + "</library_animation_clips>";

        final var animation = build(libraries, "", morphInstance()).getAnimations().getFirst();
        final var channel = animation.getChannels().getFirst();

        assertAll(
                () -> assertEquals("c", animation.getName()),
                () -> assertArrayEquals(new double[]{0.0, LONG_CLIP}, channel.getTimes(), TOLERANCE),
                () -> assertArrayEquals(new double[]{QUARTER}, firstValues(channel), TOLERANCE));
    }

    /**
     * Verifies that the weights of a controller that no node instances are not animated, whatever their keyframes.
     *
     * @throws Exception if the animations cannot be built.
     */
    @Test
    void build_whenMorphControllerIsNotInTheScene_skipsItsChannel() throws Exception {
        final var libraries = morph(2) + animation("a", "mw(0)", TIMES, "0 0 1 1", 2);

        assertTrue(build(libraries, "", NODE).getAnimations().isEmpty());
    }

    /**
     * Verifies that a morph weight counts against the limit of channels for each node that has it.
     *
     * @throws Exception if the document cannot be read.
     */
    @Test
    void build_whenMorphChannelsExceedTheLimit_throwsGeometryDataException() throws Exception {
        final var document = read(morph(2) + animation("a", "mw(0)", TIMES, "0 1", 1), "",
                morphInstance().repeat(LIMIT + 1));

        final var exception = assertThrows(GeometryDataException.class, () -> COLLADAAnimationBuilder.build(
                document.parser, document.model, document.hierarchy, LIMIT));

        assertTrue(exception.getMessage().contains("channels"), exception.getMessage());
    }

    /**
     * Verifies that each kind of operation gets a channel with the values converted.
     *
     * @param target   target of the channel.
     * @param outputs  values of each keyframe in the document.
     * @param operation position of the operation.
     * @param first    first animated value.
     * @param expected values of the first keyframe in the scene.
     * @throws Exception if the animations cannot be built.
     */
    @ParameterizedTest
    @MethodSource("operations")
    void build_whenOperationIsAnimated_createsConvertedChannel(
            final String target, final String outputs, final int operation, final int first,
            final double[] expected) throws Exception {
        final var scene = build(animation("a", "n/" + target, TIMES, outputs + " " + outputs, expected.length), "",
                NODE);

        final var channel = scene.getAnimations().getFirst().getChannels().getFirst();
        assertAll(
                () -> assertEquals(AnimationTarget.ofOperation(0, operation, first, expected.length),
                        channel.getTarget()),
                () -> assertArrayEquals(expected, firstValues(channel), TOLERANCE));
    }

    /**
     * Verifies that an angle of a rotation without axis is ignored, but that its axis is animated.
     *
     * @throws Exception if the animations cannot be built.
     */
    @Test
    void build_whenRotationHasNoAxis_ignoresOnlyItsAngle() throws Exception {
        final var libraries = "<library_animations>"
                + element("a", "n/null.ANGLE", TIMES, "0 90", 1)
                + element("b", "n/null.X", TIMES, "0 1", 1)
                + "</library_animations>";

        final var channels = build(libraries, "", NODE).getAnimations().getFirst().getChannels();

        assertEquals(List.of(AnimationTarget.ofOperation(0, Z_POSITION, 0, 1)),
                channels.stream().map(AnimationChannel::getTarget).toList());
    }

    /**
     * Verifies that animating the axis of a rotation without axis rotates by the angle of the document.
     *
     * @throws Exception if the animations cannot be built.
     */
    @Test
    void build_whenAxisOfRotationWithoutAxisIsAnimated_rotatesByItsAngle() throws Exception {
        final var scene = build(animation("a", "n/r.X", TIMES, "0 1", 1), "",
                "<node id='n'><rotate sid='r'>0 0 0 90</rotate></node>");
        final var sampler = new AnimationSampler(scene, scene.getAnimations().getFirst());
        final var pose = new ScenePose(scene);
        final var start = new float[MATRIX_VALUES];
        final var end = new float[MATRIX_VALUES];

        sampler.sample(TIMES[0], pose);
        pose.getLocalMatrix(0, start, 0);
        sampler.sample(TIMES[1], pose);
        pose.getLocalMatrix(0, end, 0);

        assertAll(
                // the axis is still zero
                () -> assertArrayEquals(new float[]{1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1}, start,
                        (float) TOLERANCE),
                // a quarter turn around X
                () -> assertArrayEquals(new float[]{1, 0, 0, 0, 0, 0, 1, 0, 0, -1, 0, 0, 0, 0, 0, 1}, end,
                        (float) TOLERANCE));
    }

    /**
     * Verifies that an animation of a node gives one channel for each of its copies.
     *
     * @throws Exception if the animations cannot be built.
     */
    @Test
    void build_whenNodeIsInstanced_createsOneChannelPerCopy() throws Exception {
        final var scene = build(animation("a", "leaf/t.X", TIMES, "1 2", 1), leafLibrary(),
                "<node><instance_node url='#leaf'/></node><node><instance_node url='#leaf'/></node>");

        final var channels = scene.getAnimations().getFirst().getChannels();
        assertAll(
                () -> assertEquals(List.of(1, ANGLE_POSITION),
                        channels.stream().map(AnimationChannel::getTargetIndex).toList()),
                () -> assertArrayEquals(channels.getFirst().getValues(), channels.getLast().getValues()));
    }

    /**
     * Verifies that copies share their keyframes, so that they do not count against the size of keyframes.
     *
     * @throws Exception if the animations cannot be built.
     */
    @Test
    void build_whenManyCopiesShareKeyframes_succeeds() throws Exception {
        final var scene = build(animation("a", "leaf/t.X", longTimes(), longValues(), 1), leafLibrary(),
                "<node><instance_node url='#leaf'/></node>".repeat(MANY_COPIES));

        assertEquals(MANY_COPIES, scene.getAnimations().getFirst().getChannels().size());
    }

    /**
     * Verifies that each color is animated for each material of the effect, without the alpha.
     *
     * @throws Exception if the animations cannot be built.
     */
    @Test
    void build_whenColorsAreAnimated_createsChannelPerMaterialWithoutAlpha() throws Exception {
        final var libraries = "<library_animations>"
                + element("a", "fx/amb", TIMES, "1 2 3 4 1 2 3 4", 4)
                + element("b", "fx/dif", TIMES, "5 6 7 8 5 6 7 8", 4)
                + element("c", "fx/spec.G", TIMES, "9 9", 1)
                + element("d", "fx/emi(2)", TIMES, "9 9", 1)
                + element("e", "fx/amb.A", TIMES, "9 9", 1)
                + "</library_animations>";

        final var scene = build(libraries + materials(phong("A_ONE"), 2), "", instance(2));

        final var channels = scene.getAnimations().getFirst().getChannels();
        assertAll(
                () -> assertEquals(List.of(
                        color(AnimationChannel.Property.AMBIENT_COLOR, 0, 0, VECTOR),
                        color(AnimationChannel.Property.AMBIENT_COLOR, 1, 0, VECTOR),
                        color(AnimationChannel.Property.DIFFUSE_COLOR, 0, 0, VECTOR),
                        color(AnimationChannel.Property.DIFFUSE_COLOR, 1, 0, VECTOR),
                        color(AnimationChannel.Property.SPECULAR_COLOR, 0, 1, 1),
                        color(AnimationChannel.Property.SPECULAR_COLOR, 1, 1, 1),
                        color(AnimationChannel.Property.EMISSIVE_COLOR, 0, Z_POSITION, 1),
                        color(AnimationChannel.Property.EMISSIVE_COLOR, 1, Z_POSITION, 1)),
                        channels.stream().map(AnimationChannel::getTarget).toList()),
                () -> assertArrayEquals(new double[]{1.0, 2.0, 3.0}, firstValues(channels.getFirst()),
                        TOLERANCE));
    }

    /**
     * Verifies that a parameter used by several properties animates all of them.
     *
     * @throws Exception if the animations cannot be built.
     */
    @Test
    void build_whenParameterIsShared_animatesEveryProperty() throws Exception {
        final var effect = "<newparam sid='p'><float3>1 1 1</float3></newparam><technique sid='c'><phong>"
                + "<ambient><param ref='p'/></ambient><diffuse><param ref='p'/></diffuse></phong></technique>";

        final var scene = build(animation("a", "fx/p", TIMES, "1 2 3 4 5 6", VECTOR) + materials(effect, 1), "",
                instance(1));

        assertEquals(List.of(color(AnimationChannel.Property.AMBIENT_COLOR, 0, 0, VECTOR),
                        color(AnimationChannel.Property.DIFFUSE_COLOR, 0, 0, VECTOR)),
                scene.getAnimations().getFirst().getChannels().stream().map(AnimationChannel::getTarget).toList());
    }

    /**
     * Verifies the opacity that follows from the transparency and the transparent color in both modes.
     *
     * @param opaque   mode of the transparent color.
     * @param target   animated value.
     * @param value    value of the keyframes.
     * @param expected expected opacity.
     * @throws Exception if the animations cannot be built.
     */
    @ParameterizedTest
    @MethodSource("opacities")
    void build_whenOpacityIsAnimated_followsTheMaterial(
            final String opaque, final String target, final String value, final double expected) throws Exception {
        final var stride = value.split(" ").length;

        final var scene = build(animation("a", "fx/" + target, TIMES, value + " " + value, stride)
                + materials(phong(opaque), 1), "", instance(1));

        final var channel = scene.getAnimations().getFirst().getChannels().getFirst();
        assertAll(
                () -> assertEquals(AnimationTarget.of(AnimationChannel.Property.OPACITY, 0), channel.getTarget()),
                () -> assertEquals(expected, firstValues(channel)[0], TOLERANCE));
    }

    /**
     * Verifies that values of the transparent color that do not give the opacity are skipped.
     *
     * @param opaque mode of the transparent color.
     * @param target animated value.
     * @param value  value of the keyframes.
     * @throws Exception if the animations cannot be built.
     */
    @ParameterizedTest
    @MethodSource("uselessTransparent")
    void build_whenTransparentValueHasNoEffect_addsNoAnimation(
            final String opaque, final String target, final String value) throws Exception {
        final var scene = build(animation("a", "fx/" + target, TIMES, value + " " + value,
                value.split(" ").length) + materials(phong(opaque), 1), "", instance(1));

        assertTrue(scene.getAnimations().isEmpty());
    }

    /**
     * Verifies that the alpha defaults and the missing amounts of an effect are used.
     *
     * @throws Exception if the animations cannot be built.
     */
    @Test
    void build_whenEffectHasOnlyOneOfTransparencyAndTransparent_usesDefaultOfTheOther() throws Exception {
        final var onlyAmount = "<technique sid='c'><phong><transparency><float sid='amount'>1</float>"
                + "</transparency></phong></technique>";
        final var onlyColor = "<technique sid='c'><phong><transparent><color sid='tr'>0 0 0 1</color>"
                + "</transparent></phong></technique>";

        final var amount = build(animation("a", "fx/amount", TIMES, "0.25 0.25", 1) + materials(onlyAmount, 1),
                "", instance(1));
        final var color = build(animation("a", "fx/tr.A", TIMES, "0.5 0.5", 1) + materials(onlyColor, 1), "",
                instance(1));
        final var luminance = build(animation("a", "fx/amount", TIMES, "0.25 0.25", 1)
                + materials(onlyAmount.replace("<transparency>", "<transparent opaque='RGB_ZERO'><texture "
                + "texture='x'/></transparent><transparency>"), 1), "", instance(1));

        assertAll(
                () -> assertEquals(QUARTER, firstValues(channel(amount))[0], TOLERANCE),
                () -> assertEquals(HALF, firstValues(channel(color))[0], TOLERANCE),
                () -> assertEquals(1.0, firstValues(channel(luminance))[0], TOLERANCE));
    }

    /**
     * Verifies that animating both the transparency and the transparent color is rejected.
     *
     * @throws Exception if the document cannot be read.
     */
    @Test
    void build_whenTransparencyAndTransparentAreAnimated_throwsGeometryDataException() throws Exception {
        final var libraries = "<library_animations>"
                + element("a", "fx/amount", TIMES, "0 1", 1)
                + element("b", "fx/tr.A", TIMES, "0 1", 1)
                + "</library_animations>" + materials(phong("A_ONE"), 1);

        assertError("fx/tr.A", libraries, instance(1));
    }

    /**
     * Verifies that animating a whole transparent color with luminance is rejected.
     *
     * @throws Exception if the document cannot be read.
     */
    @Test
    void build_whenSeveralMembersOfLuminanceAreAnimated_throwsGeometryDataException() throws Exception {
        assertError("RGB_ZERO", animation("a", "fx/tr", TIMES, "1 1 1 1 1 1 1 1", ROTATION_VALUES)
                + materials(phong("RGB_ZERO"), 1), instance(1));
    }

    /**
     * Verifies that each parameter of a camera is animated.
     *
     * @param optics     optics of the camera.
     * @param target     animated value.
     * @param properties properties of the channels.
     * @param values     values of their first keyframes, when the value of the document is 30.
     * @throws Exception if the animations cannot be built.
     */
    @ParameterizedTest
    @MethodSource("cameras")
    void build_whenCameraIsAnimated_createsChannels(
            final String optics, final String target, final List<AnimationChannel.Property> properties,
            final double[] values) throws Exception {
        final var scene = build(animation("a", "cam/" + target, TIMES, "30 30", 1) + camera(optics), "",
                "<node><instance_camera url='#cam'/></node>");

        final var channels = scene.getAnimations().getFirst().getChannels();
        assertAll(
                () -> assertEquals(properties, channels.stream().map(AnimationChannel::getProperty).toList()),
                () -> assertArrayEquals(values,
                        channels.stream().mapToDouble(c -> c.getValues()[0]).toArray(), TOLERANCE));
    }

    /**
     * Verifies that values of a camera that cannot be represented are rejected.
     *
     * @param optics optics of the camera.
     * @param target animated value.
     * @throws Exception if the document cannot be read.
     */
    @ParameterizedTest
    @MethodSource("unrepresentableCameras")
    void build_whenCameraValueCannotBeRepresented_throwsGeometryDataException(
            final String optics, final String target) throws Exception {
        assertError("cannot be represented", animation("a", "cam/" + target, TIMES, "30 30", 1) + camera(optics),
                "<node><instance_camera url='#cam'/></node>");
    }

    /**
     * Verifies that a value that belongs to the other projection, which the camera does not use, is skipped.
     *
     * @param optics optics of the camera, whose value with SID {@code v} is animated.
     * @throws Exception if the animations cannot be built.
     */
    @ParameterizedTest
    @ValueSource(strings = {
        "<orthographic><xmag>2</xmag><xfov sid='v'>40</xfov><znear>1</znear><zfar>10</zfar></orthographic>",
        "<orthographic><xmag>2</xmag><yfov sid='v'>40</yfov><znear>1</znear><zfar>10</zfar></orthographic>",
        "<perspective><yfov>40</yfov><xmag sid='v'>2</xmag><znear>1</znear></perspective>",
        "<perspective><yfov>40</yfov><ymag sid='v'>2</ymag><znear>1</znear></perspective>"})
    void build_whenCameraValueBelongsToTheOtherProjection_skipsIt(final String optics) throws Exception {
        final var scene = build(animation("a", "cam/v", TIMES, "30 30", 1) + camera(optics), "",
                "<node><instance_camera url='#cam'/></node>");

        assertTrue(scene.getAnimations().isEmpty());
    }

    /**
     * Verifies that two clips give two animations that start at 0, and another one with what no clip uses.
     *
     * @throws Exception if the animations cannot be built.
     */
    @Test
    void build_whenThereAreClips_createsOneAnimationPerClipAndOneWithTheRest() throws Exception {
        final var times = new double[]{0.0, 1.0, 2.0, 3.0};
        final var libraries = "<library_animations>"
                + element("a", "n/t.X", times, "0 1 2 3", 1)
                + element("b", "n/t.Y", times, "0 1 2 3", 1)
                + "</library_animations><library_animation_clips>"
                + clip("first", "start='1' end='2'", "a")
                + clip("second", "start='1.5' end='3'", "a", "a")
                + "</library_animation_clips>";

        final var animations = build(libraries, "", NODE).getAnimations();

        assertAll(
                () -> assertEquals(VECTOR, animations.size()),
                () -> assertEquals("first", animations.getFirst().getName()),
                () -> assertEquals(1.0, animations.getFirst().getDuration()),
                () -> assertArrayEquals(new double[]{0.0, 1.0}, times(animations.getFirst()), TOLERANCE),
                () -> assertEquals(SHORT_CLIP, animations.get(1).getDuration()),
                () -> assertArrayEquals(new double[]{-0.5, 0.5, 1.5}, times(animations.get(1)), TOLERANCE),
                () -> assertEquals(1, animations.get(1).getChannels().size()),
                () -> assertEquals(LONG_CLIP, animations.getLast().getDuration()),
                () -> assertEquals(1, animations.getLast().getChannels().getFirst().getTarget()
                        .getFirstComponent()));
    }

    /**
     * Verifies that a clip without times starts at 0 and ends at the last keyframe, and that a clip of an animation
     * includes those that it contains.
     *
     * @throws Exception if the animations cannot be built.
     */
    @Test
    void build_whenClipOfParentHasNoTimes_includesNestedAnimationsUpToTheLastKeyframe() throws Exception {
        final var libraries = "<library_animations><animation id='p'><animation><animation id='c'>"
                + body("c", "n/t.X", new double[]{1.0, 4.0}, "1 4", 1)
                + "</animation></animation></animation></library_animations><library_animation_clips>"
                + clip("all", "", "p", "c") + "</library_animation_clips>";

        final var animations = build(libraries, "", NODE).getAnimations();

        assertAll(
                () -> assertEquals(1, animations.size()),
                () -> assertEquals(LAST_TIME, animations.getFirst().getDuration()),
                () -> assertEquals(1, animations.getFirst().getChannels().size()));
    }

    /**
     * Verifies that a clip that starts after all keyframes lasts nothing.
     *
     * @throws Exception if the animations cannot be built.
     */
    @Test
    void build_whenClipStartsAfterTheLastKeyframe_hasNoDuration() throws Exception {
        final var libraries = animation("a", "n/t.X", TIMES, "0 1", 1) + "<library_animation_clips>"
                + clip("late", "start='5'", "a") + "</library_animation_clips>";

        assertEquals(0.0, build(libraries, "", NODE).getAnimations().getFirst().getDuration());
    }

    /**
     * Verifies that the channels of an animation that no clip uses are kept when one of those it contains is used.
     *
     * @throws Exception if the animations cannot be built.
     */
    @Test
    void build_whenClipUsesOnlyNestedAnimation_leavesTheParentOut() throws Exception {
        final var libraries = "<library_animations><animation id='p'>" + body("p", "n/t.X", TIMES, "0 1", 1)
                + element("c", "n/t.Y", TIMES, "0 1", 1) + "<animation/></animation><animation id='q'>"
                + element("d", "n/t.Z", TIMES, "0 1", 1) + element("e", "n/s.X", TIMES, "0 1", 1)
                + "</animation></library_animations><library_animation_clips>" + clip("first", "", "c")
                + "</library_animation_clips>";

        final var animations = build(libraries, "", NODE).getAnimations();

        assertAll(
                () -> assertEquals(1, animations.getFirst().getChannels().size()),
                () -> assertEquals(VECTOR, animations.getLast().getChannels().size()));
    }

    /**
     * Verifies that without clips there is a single animation with all channels.
     *
     * @throws Exception if the animations cannot be built.
     */
    @Test
    void build_whenThereAreNoClips_createsOneAnimation() throws Exception {
        final var libraries = "<library_animations>"
                + element("a", "n/t.X", TIMES, "0 1", 1)
                + element("b", "n/t.Y", new double[]{0.0, 2.0}, "0 1", 1)
                + "</library_animations>";

        final var animations = build(libraries, "", NODE).getAnimations();

        assertAll(
                () -> assertEquals(1, animations.size()),
                () -> assertEquals(2.0, animations.getFirst().getDuration()),
                () -> assertEquals(2, animations.getFirst().getChannels().size()));
    }

    /**
     * Verifies that targets that are not part of the scene give no animation, even with clips, and that their samplers
     * are not checked.
     *
     * @param target target that is skipped.
     * @throws Exception if the animations cannot be built.
     */
    @ParameterizedTest
    @ValueSource(strings = {"missing/t", "n/missing", "other/t", "fx/amb", "cam/fov", "fx/gloss", "fx/shine"})
    void build_whenNoChannelIsSupported_createsNoAnimation(final String target) throws Exception {
        final var libraries = "<library_animations><animation id='a'><channel source='#none' target='" + target
                + "'/></animation><animation id='empty'/></library_animations><library_animation_clips>"
                + clip("c", "", "a", "empty") + "</library_animation_clips>"
                + materials(phong("A_ONE").replace("<phong>", "<phong><shininess><float sid='shine'>1</float>"
                + "</shininess>"), 1)
                + camera("<perspective><yfov sid='fov'>40</yfov><znear>1</znear></perspective>");

        assertTrue(build(libraries, "<node id='other'><translate sid='t'>0 0 0</translate></node>", NODE)
                .getAnimations().isEmpty());
    }

    /**
     * Verifies that shading properties whose value is not of the expected kind are skipped.
     *
     * @throws Exception if the animations cannot be built.
     */
    @Test
    void build_whenValueIsOfAnotherKind_skipsIt() throws Exception {
        final var effect = "<technique sid='c'><phong><ambient><float sid='amb'>1</float></ambient>"
                + "<transparency><color sid='amount'>1 1 1</color></transparency>"
                + "<transparent><float sid='tr'>1</float></transparent></phong></technique>";
        final var libraries = "<library_animations>"
                + element("a", "fx/amb", TIMES, "0 1", 1)
                + element("b", "fx/amount", TIMES, "0 0 0 1 1 1", VECTOR)
                + element("c", "fx/tr", TIMES, "0 1", 1)
                + "</library_animations>" + materials(effect, 1);

        assertTrue(build(libraries, "", instance(1)).getAnimations().isEmpty());
    }

    /**
     * Verifies that wrong documents are rejected with a message that says why.
     *
     * @param message   text that the message must contain.
     * @param libraries libraries.
     * @throws Exception if the document cannot be read.
     */
    @ParameterizedTest
    @MethodSource("errors")
    void build_whenAnimationIsWrong_throwsGeometryDataException(final String message, final String libraries)
            throws Exception {
        assertError(message, libraries, NODE);
    }

    /**
     * Verifies that clips that cut long keyframes too many times are rejected.
     *
     * @throws Exception if the document cannot be read.
     */
    @Test
    void build_whenClipsMultiplyKeyframes_throwsGeometryDataException() throws Exception {
        final var clips = IntStream.range(0, MANY_CLIPS)
                .mapToObj(i -> clip("c" + i, "start='-" + (i + 1) + "'", "a"))
                .collect(Collectors.joining());

        assertError("too large", animation("a", "n/t.X", longTimes(), longValues(), 1)
                + "<library_animation_clips>" + clips + "</library_animation_clips>", NODE);
    }

    /**
     * Verifies that the number of channels of all animations is limited.
     *
     * @throws Exception if the document cannot be read.
     */
    @Test
    void build_whenThereAreTooManyChannels_throwsGeometryDataException() throws Exception {
        final var libraries = animation("a", "n/t.X", TIMES, "0 1", 1) + "<library_animation_clips>"
                + clip("1", "", "a") + clip("2", "", "a") + clip("3", "", "a") + "</library_animation_clips>";
        final var document = read(libraries, "", NODE);

        final var exception = assertThrows(GeometryDataException.class, () -> COLLADAAnimationBuilder.build(
                document.parser, document.model, document.hierarchy, LIMIT));

        assertTrue(exception.getMessage().contains("channels"));
    }

    /**
     * Cases of operations.
     *
     * @return arguments.
     */
    private static Stream<Arguments> operations() {
        return Stream.of(
                Arguments.of("t", "1 2 3", 0, 0, new double[]{1.0, 2.0, 3.0}),
                Arguments.of("t.Z", "3", 0, Z_POSITION, new double[]{3.0}),
                Arguments.of("r", "0 1 0 90", 1, 0, new double[]{0.0, 1.0, 0.0, 90.0 * RADIANS}),
                Arguments.of("r.ANGLE", "180", 1, ANGLE_POSITION, new double[]{Math.PI}),
                Arguments.of("r.Y", "1", 1, 1, new double[]{1.0}),
                Arguments.of("null", "1 0 0 90", Z_POSITION, 0, new double[]{1.0, 0.0, 0.0, 90.0 * RADIANS}),
                Arguments.of("s(1)", "2", SCALE, 1, new double[]{2.0}),
                Arguments.of("m", ROWS, MATRIX, 0,
                        new double[]{0, 4, 8, 12, 1, 5, 9, 13, 2, 6, 10, 14, 3, 7, 11, 15}),
                Arguments.of("m(3)(0)", "7", MATRIX, TRANSLATION_X, new double[]{7.0}),
                Arguments.of("m(1)(2)", "7", MATRIX, ROW_TWO_OF_COLUMN_ONE, new double[]{7.0}),
                Arguments.of("k.ANGLE", "45", SKEW, 0, new double[]{45.0 * RADIANS}),
                Arguments.of("k", "90 0 1 0 1 0 0", SKEW, 0,
                        new double[]{90.0 * RADIANS, 0.0, 1.0, 0.0, 1.0, 0.0, 0.0}),
                Arguments.of("k(1)", "3", SKEW, 1, new double[]{3.0}),
                Arguments.of("l(0)", "3", LOOK_AT, 0, new double[]{3.0}));
    }

    /**
     * Cases of opacity, with transparent color {@code 0.5 0.5 0.5 0.5} and transparency 0.5.
     *
     * @return arguments.
     */
    private static Stream<Arguments> opacities() {
        return Stream.of(
                Arguments.of("A_ONE", "amount", "0.8", OPAQUE_ALPHA),
                Arguments.of("A_ONE", "tr.A", "0.8", OPAQUE_ALPHA),
                Arguments.of("A_ONE", "tr", "0 0 0 0.8", OPAQUE_ALPHA),
                Arguments.of("RGB_ZERO", "amount", "0.8", LUMINANCE_AMOUNT),
                Arguments.of("RGB_ZERO", "tr.R", "0.5", LUMINANCE_RED),
                Arguments.of("RGB_ZERO", "tr.G", "1", 1.0 - 0.5 * (0.212671 * 0.5 + 0.715160 + 0.072169 * 0.5)));
    }

    /**
     * Cases of values of the transparent color that are not used.
     *
     * @return arguments.
     */
    private static Stream<Arguments> uselessTransparent() {
        return Stream.of(
                Arguments.of("A_ONE", "tr.R", "1"),
                Arguments.of("RGB_ZERO", "tr.A", "1"));
    }

    /**
     * Cases of cameras.
     *
     * @return arguments.
     */
    private static Stream<Arguments> cameras() {
        final var vertical = "<perspective><yfov sid='y'>40</yfov><aspect_ratio sid='a'>2</aspect_ratio>"
                + "<znear sid='n'>1</znear><zfar sid='f'>100</zfar></perspective>";
        final var horizontal = "<perspective><xfov sid='x'>40</xfov><znear>1</znear></perspective>";
        final var widthOnly = "<orthographic><xmag sid='x'>2</xmag><aspect_ratio>2</aspect_ratio>"
                + "<znear>1</znear><zfar>10</zfar></orthographic>";
        final var heightOnly = "<orthographic><ymag sid='y'>2</ymag><aspect_ratio>2</aspect_ratio>"
                + "<znear>1</znear><zfar>10</zfar></orthographic>";
        final var both = "<orthographic><xmag sid='x'>2</xmag><ymag sid='y'>2</ymag><znear>1</znear>"
                + "<zfar>10</zfar></orthographic>";
        final var square = "<orthographic><xmag sid='x'>2</xmag><znear>1</znear><zfar>10</zfar></orthographic>";
        final var width = AnimationChannel.Property.HALF_WIDTH;
        final var height = AnimationChannel.Property.HALF_HEIGHT;
        final var thirty = new double[]{30.0};
        return Stream.of(
                Arguments.of(vertical, "y", List.of(AnimationChannel.Property.VERTICAL_FIELD_OF_VIEW),
                        new double[]{30.0 * RADIANS}),
                Arguments.of(vertical, "a", List.of(AnimationChannel.Property.ASPECT_RATIO), thirty),
                Arguments.of(vertical, "n", List.of(AnimationChannel.Property.NEAR), thirty),
                Arguments.of(vertical, "f", List.of(AnimationChannel.Property.FAR), thirty),
                Arguments.of(horizontal, "x", List.of(AnimationChannel.Property.HORIZONTAL_FIELD_OF_VIEW),
                        new double[]{30.0 * RADIANS}),
                Arguments.of(widthOnly, "x", List.of(width, height), new double[]{30.0, 15.0}),
                Arguments.of(heightOnly, "y", List.of(height, width), new double[]{30.0, 60.0}),
                Arguments.of(square, "x", List.of(width, height), new double[]{30.0, 30.0}),
                Arguments.of(both, "x", List.of(width), thirty),
                Arguments.of(both, "y", List.of(height), thirty));
    }

    /**
     * Cases of camera values that cannot be represented.
     *
     * @return arguments.
     */
    private static Stream<Arguments> unrepresentableCameras() {
        final var both = "<perspective><xfov sid='x'>40</xfov><yfov sid='y'>40</yfov>"
                + "<aspect_ratio sid='a'>1</aspect_ratio><znear>1</znear></perspective>";
        final var orthographic = "<orthographic><xmag>2</xmag><aspect_ratio sid='a'>1</aspect_ratio>"
                + "<znear>1</znear><zfar>10</zfar></orthographic>";
        return Stream.of(
                Arguments.of(both, "x"),
                Arguments.of(both, "y"),
                Arguments.of(both, "a"),
                Arguments.of(orthographic, "a"));
    }

    /**
     * Cases of wrong documents.
     *
     * @return arguments.
     */
    private static Stream<Arguments> errors() {
        final var valid = animation("a", "n/t.X", TIMES, "0 1", 1);
        return Stream.of(
                Arguments.of("n/t.X", "<library_animations>" + element("a", "n/t.X", TIMES, "0 1", 1)
                        + element("b", "n/t.X", TIMES, "0 1", 1) + "</library_animations>"),
                Arguments.of("needs 3 values", animation("a", "n/t", TIMES, "0 1", 1)),
                Arguments.of("sampler", "<library_animations><animation><channel source='#none' target='n/t'/>"
                        + "</animation></library_animations>"),
                Arguments.of("lower than start", valid + "<library_animation_clips>"
                        + clip("c", "start='2' end='1'", "a") + "</library_animation_clips>"),
                Arguments.of("not finite", valid + "<library_animation_clips>"
                        + clip("c", "start='-1e308' end='1e308'", "a") + "</library_animation_clips>"),
                Arguments.of("missing", valid + "<library_animation_clips>" + clip("c", "", "missing")
                        + "</library_animation_clips>"));
    }

    /**
     * Asserts that a document is rejected.
     *
     * @param message   text that the message must contain.
     * @param libraries libraries.
     * @param nodes     nodes of the visual scene.
     * @throws Exception if the document cannot be read.
     */
    private static void assertError(final String message, final String libraries, final String nodes)
            throws Exception {
        final var exception = assertThrows(GeometryDataException.class, () -> build(libraries, "", nodes));

        assertTrue(exception.getMessage().contains(message), exception.getMessage());
    }

    /**
     * Reads a document and builds its scene with animations.
     *
     * @param libraries libraries of animations, clips, effects, materials, geometries and cameras.
     * @param nodeLibrary content of the library of nodes.
     * @param nodes     nodes of the visual scene.
     * @return scene.
     * @throws IOException           if an I/O error occurs.
     * @throws XMLStreamException    if the XML is not valid.
     * @throws GeometryDataException if it cannot be built.
     */
    private static Scene build(final String libraries, final String nodeLibrary, final String nodes)
            throws IOException, XMLStreamException, GeometryDataException {
        final var document = read(libraries, nodeLibrary, nodes);
        COLLADAAnimationBuilder.build(document.parser, document.model, document.hierarchy);
        return document.hierarchy.getSceneBuilder().build();
    }

    /**
     * Reads a document and builds its hierarchy.
     *
     * @param libraries   libraries.
     * @param nodeLibrary content of the library of nodes.
     * @param nodes       nodes of the visual scene.
     * @return what has been read.
     * @throws IOException           if an I/O error occurs.
     * @throws XMLStreamException    if the XML is not valid.
     * @throws GeometryDataException if it is not valid.
     */
    private static Document read(final String libraries, final String nodeLibrary, final String nodes)
            throws IOException, XMLStreamException, GeometryDataException {
        final var bytes = ("<COLLADA xmlns='http://www.collada.org/2005/11/COLLADASchema' version='1.4.1'>"
                + libraries + "<library_nodes>" + nodeLibrary + "</library_nodes><library_visual_scenes>"
                + "<visual_scene id='vs'>" + nodes + "</visual_scene></library_visual_scenes>"
                + "<scene><instance_visual_scene url='#vs'/></scene></COLLADA>").getBytes(StandardCharsets.UTF_8);

        final var reader = new COLLADASceneReader(BUFFERED_INTS, true);
        try (var ignored = reader.read(new ByteArrayInputStream(bytes))) {
            final var model = reader.getModel();
            final var xml = XmlReaders.newReader(new ByteArrayInputStream(bytes));
            while (xml.next() != XMLStreamConstants.START_ELEMENT) {
                // move to the root
            }
            final var helpers = new COLLADAXml(xml);
            final var parser = new COLLADAAnimationParser(xml, helpers);
            while (helpers.nextChild()) {
                switch (xml.getLocalName()) {
                    case "library_animations" -> parser.readAnimations();
                    case "library_animation_clips" -> parser.readClips();
                    default -> helpers.skip();
                }
            }
            final var hierarchy = COLLADAHierarchy.build(model, new COLLADAMaterialBuilder(model));
            return new Document(parser, model, hierarchy);
        }
    }

    /**
     * Creates a library with one animation.
     *
     * @param id      identifier.
     * @param target  target of the channel.
     * @param times   times.
     * @param outputs values.
     * @param stride  values of each keyframe.
     * @return XML.
     */
    private static String animation(final String id, final String target, final double[] times,
                                    final String outputs, final int stride) {
        return "<library_animations>" + element(id, target, times, outputs, stride) + "</library_animations>";
    }

    /**
     * Creates an animation.
     *
     * @param id      identifier.
     * @param target  target of the channel.
     * @param times   times.
     * @param outputs values.
     * @param stride  values of each keyframe.
     * @return XML.
     */
    private static String element(final String id, final String target, final double[] times, final String outputs,
                                  final int stride) {
        return "<animation id='" + id + "'>" + body(id, target, times, outputs, stride) + "</animation>";
    }

    /**
     * Creates the content of an animation with a linear sampler.
     *
     * @param id      prefix of the identifiers.
     * @param target  target of the channel.
     * @param times   times.
     * @param outputs values.
     * @param stride  values of each keyframe.
     * @return XML.
     */
    private static String body(final String id, final String target, final double[] times, final String outputs,
                               final int stride) {
        final var input = IntStream.range(0, times.length)
                .mapToObj(i -> String.valueOf(times[i]))
                .collect(Collectors.joining(" "));
        return source(id + "-t", input, times.length, 1) + source(id + "-o", outputs, times.length, stride)
                + "<sampler id='" + id + "-s'><input semantic='INPUT' source='#" + id + "-t'/>"
                + "<input semantic='OUTPUT' source='#" + id + "-o'/></sampler>"
                + "<channel source='#" + id + "-s' target='" + target + "'/>";
    }

    /**
     * Creates a source of numbers.
     *
     * @param id      identifier.
     * @param content numbers.
     * @param count   number of elements.
     * @param stride  values of each element.
     * @return XML.
     */
    private static String source(final String id, final String content, final int count, final int stride) {
        return "<source id='" + id + "'><float_array>" + content + "</float_array><technique_common><accessor "
                + "count='" + count + "' stride='" + stride + "'>" + "<param type='float'/>".repeat(stride)
                + "</accessor></technique_common></source>";
    }

    /**
     * Creates a clip.
     *
     * @param name       name.
     * @param attributes attributes with its times.
     * @param animations identifiers of the animations.
     * @return XML.
     */
    private static String clip(final String name, final String attributes, final String... animations) {
        final var result = new StringBuilder("<animation_clip name='" + name + "' " + attributes + ">");
        for (final var animation : animations) {
            result.append("<instance_animation url='#").append(animation).append("'/>");
        }
        return result.append("</animation_clip>").toString();
    }

    /**
     * Creates a node of the library with a translation.
     *
     * @return XML.
     */
    private static String leafLibrary() {
        return "<node id='leaf'><translate sid='t'>0 0 0</translate></node>";
    }

    /**
     * Creates the times of a long animation.
     *
     * @return times.
     */
    private static double[] longTimes() {
        return IntStream.range(0, MANY_KEYFRAMES).asDoubleStream().toArray();
    }

    /**
     * Creates the values of a long animation.
     *
     * @return values.
     */
    private static String longValues() {
        return "1 ".repeat(MANY_KEYFRAMES);
    }

    /**
     * Creates the shading of a phong effect with every property that can be animated.
     *
     * @param opaque mode of the transparent color.
     * @return XML.
     */
    private static String phong(final String opaque) {
        return "<technique sid='c'><phong><emission><color sid='emi'>0 0 0 1</color></emission>"
                + "<ambient><color sid='amb'>0 0 0 1</color></ambient>"
                + "<diffuse><color sid='dif'>0 0 0 1</color></diffuse>"
                + "<specular><color sid='spec'>0 0 0 1</color></specular>"
                + "<transparent opaque='" + opaque + "'><color sid='tr'>0.5 0.5 0.5 0.5</color></transparent>"
                + "<transparency><float sid='amount'>0.5</float></transparency></phong></technique>";
    }

    /**
     * Creates the libraries of a geometry, an effect and materials that use it, whose symbols are {@code s0},
     * {@code s1}...
     *
     * @param effect content of the common profile of the effect.
     * @param count  number of materials.
     * @return XML.
     */
    private static String materials(final String effect, final int count) {
        final var materials = IntStream.range(0, count)
                .mapToObj(i -> "<material id='m" + i + "'><instance_effect url='#fx'/></material>")
                .collect(Collectors.joining());
        final var triangles = IntStream.range(0, count)
                .mapToObj(i -> "<triangles count='1' material='s" + i + "'><input semantic='VERTEX' source='#v' "
                        + "offset='0'/><p>0 1 2</p></triangles>")
                .collect(Collectors.joining());
        return "<library_effects><effect id='fx'><profile_COMMON>" + effect + "</profile_COMMON></effect>"
                + "</library_effects><library_materials>" + materials + "</library_materials>"
                + "<library_geometries><geometry id='g'><mesh>" + source("p", "0 0 0 1 0 0 0 1 0", VECTOR, VECTOR)
                + "<vertices id='v'><input semantic='POSITION' source='#p'/></vertices>" + triangles
                + "</mesh></geometry></library_geometries>";
    }

    /**
     * Creates a node with an instance of the geometry that binds its materials.
     *
     * @param count number of materials.
     * @return XML.
     */
    private static String instance(final int count) {
        final var bindings = IntStream.range(0, count)
                .mapToObj(i -> "<instance_material symbol='s" + i + "' target='#m" + i + "'/>")
                .collect(Collectors.joining());
        return "<node><instance_geometry url='#g'><bind_material><technique_common>" + bindings
                + "</technique_common></bind_material></instance_geometry></node>";
    }

    /**
     * Creates the libraries of a morph controller {@code m} of a geometry, whose weight source is {@code mw} and
     * whose targets are all the same geometry.
     *
     * @param count number of targets.
     * @return XML.
     */
    private static String morph(final int count) {
        final var geometries = Stream.of("g", "h")
                .map(id -> "<geometry id='" + id + "'><mesh>" + source(id + "p", "0 0 0", 1, VECTOR)
                        + "<vertices id='" + id + "v'><input semantic='POSITION' source='#" + id + "p'/></vertices>"
                        + "</mesh></geometry>")
                .collect(Collectors.joining());
        return "<library_geometries>" + geometries + "</library_geometries><library_controllers>"
                + "<controller id='m'><morph source='#g'><source id='mt'><IDREF_array>" + "h ".repeat(count)
                + "</IDREF_array><technique_common><accessor count='" + count + "'><param type='name'/></accessor>"
                + "</technique_common></source><source id='mw'><float_array id='mw-array'>" + "0 ".repeat(count)
                + "</float_array><technique_common><accessor count='" + count + "'><param type='float'/></accessor>"
                + "</technique_common></source><targets><input semantic='MORPH_TARGET' source='#mt'/>"
                + "<input semantic='MORPH_WEIGHT' source='#mw'/></targets></morph></controller></library_controllers>";
    }

    /**
     * Creates a node with an instance of the morph controller.
     *
     * @return XML.
     */
    private static String morphInstance() {
        return "<node><instance_controller url='#m'/></node>";
    }

    /**
     * Creates the library of a camera with id {@code cam}.
     *
     * @param optics projection of the camera.
     * @return XML.
     */
    private static String camera(final String optics) {
        return "<library_cameras><camera id='cam'><optics><technique_common>" + optics
                + "</technique_common></optics></camera></library_cameras>";
    }

    /**
     * Creates the target of a color.
     *
     * @param property property.
     * @param material material.
     * @param first    first component.
     * @param count    number of components.
     * @return target.
     */
    private static AnimationTarget color(final AnimationChannel.Property property, final int material,
                                         final int first, final int count) {
        return AnimationTarget.ofColor(property, material, first, count);
    }

    /**
     * Gets the first channel of the first animation.
     *
     * @param scene scene.
     * @return channel.
     */
    private static AnimationChannel channel(final Scene scene) {
        return scene.getAnimations().getFirst().getChannels().getFirst();
    }

    /**
     * Gets the values of the first keyframe of a channel.
     *
     * @param channel channel.
     * @return values.
     */
    private static double[] firstValues(final AnimationChannel channel) {
        final var result = new double[channel.getComponentCount()];
        System.arraycopy(channel.getValues(), 0, result, 0, result.length);
        return result;
    }

    /**
     * Gets the times of the first channel of an animation.
     *
     * @param animation animation.
     * @return times.
     */
    private static double[] times(final Animation animation) {
        return animation.getChannels().getFirst().getTimes();
    }

    /**
     * What is read from a document.
     *
     * @param parser    parser of its animations.
     * @param model     document.
     * @param hierarchy hierarchy.
     */
    private record Document(COLLADAAnimationParser parser, COLLADAModel model, COLLADAHierarchy hierarchy) {
    }
}
