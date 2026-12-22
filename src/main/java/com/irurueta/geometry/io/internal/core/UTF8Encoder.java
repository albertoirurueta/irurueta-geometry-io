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
package com.irurueta.geometry.io.internal.core;

/**
 * Encodes code points as UTF-8 without allocating, so that the writers that stream text through their own
 * buffers share the encoding.
 * <p>
 * It is a local implementation because {@code String.getBytes} allocates an array for each text, which is not
 * acceptable in the hot paths of the writers.
 */
public final class UTF8Encoder {

    /**
     * Maximum number of bytes of a code point.
     */
    public static final int MAX_BYTES = 4;

    /**
     * Number of bytes of a code point in the basic multilingual plane that is not in the two bytes range.
     */
    private static final int THREE_BYTES = 3;

    /**
     * Code points below this limit use one byte.
     */
    private static final int ONE_BYTE_LIMIT = 0x80;

    /**
     * Code points below this limit use two bytes.
     */
    private static final int TWO_BYTES_LIMIT = 0x800;

    /**
     * Code points below this limit use three bytes.
     */
    private static final int THREE_BYTES_LIMIT = 0x10000;

    /**
     * Number of payload bits of a continuation byte.
     */
    private static final int CONTINUATION_BITS = 6;

    /**
     * Mask of the payload of a continuation byte.
     */
    private static final int CONTINUATION_MASK = 0x3F;

    /**
     * Mark of a continuation byte.
     */
    private static final int CONTINUATION_MARK = 0x80;

    /**
     * Mark of the first byte of a two bytes sequence.
     */
    private static final int TWO_BYTES_MARK = 0xC0;

    /**
     * Mark of the first byte of a three bytes sequence.
     */
    private static final int THREE_BYTES_MARK = 0xE0;

    /**
     * Mark of the first byte of a four bytes sequence.
     */
    private static final int FOUR_BYTES_MARK = 0xF0;

    /**
     * Bits of three continuation bytes.
     */
    private static final int THREE_CONTINUATIONS_BITS = 3 * CONTINUATION_BITS;

    /**
     * Bits of two continuation bytes.
     */
    private static final int TWO_CONTINUATIONS_BITS = 2 * CONTINUATION_BITS;

    /**
     * Constructor to prevent instantiation.
     */
    private UTF8Encoder() {
    }

    /**
     * Encodes a code point.
     *
     * @param codePoint code point that is not a surrogate.
     * @param target    array where bytes are stored, with at least {@link #MAX_BYTES} positions.
     * @return number of bytes stored.
     */
    public static int encode(final int codePoint, final byte[] target) {
        if (codePoint < ONE_BYTE_LIMIT) {
            target[0] = (byte) codePoint;
            return 1;
        } else if (codePoint < TWO_BYTES_LIMIT) {
            target[0] = (byte) (TWO_BYTES_MARK | codePoint >> CONTINUATION_BITS);
            target[1] = (byte) (CONTINUATION_MARK | codePoint & CONTINUATION_MASK);
            return 2;
        } else if (codePoint < THREE_BYTES_LIMIT) {
            target[0] = (byte) (THREE_BYTES_MARK | codePoint >> TWO_CONTINUATIONS_BITS);
            target[1] = (byte) (CONTINUATION_MARK | codePoint >> CONTINUATION_BITS & CONTINUATION_MASK);
            target[2] = (byte) (CONTINUATION_MARK | codePoint & CONTINUATION_MASK);
            return THREE_BYTES;
        } else {
            target[0] = (byte) (FOUR_BYTES_MARK | codePoint >> THREE_CONTINUATIONS_BITS);
            target[1] = (byte) (CONTINUATION_MARK | codePoint >> TWO_CONTINUATIONS_BITS & CONTINUATION_MASK);
            target[2] = (byte) (CONTINUATION_MARK | codePoint >> CONTINUATION_BITS & CONTINUATION_MASK);
            target[THREE_BYTES] = (byte) (CONTINUATION_MARK | codePoint & CONTINUATION_MASK);
            return MAX_BYTES;
        }
    }
}
