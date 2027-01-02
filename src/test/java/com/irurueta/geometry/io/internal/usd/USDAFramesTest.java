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
import static org.junit.jupiter.api.Assertions.assertFalse;

import com.irurueta.geometry.io.internal.core.ChunkStaging;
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
