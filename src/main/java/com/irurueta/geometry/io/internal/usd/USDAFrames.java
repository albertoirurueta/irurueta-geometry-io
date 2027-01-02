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
package com.irurueta.geometry.io.internal.usd;

import com.irurueta.geometry.io.internal.core.ChunkStaging;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;

/**
 * Receiver of the time samples of {@code points} or {@code normals} of a geometry prim, which are staged as they arrive,
 * so that no sample is ever in the heap.
 * <p>
 * An animated reading writes every sample in a staging that only holds frames, and keeps in the heap the time, the
 * position and the number of elements of each one. While the attribute has no default value, the earliest sample is also
 * written in the staging of the layer, to be used as that value; as the staging can only grow and the samples can be in
 * any order, a sample that is earlier than all the previous ones is written there too. If a time is repeated, the last
 * sample wins.
 * <p>
 * Nothing fails while the samples are read, as only the prim knows which ones are used: {@link #problem()} tells what is
 * wrong with them when the prim ends. Every frame starts at a multiple of the size of an element, whatever is wrong with
 * the previous ones. Samples that share an array of a binary layer share its frame.
 */
final class USDAFrames implements USDAParser.TimeSampleSink {

    /**
     * Smallest number of values of an array that is staged once for all the prims and samples that share it. Smaller
     * ones are staged again, as remembering them would take more heap than the disk that it saves.
     */
    static final int MIN_SHARED_VALUES = 256;

    /**
     * Number of floats of an element.
     */
    private static final int COMPONENTS = 3;

    /**
     * Start of the messages about what is wrong with the samples.
     */
    private static final String ARRAY_PREFIX = "Array '";

    /**
     * Position of a sample that is not in a staging.
     */
    private static final long NOT_STAGED = -1L;

    /**
     * Name of the attribute.
     */
    private final String name;

    /**
     * Staging of the arrays of the layer.
     */
    private final ChunkStaging layer;

    /**
     * Staging of the frames, or null in a static reading.
     */
    private final ChunkStaging frames;

    /**
     * Tells whether the attribute has a default value.
     */
    private final BooleanSupplier hasDefault;

    /**
     * Receives the time of each sample.
     */
    private final DoubleConsumer times;

    /**
     * Receives the metadata of the samples.
     */
    private final Consumer<Map<String, Object>> metadata;

    /**
     * Frames of the samples by their time.
     */
    private final NavigableMap<Double, Sample> samples = new TreeMap<>();

    /**
     * Earliest sample written in the staging of the layer, or null if there is none.
     */
    private Sample earliest;

    /**
     * Time of the sample that is being read.
     */
    private double time;

    /**
     * Position of the sample that is being read in the staging of the frames.
     */
    private long frameOffset;

    /**
     * Position of the sample that is being read in the staging of the layer.
     */
    private long layerOffset;

    /**
     * Number of floats of the sample that is being read.
     */
    private long count;

    /**
     * True if the sample that is being read is written in the staging of the layer.
     */
    private boolean inLayer;

    /**
     * True if the sample that is being read is blocked.
     */
    private boolean blocked;

    /**
     * First value of the sample that is being read that is not finite, or null.
     */
    private Double invalid;

    /**
     * True if the values of the sample that is being read had already been staged.
     */
    private boolean reused;

    /**
     * Constructor.
     *
     * @param name       name of the attribute.
     * @param layer      staging of the arrays of the layer.
     * @param frames     staging of the frames, which has been started, or null in a static reading.
     * @param hasDefault tells whether the attribute has a default value.
     * @param times      receives the time of each sample.
     * @param metadata   receives the metadata of the samples.
     */
    USDAFrames(final String name, final ChunkStaging layer, final ChunkStaging frames,
               final BooleanSupplier hasDefault, final DoubleConsumer times,
               final Consumer<Map<String, Object>> metadata) {
        this.name = name;
        this.layer = layer;
        this.frames = frames;
        this.hasDefault = hasDefault;
        this.times = times;
        this.metadata = metadata;
    }

    @Override
    public void begin(final double newTime) {
        // adding zero turns -0.0 into 0.0, which are the same time
        time = newTime + 0.0;
        count = 0;
        blocked = false;
        invalid = null;
        reused = false;
        inLayer = !hasDefault.getAsBoolean() && (earliest == null || time <= earliest.frame().time());
        frameOffset = frames != null ? frames.position() : 0;
        layerOffset = layer.position();
        times.accept(time);
    }

    @Override
    public void integer(final long value) {
        put(value);
    }

    @Override
    public void number(final double value) {
        put(value);
    }

    @Override
    public void number(final float value) {
        // it is staged as a float, so it needs no conversion through its decimal form. Negative zero loses its sign,
        // as when it is read from the text that usdcat and this library write for it ("-0")
        put(value == 0.0f ? 0.0f : value);
    }

    @Override
    public void value(final Object value) {
        // the only value of a numeric sample that is not a number is None
        blocked = true;
    }

    @Override
    public void endSample() {
        var problem = invalid != null
                ? ARRAY_PREFIX + name + "' has a value that is not finite: " + invalid : null;
        if (problem == null && count % COMPONENTS != 0) {
            problem = ARRAY_PREFIX + name + "' has " + count + " values, which are not whole elements of " + COMPONENTS;
        }
        final var frame = new USDAModel.Frame(time, frameOffset, count / COMPONENTS);
        if (inLayer) {
            earliest = new Sample(new USDAModel.Frame(time, layerOffset, frame.elements()), problem, blocked);
        }
        if (frames != null) {
            if (!reused) {
                align();
            }
            final var blockedProblem = blocked ? ARRAY_PREFIX + name + "' has a blocked sample (None)" : problem;
            samples.put(time, new Sample(frame, blockedProblem, blocked));
        }
    }

    @Override
    public Object staged() {
        return count < MIN_SHARED_VALUES ? null
                : new StagedSample(inLayer ? layerOffset : NOT_STAGED, frames != null ? frameOffset : NOT_STAGED,
                count, invalid);
    }

    @Override
    public boolean reuse(final Object staged) {
        if (!(staged instanceof StagedSample sample) || inLayer && sample.layerOffset() == NOT_STAGED
                || frames != null && sample.frameOffset() == NOT_STAGED) {
            return false;
        }
        layerOffset = sample.layerOffset();
        frameOffset = sample.frameOffset();
        count = sample.count();
        invalid = sample.invalid();
        reused = true;
        return true;
    }

    @Override
    public void end(final Map<String, Object> sampleMetadata) {
        metadata.accept(sampleMetadata);
    }

    /**
     * Tells what is wrong with the samples that a reading uses: every one in an animated reading, and only the earliest
     * one in a static reading of an attribute without default value.
     *
     * @return message of the problem of the first one that is wrong, or null if all of them are right.
     */
    String problem() {
        if (frames == null) {
            return earliest != null ? earliest.problem() : null;
        }
        return samples.values().stream().filter(sample -> sample.problem() != null).map(Sample::problem)
                .findFirst().orElse(null);
    }

    /**
     * Gets the value that the earliest sample gives to an attribute without default value.
     *
     * @param interpolation interpolation of the attribute.
     * @return position in the staging of the layer, or null if there are no samples or the earliest one is blocked.
     */
    USDAModel.StagedArray earliest(final USDAModel.Interpolation interpolation) {
        if (earliest == null || earliest.blocked()) {
            return null;
        }
        return new USDAModel.StagedArray(earliest.frame().offset(), earliest.frame().elements() * COMPONENTS,
                COMPONENTS, interpolation, null);
    }

    /**
     * Gets the frames of an animated reading.
     *
     * @return frames in the order of their times, empty in a static reading.
     */
    List<USDAModel.Frame> frames() {
        return samples.values().stream().map(Sample::frame).toList();
    }

    /**
     * Writes a value of the sample that is being read where it is needed.
     *
     * @param value value.
     */
    private void put(final double value) {
        if (frames == null && !inLayer) {
            return;
        }
        final var converted = (float) value;
        if (!Float.isFinite(converted) && invalid == null) {
            invalid = value;
        }
        if (frames != null) {
            write(frames, converted);
        }
        if (inLayer) {
            write(layer, converted);
        }
        count++;
    }

    /**
     * Completes the last element of a frame that has part of one, so that the next frame is aligned.
     */
    private void align() {
        for (var i = count % COMPONENTS; i != 0 && i < COMPONENTS; i++) {
            write(frames, 0.0f);
        }
    }

    /**
     * Writes a value in a staging.
     *
     * @param staging staging.
     * @param value   value.
     */
    private static void write(final ChunkStaging staging, final float value) {
        try {
            staging.putFloat(value);
        } catch (final IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Sample that has been staged.
     *
     * @param frame   its time, position and number of elements.
     * @param problem what is wrong with it, or null.
     * @param blocked true if it is blocked.
     */
    private record Sample(USDAModel.Frame frame, String problem, boolean blocked) {
    }

    /**
     * Values of a sample that have been staged, which other samples of any attribute can take.
     *
     * @param layerOffset position in the staging of the layer, or {@link #NOT_STAGED}.
     * @param frameOffset position in the staging of the frames, or {@link #NOT_STAGED}.
     * @param count       number of values.
     * @param invalid     first value that is not finite, or null.
     */
    private record StagedSample(long layerOffset, long frameOffset, long count, Double invalid) {
    }
}
