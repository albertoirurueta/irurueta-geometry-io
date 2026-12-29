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

import java.util.HashMap;
import java.util.List;
import java.util.Objects;

/**
 * Animation of a scene: a set of channels, each of which animates one property of one target.
 * <p>
 * The animation goes from time 0 to {@link #getDuration()}, in seconds. Keyframes of its channels can be out of that
 * range.
 * <p>
 * Instances are immutable, hence they can be shared by several threads. Keyframes are held in the heap, taking about
 * twice their size in {@code double} values.
 */
public final class Animation {

    /**
     * Name, or null.
     */
    private final String name;

    /**
     * Unmodifiable list of channels.
     */
    private final List<AnimationChannel> channels;

    /**
     * Duration in seconds.
     */
    private final double duration;

    /**
     * Constructor of an animation whose duration is the time of the last keyframe of its channels.
     *
     * @param name     name of the animation, or null.
     * @param channels channels of the animation, which may be empty. The list is copied.
     * @throws IllegalArgumentException if the list or a channel is null, or two channels animate the same value: they
     *                                  have the same property, index and operation, and their ranges of values
     *                                  overlap.
     */
    public Animation(final String name, final List<AnimationChannel> channels) {
        this(name, channels, lastTimeOf(channels));
    }

    /**
     * Constructor of an animation with a given duration. Channels can have keyframes after it or before 0.
     *
     * @param name     name of the animation, or null.
     * @param channels channels of the animation, which may be empty. The list is copied.
     * @param duration duration in seconds, finite and not negative.
     * @throws IllegalArgumentException if the list or a channel is null, two channels animate the same value (they
     *                                  have the same property, index and operation, and their ranges of values
     *                                  overlap), or the duration is negative or not finite.
     */
    public Animation(final String name, final List<AnimationChannel> channels, final double duration) {
        checkChannels(channels);
        if (!Double.isFinite(duration) || duration < 0.0) {
            throw new IllegalArgumentException("duration must be finite and not negative: " + duration);
        }
        this.name = name;
        this.channels = List.copyOf(channels);
        this.duration = duration;
        checkRepeated(this.channels);
    }

    /**
     * Gets the name of this animation.
     *
     * @return name, or null.
     */
    public String getName() {
        return name;
    }

    /**
     * Gets the channels of this animation.
     *
     * @return unmodifiable list of channels.
     */
    public List<AnimationChannel> getChannels() {
        return channels;
    }

    /**
     * Gets the duration of this animation: the one given to the constructor or, without it, the time of the last
     * keyframe of its channels.
     *
     * @return duration in seconds. Without a given one, it is 0 if there are no channels or the time of the last
     * keyframe is negative.
     */
    public double getDuration() {
        return duration;
    }

    /**
     * Checks that a list of channels is given.
     *
     * @param channels the list.
     * @throws IllegalArgumentException if the list or a channel is null.
     */
    private static void checkChannels(final List<AnimationChannel> channels) {
        if (channels == null || channels.stream().anyMatch(Objects::isNull)) {
            throw new IllegalArgumentException("channels must not be null");
        }
    }

    /**
     * Gets the time of the last keyframe of some channels.
     *
     * @param channels the channels.
     * @return the time in seconds, or 0 if there are no channels or it is negative.
     * @throws IllegalArgumentException if the list or a channel is null.
     */
    private static double lastTimeOf(final List<AnimationChannel> channels) {
        checkChannels(channels);
        var last = 0.0;
        for (final var channel : channels) {
            last = Math.max(last, channel.getLastTime());
        }
        return last;
    }

    /**
     * Checks that no value is animated by two channels, in a time proportional to the number of channels.
     *
     * @param channels the channels.
     * @throws IllegalArgumentException if two channels animate the same value.
     */
    private static void checkRepeated(final List<AnimationChannel> channels) {
        // bits of the values that are animated: a property or an operation has at most 16
        final var animated = new HashMap<Key, Integer>();
        for (final var channel : channels) {
            final var target = channel.getTarget();
            final var property = target.getProperty();
            // the number of morph weights is not known by the target, so they are always all of them
            final var values = property == AnimationChannel.Property.MORPH_WEIGHTS
                    ? 1 : ((1 << target.getComponentCount()) - 1) << target.getFirstComponent();
            final var key = new Key(property, target.getIndex(), target.getOperation());
            final int previous = animated.getOrDefault(key, 0);
            if ((previous & values) != 0) {
                throw new IllegalArgumentException("two channels animate the property " + property + " of the "
                        + property.getTargetType() + " " + target.getIndex());
            }
            animated.put(key, previous | values);
        }
    }

    /**
     * Property or operation of a target, whose values can be animated by one channel each.
     *
     * @param property  animated property.
     * @param index     index of the target.
     * @param operation position of the operation, or {@link AnimationTarget#NO_OPERATION}.
     */
    private record Key(AnimationChannel.Property property, int index, int operation) {
    }
}
