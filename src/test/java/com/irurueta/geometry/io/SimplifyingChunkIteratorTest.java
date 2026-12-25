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

import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link SimplifyingChunkIterator}.
 */
class SimplifyingChunkIteratorTest {

    /**
     * Writer consuming the chunks.
     */
    private final GeometryWriter writer = mock(GeometryWriter.class);

    /**
     * Creating the iterator does not use the source.
     */
    @Test
    void constructor_whenCreated_doesNotReadSource() {
        final var source = mock(DataChunkIterator.class);

        new SimplifyingChunkIterator(writer, source, SimplifierTestData.simplifier());

        verifyNoInteractions(source);
    }

    /**
     * Before the first chunk is requested only the source is asked for more chunks.
     *
     * @throws Exception never happens.
     */
    @Test
    void hasNext_whenNothingRead_asksSourceWithoutReading() throws Exception {
        final var source = mock(DataChunkIterator.class);
        when(source.hasNext()).thenReturn(true);
        final var iterator = new SimplifyingChunkIterator(writer, source, SimplifierTestData.simplifier());

        assertTrue(iterator.hasNext());

        verify(source).hasNext();
        verify(source, never()).next();
    }

    /**
     * Chunks are returned in the order of the source, all of which is read by the first call.
     *
     * @throws Exception never happens.
     */
    @Test
    void next_whenSourceHasSeveralChunks_returnsThemInOrder() throws Exception {
        final var first = points();
        final var second = points();
        final var source = SimplifierTestData.iterator(first, second);
        final var iterator = new SimplifyingChunkIterator(writer, source, SimplifierTestData.simplifier());

        final var firstResult = iterator.next();

        assertAll(
                () -> assertSame(first, firstResult),
                () -> assertFalse(source.hasNext()),
                () -> assertTrue(writer.ignoreTextureValidation),
                () -> assertTrue(iterator.hasNext()),
                () -> assertSame(second, iterator.next()),
                () -> assertFalse(iterator.hasNext()));
    }

    /**
     * No more chunks can be requested after the last one.
     *
     * @throws Exception never happens.
     */
    @Test
    void next_whenExhausted_throwsNotAvailableException() throws Exception {
        final var iterator = new SimplifyingChunkIterator(writer, SimplifierTestData.iterator(points()),
                SimplifierTestData.simplifier());
        iterator.next();

        assertThrows(NotAvailableException.class, iterator::next);
    }

    /**
     * An I/O error of the source is propagated.
     *
     * @throws Exception never happens.
     */
    @Test
    void next_whenSourceFailsWithIOException_propagatesIt() throws Exception {
        assertPropagated(new IOException());
    }

    /**
     * A data error of the source is propagated.
     *
     * @throws Exception never happens.
     */
    @Test
    void next_whenSourceFailsWithGeometryDataException_propagatesIt() throws Exception {
        assertPropagated(new GeometryDataException());
    }

    /**
     * Asserts that a failure of the source is thrown by the iterator.
     *
     * @param failure failure of the source.
     * @throws Exception never happens.
     */
    private void assertPropagated(final Exception failure) throws Exception {
        final var source = mock(DataChunkIterator.class);
        doThrow(failure).when(source).next();
        final var iterator = new SimplifyingChunkIterator(writer, source, SimplifierTestData.simplifier());

        assertSame(failure, assertThrows(failure.getClass(), iterator::next));
    }

    /**
     * Creates a chunk of points, which is not modified by simplification.
     *
     * @return a new chunk.
     */
    private static DataChunk points() {
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(new float[]{0, 0, 0});
        chunk.setPrimitiveType(PrimitiveType.POINTS);
        return chunk;
    }
}
