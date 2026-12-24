/*
 * Copyright (C) 2012 Alberto Irurueta Carro (alberto@irurueta.com)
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

import com.irurueta.geometry.io.internal.usd.USDLayerWriter;
import com.irurueta.geometry.io.internal.usd.USDNames;

import java.io.IOException;
import java.util.Set;

/**
 * Writes chunks into a USD layer with {@code USDChunkWriter}, which only this package can use, for the tests of the
 * other packages.
 */
public final class USDTestChunkWriter {

    /**
     * Writer of chunks of the library.
     */
    private final USDChunkWriter writer;

    /**
     * Constructor.
     *
     * @param layer layer where chunks are written.
     * @param names names used in the layer.
     */
    public USDTestChunkWriter(final USDLayerWriter layer, final USDNames.Unique names) {
        writer = new USDChunkWriter(layer, names);
    }

    /**
     * Writes a chunk.
     *
     * @param chunk        chunk to write.
     * @param materialPath path of the material bound to the chunk, or null.
     * @param doubleSided  true if the faces are seen from both sides.
     * @param colorFactor  factor applied to the colors, or null.
     * @return features of the chunk that are lost.
     * @throws GeometryDataException if the chunk is not valid.
     * @throws IOException           if the layer cannot be written.
     */
    public Set<GeometryFeature> writeChunk(final DataChunk chunk, final String materialPath, final boolean doubleSided,
                                           final float[] colorFactor) throws GeometryDataException, IOException {
        return writer.writeChunk(chunk, materialPath, doubleSided, colorFactor);
    }
}
