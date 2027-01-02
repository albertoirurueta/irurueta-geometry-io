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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.irurueta.geometry.io.internal.core.ChunkStaging;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Tests of {@link USDAFrames}.
 */
class USDAFramesTest {

    /**
     * Float that is not exact as a double.
     */
    private static final float TENTH = 0.1f;

    /**
     * Number of floats of an element.
     */
    private static final int COMPONENTS = 3;

    /**
     * The frames are staged, not kept in the heap.
     */
    @Test
    void isInHeap_whenFrames_returnsFalse() {
        final var staging = new ChunkStaging();

        assertFalse(create(staging).isInHeap());
    }

    /**
     * A float is staged as it is.
     *
     * @throws Exception if the staging fails.
     */
    @Test
    void number_whenFloat_stagesIt() throws Exception {
        final var staging = new ChunkStaging();
        try {
            staging.begin();
            final var frames = create(staging);

            frames.begin(0.0);
            for (var i = 0; i < COMPONENTS; i++) {
                frames.number(TENTH);
            }
            frames.endSample();
            staging.end();
            staging.openFileAccess();

            final var array = frames.earliest(USDAModel.Interpolation.VERTEX);
            assertArrayEquals(new float[]{TENTH, TENTH, TENTH}, staging.readFloats(array.offset(), COMPONENTS));
        } finally {
            staging.close();
        }
    }

    /**
     * A sample that shares the array of another one shares its frame, and the next frame is still aligned.
     *
     * @throws Exception if the staging fails.
     */
    @Test
    void reuse_whenSampleWasStaged_sharesItsFrame() throws Exception {
        final var layer = new ChunkStaging();
        final var staging = new ChunkStaging();
        try {
            layer.begin();
            staging.begin();
            final var first = create(layer, staging);
            final var staged = stage(first, USDAFrames.MIN_SHARED_VALUES);
            final var second = create(layer, staging);
            final var layerSize = layer.position();

            second.begin(0.0);
            assertTrue(second.reuse(staged));
            second.endSample();
            stage(second, COMPONENTS);

            final var size = (long) (USDAFrames.MIN_SHARED_VALUES + 2) * Float.BYTES;
            assertEquals(size + COMPONENTS * Float.BYTES, staging.position());
            assertEquals(layerSize, layer.position());
            assertEquals(List.of(0L, size), second.frames().stream().map(USDAModel.Frame::offset).toList());
            // the array has not whole elements, for both attributes
            assertEquals(first.problem(), second.problem());
            assertNotNull(second.problem());
        } finally {
            layer.close();
            staging.close();
        }
    }

    /**
     * A sample that was not written in the staging of the layer cannot be reused where it is needed there.
     *
     * @throws Exception if the staging fails.
     */
    @Test
    void reuse_whenSampleIsNotInTheLayer_returnsFalse() throws Exception {
        final var layer = new ChunkStaging();
        final var staging = new ChunkStaging();
        try {
            layer.begin();
            staging.begin();
            final var withDefault = new USDAFrames("points", layer, staging, () -> true, time -> {
            }, (Map<String, Object> metadata) -> {
            });
            final var staged = stage(withDefault, USDAFrames.MIN_SHARED_VALUES);
            final var frames = create(layer, staging);

            frames.begin(0.0);

            assertFalse(frames.reuse(staged));
            assertFalse(frames.reuse(new Object()));
        } finally {
            layer.close();
            staging.close();
        }
    }

    /**
     * A value that is not finite is still told by the samples that share it.
     *
     * @throws Exception if the staging fails.
     */
    @Test
    void reuse_whenSampleIsNotFinite_keepsItsProblem() throws Exception {
        final var layer = new ChunkStaging();
        try {
            layer.begin();
            final var first = create(layer);
            first.begin(0.0);
            for (var i = 0; i < USDAFrames.MIN_SHARED_VALUES; i++) {
                first.number(Float.NaN);
            }
            final var staged = first.staged();
            final var second = create(layer);

            second.begin(0.0);
            assertTrue(second.reuse(staged));
            second.endSample();

            assertTrue(second.problem().contains("not finite"));
        } finally {
            layer.close();
        }
    }

    /**
     * A small sample is not shared.
     *
     * @throws Exception if the staging fails.
     */
    @Test
    void staged_whenFewValues_returnsNull() throws Exception {
        final var layer = new ChunkStaging();
        try {
            layer.begin();

            assertNull(stage(create(layer), USDAFrames.MIN_SHARED_VALUES - 1));
        } finally {
            layer.close();
        }
    }

    /**
     * Stages a sample after the previous ones.
     *
     * @param frames receiver.
     * @param count  number of values.
     * @return what identifies the staged values.
     */
    private static Object stage(final USDAFrames frames, final int count) {
        frames.begin(1.0);
        for (var i = 0; i < count; i++) {
            frames.number(TENTH);
        }
        final var result = frames.staged();
        frames.endSample();
        return result;
    }

    /**
     * Creates the receiver of an animated reading of an attribute without default value.
     *
     * @param layer  staging of the layer.
     * @param frames staging of the frames.
     * @return the receiver.
     */
    private static USDAFrames create(final ChunkStaging layer, final ChunkStaging frames) {
        return new USDAFrames("points", layer, frames, () -> false, time -> {
        }, (Map<String, Object> metadata) -> {
        });
    }

    /**
     * Creates the receiver of a static reading of an attribute without default value.
     *
     * @param staging staging of the layer.
     * @return the receiver.
     */
    private static USDAFrames create(final ChunkStaging staging) {
        return new USDAFrames("points", staging, null, () -> false, time -> {
        }, (Map<String, Object> metadata) -> {
        });
    }
}
