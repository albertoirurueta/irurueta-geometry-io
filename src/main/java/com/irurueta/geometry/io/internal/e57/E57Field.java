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
package com.irurueta.geometry.io.internal.e57;

/**
 * Field of the prototype of the points of an E57 scan (a record of a compressed vector).
 * A floating point field holds whole 32 or 64-bit values. An integer field, scaled or not, is packed with the
 * bits needed for {@code maximum - minimum}, as {@code value - minimum}.
 *
 * @param name            name of the field, with the prefix of its extension when it has one (e.g.
 *                        {@code cartesianX} or {@code nor:normalX}).
 * @param kind            kind of the field.
 * @param doublePrecision true for 64-bit floats. Only meaningful for {@link Kind#FLOAT}.
 * @param minimum         minimum of the stored integers. Not used for {@link Kind#FLOAT}.
 * @param maximum         maximum of the stored integers. Not used for {@link Kind#FLOAT}.
 * @param scale           scale of a {@link Kind#SCALED_INTEGER}: value = integer * scale + offset.
 * @param offset          offset of a {@link Kind#SCALED_INTEGER}.
 */
public record E57Field(String name, Kind kind, boolean doublePrecision, long minimum, long maximum, double scale,
                double offset) {

    /**
     * Number of bits of a single precision float.
     */
    private static final int SINGLE_BITS = 32;

    /**
     * Number of bits of a double precision float.
     */
    private static final int DOUBLE_BITS = 64;

    /**
     * Kinds of fields supported.
     */
    public enum Kind {
        /**
         * IEEE 754 float, single or double precision.
         */
        FLOAT,

        /**
         * Integer between a minimum and a maximum.
         */
        INTEGER,

        /**
         * Integer between a minimum and a maximum, with a scale and an offset.
         */
        SCALED_INTEGER
    }

    /**
     * Gets the number of bits of a packed value.
     *
     * @return 32 or 64 for floats, otherwise the bits needed for {@code maximum - minimum} (0 when both are equal).
     */
    int bits() {
        if (kind == Kind.FLOAT) {
            return doublePrecision ? DOUBLE_BITS : SINGLE_BITS;
        }
        return Long.SIZE - Long.numberOfLeadingZeros(maximum - minimum);
    }
}
