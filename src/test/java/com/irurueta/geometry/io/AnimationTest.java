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
import org.junit.jupiter.api.Test;

/**
 * Tests of {@link Animation}.
 */
class AnimationTest {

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
}
