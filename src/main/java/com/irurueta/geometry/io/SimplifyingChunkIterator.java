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

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Iterator of the chunks of a source after reducing the number of their triangles.
 * <p>
 * Simplification needs the whole surface, so the first call to {@link #next()} reads every chunk of the source and
 * simplifies them all. Each chunk is released once it has been returned. Nothing is read before that call, so that
 * writers can write the textures declared by the source first.
 */
class SimplifyingChunkIterator implements DataChunkIterator {

    /**
     * Writer consuming the chunks.
     */
    private final GeometryWriter writer;

    /**
     * Iterator of the source.
     */
    private final DataChunkIterator source;

    /**
     * Simplifier of the chunks.
     */
    private final ChunkSimplifier simplifier;

    /**
     * Simplified chunks, or null if the source has not been read yet. Returned ones are set to null.
     */
    private List<DataChunk> chunks;

    /**
     * Position of the next chunk to be returned.
     */
    private int position;

    /**
     * Constructor.
     *
     * @param writer     writer consuming the chunks.
     * @param source     iterator of the source.
     * @param simplifier simplifier of the chunks.
     */
    SimplifyingChunkIterator(final GeometryWriter writer, final DataChunkIterator source,
            final ChunkSimplifier simplifier) {
        this.writer = writer;
        this.source = source;
        this.simplifier = simplifier;
    }

    @Override
    public boolean hasNext() {
        return chunks == null ? source.hasNext() : position < chunks.size();
    }

    @Override
    public DataChunk next() throws NotAvailableException, GeometryDataException, IOException {
        if (chunks == null) {
            chunks = simplifier.simplify(readSource());
        }
        if (position >= chunks.size()) {
            throw new NotAvailableException();
        }
        return chunks.set(position++, null);
    }

    /**
     * Reads all the chunks of the source. As writers do, textures are no longer validated after the first one.
     *
     * @return chunks of the source.
     * @throws NotAvailableException if the source has no chunks.
     * @throws GeometryDataException if the source cannot be read.
     * @throws IOException           if an I/O error occurs.
     */
    private List<DataChunk> readSource() throws NotAvailableException, GeometryDataException, IOException {
        final var result = new ArrayList<DataChunk>();
        do {
            result.add(source.next());
            writer.ignoreTextureValidation = true;
        } while (source.hasNext());
        return result;
    }
}
