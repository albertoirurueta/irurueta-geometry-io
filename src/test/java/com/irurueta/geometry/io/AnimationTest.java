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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.irurueta.geometry.io.AnimationChannel.Property;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Tests of {@link Animation}.
 */
class AnimationTest {

    /**
     * Number of channels that would take too long to check in quadratic time.
     */
    private static final int MANY_CHANNELS = 200_000;

    /**
     * Time to check many channels, which is much more than needed.
     */
    private static final int MANY_CHANNELS_TIMEOUT_SECONDS = 30;

    /**
     * Name of the animation.
     */
    private static final String NAME = "walk";

    /**
     * Index of a node.
     */
    private static final int NODE = 0;

    /**
     * Index of another node.
     */
    private static final int OTHER_NODE = 1;

    /**
     * Time of the latest keyframe.
     */
    private static final double LAST_TIME = 5.0;

    /**
     * Time of an earlier keyframe.
     */
    private static final double EARLIER_TIME = 2.0;

    /**
     * Value of a translation or a scale.
     */
    private static final double[] VALUE = {1.0, 2.0, 3.0};

    /**
     * Value of one component, valid for a visibility.
     */
    private static final double[] VISIBLE = {1.0};

    /**
     * A number of weights, more than the bits of an integer.
     */
    private static final int MANY_WEIGHTS = 40;

    /**
     * The name and channels are kept and the duration is the latest time.
     */
    @Test
    void constructor_whenChannelsAreValid_keepsThemAndTakesTheLatestTime() {
        final var first = channel(NODE, Property.TRANSLATION, LAST_TIME);
        final var second = channel(NODE, Property.SCALE, EARLIER_TIME);
        final var third = channel(OTHER_NODE, Property.TRANSLATION, EARLIER_TIME);

        final var animation = new Animation(NAME, List.of(first, second, third));

        assertEquals(NAME, animation.getName());
        assertEquals(List.of(first, second, third), animation.getChannels());
        assertEquals(LAST_TIME, animation.getDuration());
    }

    /**
     * An animation without channels or name has duration 0.
     */
    @Test
    void constructor_whenThereAreNoChannelsNorName_hasZeroDuration() {
        final var animation = new Animation(null, List.of());

        assertNull(animation.getName());
        assertEquals(List.of(), animation.getChannels());
        assertEquals(0.0, animation.getDuration());
    }

    /**
     * The duration is never negative.
     */
    @Test
    void getDuration_whenKeyframesAreNegative_returnsZero() {
        final var animation = new Animation(NAME, List.of(channel(NODE, Property.SCALE, -EARLIER_TIME)));

        assertEquals(0.0, animation.getDuration());
    }

    /**
     * The channels are an unmodifiable copy.
     */
    @Test
    void getChannels_whenListIsChanged_isNotAffected() {
        final var channel = channel(NODE, Property.SCALE, LAST_TIME);
        final var list = new ArrayList<>(List.of(channel));
        final var animation = new Animation(NAME, list);

        list.clear();

        final var channels = animation.getChannels();
        assertEquals(List.of(channel), channels);
        assertThrows(UnsupportedOperationException.class, channels::clear);
    }

    /**
     * A null list is rejected.
     */
    @Test
    void constructor_whenListIsNull_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class, () -> new Animation(NAME, null));
    }

    /**
     * A null channel is rejected.
     */
    @Test
    void constructor_whenChannelIsNull_throwsIllegalArgumentException() {
        final var channels = Arrays.asList(channel(NODE, Property.SCALE, LAST_TIME), null);

        assertThrows(IllegalArgumentException.class, () -> new Animation(NAME, channels));
    }

    /**
     * Two channels with the same target and property are rejected.
     */
    @Test
    void constructor_whenTwoChannelsAnimateTheSameProperty_throwsIllegalArgumentException() {
        final var channels = List.of(channel(NODE, Property.SCALE, LAST_TIME),
                channel(NODE, Property.SCALE, EARLIER_TIME));

        assertThrows(IllegalArgumentException.class, () -> new Animation(NAME, channels));
    }

    /**
     * The same index in targets of different types is not a repeated target.
     */
    @Test
    void constructor_whenTargetTypesDiffer_acceptsTheSameIndex() {
        final var time = new double[]{EARLIER_TIME};
        final var visibility = AnimationChannel.step(NODE, Property.VISIBILITY, time, VISIBLE);
        final var color = AnimationChannel.step(NODE, Property.DIFFUSE_COLOR, time, VALUE);
        final var near = AnimationChannel.step(NODE, Property.NEAR, time, VISIBLE);
        final var translation = channel(NODE, Property.TRANSLATION, EARLIER_TIME);

        final var animation = new Animation(NAME, List.of(visibility, color, near, translation));

        assertEquals(List.of(visibility, color, near, translation), animation.getChannels());
    }

    /**
     * Two channels of the same property of a material are rejected.
     */
    @Test
    void constructor_whenTwoChannelsAnimateTheSameMaterialProperty_throwsIllegalArgumentException() {
        final var channels = List.of(
                AnimationChannel.step(NODE, Property.EMISSIVE_COLOR, new double[]{LAST_TIME}, VALUE),
                AnimationChannel.step(NODE, Property.EMISSIVE_COLOR, new double[]{EARLIER_TIME}, VALUE));

        assertThrows(IllegalArgumentException.class, () -> new Animation(NAME, channels));
    }

    /**
     * Channels of different values of one colour or operation are accepted.
     */
    @Test
    void constructor_whenRangesAreDisjoint_acceptsThem() {
        final var channels = List.of(
                partial(AnimationTarget.ofColor(Property.BASE_COLOR, NODE, 0, 1)),
                partial(AnimationTarget.ofColor(Property.BASE_COLOR, NODE, 1, VALUE.length)),
                partial(AnimationTarget.ofOperation(NODE, 0, 0, VALUE.length)),
                partial(AnimationTarget.ofOperation(NODE, 0, VALUE.length, 1)),
                partial(AnimationTarget.ofOperation(NODE, 1, 0, VALUE.length)),
                partial(AnimationTarget.ofOperation(OTHER_NODE, 0, 0, VALUE.length)));

        final var animation = new Animation(NAME, channels);

        assertEquals(channels, animation.getChannels());
    }

    /**
     * Channels that share a value of an operation are rejected.
     */
    @Test
    void constructor_whenOperationRangesOverlap_throwsIllegalArgumentException() {
        final var channels = List.of(
                partial(AnimationTarget.ofOperation(NODE, 0, 0, VALUE.length)),
                partial(AnimationTarget.ofOperation(NODE, 0, VALUE.length - 1, 1)));

        assertThrows(IllegalArgumentException.class, () -> new Animation(NAME, channels));
    }

    /**
     * A channel of a whole colour and another of one of its values are rejected.
     */
    @Test
    void constructor_whenColorRangesOverlap_throwsIllegalArgumentException() {
        final var channels = List.of(
                partial(AnimationTarget.of(Property.DIFFUSE_COLOR, NODE)),
                partial(AnimationTarget.ofColor(Property.DIFFUSE_COLOR, NODE, 1, 1)));

        assertThrows(IllegalArgumentException.class, () -> new Animation(NAME, channels));
    }

    /**
     * Two channels of the morph weights of a node are rejected.
     */
    @Test
    void constructor_whenTwoChannelsAnimateMorphWeights_throwsIllegalArgumentException() {
        final var channels = List.of(
                AnimationChannel.step(NODE, Property.MORPH_WEIGHTS, new double[]{LAST_TIME}, VALUE),
                AnimationChannel.step(NODE, Property.MORPH_WEIGHTS, new double[]{EARLIER_TIME}, VISIBLE));

        assertThrows(IllegalArgumentException.class, () -> new Animation(NAME, channels));
    }

    /**
     * A given duration is kept, even if keyframes go beyond it or start before 0.
     */
    @Test
    void constructor_whenDurationIsGiven_keepsIt() {
        final var channels = List.of(channel(NODE, Property.SCALE, -EARLIER_TIME),
                channel(OTHER_NODE, Property.SCALE, LAST_TIME));

        final var animation = new Animation(NAME, channels, EARLIER_TIME);

        assertEquals(EARLIER_TIME, animation.getDuration());
        assertEquals(channels, animation.getChannels());
    }

    /**
     * A duration that is negative or not finite is rejected.
     *
     * @param duration wrong duration.
     */
    @ParameterizedTest
    @ValueSource(doubles = {-1.0, Double.NaN, Double.POSITIVE_INFINITY})
    void constructor_whenDurationIsInvalid_throwsIllegalArgumentException(final double duration) {
        final var channels = List.<AnimationChannel>of();

        assertThrows(IllegalArgumentException.class, () -> new Animation(NAME, channels, duration));
    }

    /**
     * A null list is rejected with a given duration too.
     */
    @Test
    void constructor_whenListIsNullAndDurationIsGiven_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class, () -> new Animation(NAME, null, LAST_TIME));
    }

    /**
     * Many channels are checked in a time that is not quadratic.
     */
    @Test
    @Timeout(MANY_CHANNELS_TIMEOUT_SECONDS)
    void constructor_whenThereAreManyChannels_checksThemQuickly() {
        final var channel = channel(NODE, Property.SCALE, LAST_TIME);
        final var channels = IntStream.range(0, MANY_CHANNELS)
                .mapToObj(node -> channel.withTarget(AnimationTarget.of(Property.SCALE, node)))
                .toList();

        final var animation = new Animation(NAME, channels);

        assertEquals(MANY_CHANNELS, animation.getChannels().size());
    }

    /**
     * Channels of ranges of weights that do not overlap, in any order and also of other nodes, are accepted.
     */
    @Test
    void constructor_whenRangesOfWeightsAreDisjoint_acceptsThem() {
        final var channels = List.of(
                partial(AnimationTarget.ofMorphWeights(NODE, MANY_WEIGHTS, MANY_WEIGHTS)),
                partial(AnimationTarget.ofMorphWeights(NODE, 0, 1)),
                partial(AnimationTarget.ofMorphWeights(NODE, 1, MANY_WEIGHTS - 1)),
                partial(AnimationTarget.ofMorphWeights(NODE, 2 * MANY_WEIGHTS, 1)),
                partial(AnimationTarget.ofMorphWeights(OTHER_NODE, 0, MANY_WEIGHTS)));

        final var animation = new Animation(NAME, channels);

        assertEquals(channels, animation.getChannels());
    }

    /**
     * Channels of ranges of weights that share a weight are rejected, whatever their order.
     *
     * @param first first weight of the second range, which overlaps the first one.
     */
    @ParameterizedTest
    @ValueSource(ints = {0, 1, MANY_WEIGHTS - 1, MANY_WEIGHTS, 2 * MANY_WEIGHTS - 1})
    void constructor_whenRangesOfWeightsOverlap_throwsIllegalArgumentException(final int first) {
        final var one = partial(AnimationTarget.ofMorphWeights(NODE, MANY_WEIGHTS - 1, MANY_WEIGHTS + 1));
        final var other = partial(AnimationTarget.ofMorphWeights(NODE, first, MANY_WEIGHTS));
        final var channels = List.of(one, other);
        final var reversed = List.of(other, one);

        assertThrows(IllegalArgumentException.class, () -> new Animation(NAME, channels));
        assertThrows(IllegalArgumentException.class, () -> new Animation(NAME, reversed));
    }

    /**
     * A channel of all the weights of a node overlaps a channel of any of them, whatever their order.
     */
    @Test
    void constructor_whenWholeAndPartialWeightsAreAnimated_throwsIllegalArgumentException() {
        final var whole = AnimationChannel.step(NODE, Property.MORPH_WEIGHTS, new double[]{LAST_TIME}, VALUE);
        final var partial = partial(AnimationTarget.ofMorphWeights(NODE, MANY_WEIGHTS, 1));
        final var channels = List.of(whole, partial);
        final var reversed = List.of(partial, whole);

        assertThrows(IllegalArgumentException.class, () -> new Animation(NAME, channels));
        assertThrows(IllegalArgumentException.class, () -> new Animation(NAME, reversed));
    }

    /**
     * Many channels of one weight each of a node are checked in a time that is not quadratic.
     */
    @Test
    @Timeout(MANY_CHANNELS_TIMEOUT_SECONDS)
    void constructor_whenThereAreManyChannelsOfWeights_checksThemQuickly() {
        final var channel = partial(AnimationTarget.ofMorphWeights(NODE, 0, 1));
        final var channels = IntStream.range(0, MANY_CHANNELS)
                .mapToObj(weight -> channel.withTarget(AnimationTarget.ofMorphWeights(NODE, weight, 1)))
                .toList();

        final var animation = new Animation(NAME, channels);

        assertEquals(MANY_CHANNELS, animation.getChannels().size());
    }

    /**
     * Creates a channel with one keyframe.
     *
     * @param node     index of the node.
     * @param property translation or scale.
     * @param time     time of the keyframe.
     * @return the channel.
     */
    private static AnimationChannel channel(final int node, final Property property, final double time) {
        return AnimationChannel.step(node, property, new double[]{time}, VALUE);
    }

    /**
     * Creates a channel with one keyframe whose values are all 0.
     *
     * @param target what the channel animates.
     * @return the channel.
     */
    private static AnimationChannel partial(final AnimationTarget target) {
        return AnimationChannel.step(target, new double[]{LAST_TIME}, new double[target.getComponentCount()]);
    }
}
