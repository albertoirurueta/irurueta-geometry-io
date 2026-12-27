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

import java.util.HashSet;
import java.util.List;
import java.util.Objects;

/**
 * Animation of a scene: a set of channels, each of which animates one property of one target.
 * <p>
 * The animation goes from time 0 to {@link #getDuration()}, in seconds.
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
     * Constructor.
     *
     * @param name     name of the animation, or null.
     * @param channels channels of the animation, which may be empty. The list is copied.
     * @throws IllegalArgumentException if the list or a channel is null, or two channels have the same target and
     *                                  property.
     */
    public Animation(final String name, final List<AnimationChannel> channels) {
        if (channels == null || channels.stream().anyMatch(Objects::isNull)) {
            throw new IllegalArgumentException("channels must not be null");
        }
        this.name = name;
        this.channels = List.copyOf(channels);

        final var targets = new HashSet<Target>();
        var last = 0.0;
        for (final var channel : this.channels) {
            final var target = new Target(channel.getTargetType(), channel.getTargetIndex(), channel.getProperty());
            if (!targets.add(target)) {
                throw new IllegalArgumentException("two channels animate the property " + target.property()
                        + " of the " + target.type() + " " + target.index());
            }
            last = Math.max(last, channel.getLastTime());
        }
        duration = last;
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
     * Gets the duration of this animation: the time of the last keyframe of its channels.
     *
     * @return duration in seconds, or 0 if there are no channels or the time of the last keyframe is negative.
     */
    public double getDuration() {
        return duration;
    }

    /**
     * Property of a target, which only one channel can animate.
     *
     * @param type     type of the target.
     * @param index    index of the target.
     * @param property animated property.
     */
    private record Target(AnimationChannel.TargetType type, int index, AnimationChannel.Property property) {
    }
}
