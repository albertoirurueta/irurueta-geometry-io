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
package com.irurueta.geometry.io.internal.core;

import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.internal.json.JsonParser;
import java.io.IOException;

/**
 * Receives, by blocks, the bytes decoded from a base64 string by
 * {@link JsonParser#nextBase64(Base64Sink)}, so that a large string is never kept in memory.
 */
@FunctionalInterface
public interface Base64Sink {

    /**
     * Receives a block of decoded bytes. The array is reused by the caller, so the sink must copy what it needs
     * before returning.
     *
     * @param block  array containing the decoded bytes, starting at index 0.
     * @param length number of valid bytes in the block.
     * @throws IOException           if an I/O error occurs while consuming the bytes.
     * @throws GeometryDataException if the bytes are not acceptable.
     */
    void accept(byte[] block, int length) throws IOException, GeometryDataException;
}
