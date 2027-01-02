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
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.irurueta.geometry.io.GeometryDataException;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

/**
 * Tests of {@link USDASampleSinks}.
 */
class USDASampleSinksTest {

    /**
     * Float that is not exact as a double.
     */
    private static final float TENTH = 0.1f;

    /**
     * Double of the shortest decimal form of that float.
     */
    private static final double DECIMAL_TENTH = 0.1;

    /**
     * Integer that a float cannot hold.
     */
    private static final long LARGE_INTEGER = 16_777_217L;

    /**
     * Name of the attribute.
     */
    private static final String NAME = "a";

    /**
     * The sink of all the samples keeps them in the heap.
     */
    @Test
    void isInHeap_whenAllSamples_returnsTrue() {
        final var sink = USDASampleSinks.all(create(), time -> {
        }, samples -> {
        });

        assertTrue(sink.isInHeap());
    }

    /**
     * The sink of the earliest sample does not keep the samples.
     */
    @Test
    void isInHeap_whenEarliestSample_returnsFalse() {
        assertFalse(USDASampleSinks.earliest(create(), samples -> {
        }).isInHeap());
    }

    /**
     * The sink of an array keeps it in the heap.
     *
     * @throws GeometryDataException never.
     */
    @Test
    void isInHeap_whenArray_returnsTrue() throws GeometryDataException {
        assertTrue(USDASampleSinks.array(create(), numbers -> {
        }).isInHeap());
    }

    /**
     * A float of an array in the heap has the value of its shortest decimal form.
     *
     * @throws GeometryDataException never.
     */
    @Test
    void array_whenFloat_keepsShortestDecimalForm() throws GeometryDataException {
        final var result = new AtomicReference<double[]>();
        final var sink = USDASampleSinks.array(create(), result::set);

        sink.number(TENTH);
        sink.end(Map.of());

        assertArrayEquals(new double[]{DECIMAL_TENTH}, result.get());
    }

    /**
     * An integer of the earliest sample keeps its precision.
     *
     * @throws GeometryDataException never.
     */
    @Test
    void earliest_whenLargeInteger_keepsItsPrecision() throws GeometryDataException {
        final var result = new AtomicReference<USDASamples>();
        final var sink = USDASampleSinks.earliest(create(), result::set);

        sink.begin(0.0);
        sink.integer(LARGE_INTEGER);
        sink.endSample();
        sink.end(Map.of());

        assertEquals(LARGE_INTEGER, result.get().valuesAt(0)[0]);
    }

    /**
     * Creates empty samples.
     *
     * @return the samples.
     */
    private static USDASamples create() {
        return new USDASamples(NAME, GeometryDataException::new);
    }
}
