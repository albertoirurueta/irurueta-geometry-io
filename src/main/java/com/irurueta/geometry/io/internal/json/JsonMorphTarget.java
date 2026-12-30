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
package com.irurueta.geometry.io.internal.json;

import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.internal.binary.BinaryV3Format;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Morph target of a chunk of a document, whose arrays of deltas are either held in the heap or staged in a file.
 *
 * @param name          name of the target, or null.
 * @param defaultWeight weight of the target in the rest pose, which is finite.
 * @param positions     deltas of the positions, or null.
 * @param normals       deltas of the normals, or null.
 * @param <T>           type of the arrays of deltas.
 */
record JsonMorphTarget<T>(String name, double defaultWeight, T positions, T normals) {

    /**
     * Keys of a morph target that cannot be repeated.
     */
    private static final Set<String> KEYS = Set.of(JsonV2Format.KEY_NAME, JsonV2Format.KEY_DEFAULT_WEIGHT,
            JsonV2Format.KEY_POSITIONS, JsonV2Format.KEY_NORMALS);

    /**
     * Reads the array of morph targets of a chunk. Unknown members are skipped, and a missing default weight is zero.
     *
     * @param parser parser of the document, placed at the value of the member.
     * @param deltas reads an array of deltas, which the parser is placed at.
     * @param <T>    type of the arrays of deltas.
     * @return the morph targets.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if a morph target is not valid.
     */
    static <T> List<JsonMorphTarget<T>> parse(final JsonParser parser, final DeltaReader<T> deltas)
            throws IOException, GeometryDataException {
        final var result = new ArrayList<JsonMorphTarget<T>>();
        parser.beginArray();
        while (parser.hasNext()) {
            result.add(parseTarget(parser, deltas));
        }
        parser.endArray();
        return result;
    }

    /**
     * Reads a morph target.
     *
     * @param parser parser of the document.
     * @param deltas reads an array of deltas.
     * @param <T>    type of the arrays of deltas.
     * @return the morph target.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the morph target is not valid.
     */
    private static <T> JsonMorphTarget<T> parseTarget(final JsonParser parser, final DeltaReader<T> deltas)
            throws IOException, GeometryDataException {
        String name = null;
        var defaultWeight = 0.0;
        T positions = null;
        T normals = null;
        final var seen = new HashSet<String>();
        parser.beginObject();
        while (parser.hasNext()) {
            final var key = parser.nextName();
            AbstractJsonGeometryParser.checkRepeated(KEYS, seen, key);
            switch (key) {
                case JsonV2Format.KEY_NAME -> {
                    name = parser.nextString();
                    if (name.length() > BinaryV3Format.MAX_NAME_LENGTH) {
                        throw new GeometryDataException("The name is too long");
                    }
                }
                case JsonV2Format.KEY_DEFAULT_WEIGHT -> {
                    defaultWeight = parser.nextDouble();
                    if (!Double.isFinite(defaultWeight)) {
                        throw new GeometryDataException("The default weight is not finite");
                    }
                }
                case JsonV2Format.KEY_POSITIONS -> positions = deltas.read();
                case JsonV2Format.KEY_NORMALS -> normals = deltas.read();
                default -> parser.skipValue();
            }
        }
        parser.endObject();
        return new JsonMorphTarget<>(name, defaultWeight, positions, normals);
    }

    /**
     * Reader of an array of deltas.
     *
     * @param <T> type of the result.
     */
    @FunctionalInterface
    interface DeltaReader<T> {

        /**
         * Reads the array.
         *
         * @return the array, or its location.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the array is not valid.
         */
        T read() throws IOException, GeometryDataException;
    }
}
