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

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests of {@link TextBuffer}.
 */
class TextBufferTest {

    /**
     * Capacity of a new buffer.
     */
    private static final int INITIAL_CAPACITY = 128;

    /**
     * Largest capacity kept when the buffer is cleared.
     */
    private static final int MAX_RETAINED_CAPACITY = 64 * 1024;

    /**
     * Text containing only ASCII characters.
     */
    private static final String ASCII_TEXT = "v 1.0 -2.5 3e4";

    /**
     * Text containing characters encoded with several bytes.
     */
    private static final String NON_ASCII_TEXT = "material \u00e1\u20ac";

    /**
     * Start of the first range appended from a longer text.
     */
    private static final int FIRST_OFFSET = 1;

    /**
     * Start of the second range appended from a longer text.
     */
    private static final int SECOND_OFFSET = 4;

    /**
     * Length of the ranges appended from a longer text.
     */
    private static final int RANGE_LENGTH = 2;

    /**
     * A byte which is never valid in UTF-8.
     */
    private static final byte MALFORMED_BYTE = (byte) 0xff;

    /**
     * A new buffer is empty, ASCII and has the initial capacity.
     */
    @Test
    void constructor_whenCalled_createsEmptyBuffer() {
        final var buffer = new TextBuffer();

        assertEquals(0, buffer.length());
        assertTrue(buffer.isAscii());
        assertEquals("", buffer.toString());
        assertEquals(INITIAL_CAPACITY, buffer.array().length);
    }

    /**
     * Appended bytes are stored in order.
     */
    @Test
    void append_whenSingleBytes_storesThem() {
        final var buffer = new TextBuffer();
        final var bytes = bytes(ASCII_TEXT);

        for (final var value : bytes) {
            buffer.append(value);
        }

        assertEquals(bytes.length, buffer.length());
        assertArrayEquals(bytes, Arrays.copyOf(buffer.array(), buffer.length()));
        assertEquals(ASCII_TEXT, buffer.toString());
        assertTrue(buffer.isAscii());
    }

    /**
     * Only the requested range is appended, after the previous content.
     */
    @Test
    void append_whenRange_appendsOnlyRange() {
        final var buffer = new TextBuffer();
        final var bytes = bytes("abcdef");

        buffer.append(bytes, FIRST_OFFSET, RANGE_LENGTH);
        buffer.append(bytes, SECOND_OFFSET, RANGE_LENGTH);

        assertEquals("bcef", buffer.toString());
    }

    /**
     * Appending single bytes beyond the capacity doubles it and keeps the
     * content.
     */
    @Test
    void append_whenSingleByteExceedsCapacity_doublesCapacity() {
        final var buffer = new TextBuffer();
        final var text = "x".repeat(INITIAL_CAPACITY) + "y";

        for (final var value : bytes(text)) {
            buffer.append(value);
        }

        assertEquals(2 * INITIAL_CAPACITY, buffer.array().length);
        assertEquals(text, buffer.toString());
    }

    /**
     * Appending a range much larger than the capacity grows enough to hold it.
     */
    @Test
    void append_whenRangeExceedsDoubleCapacity_growsToRequiredCapacity() {
        final var buffer = new TextBuffer();
        final var text = "x".repeat(3 * INITIAL_CAPACITY);
        final var bytes = bytes(text);

        buffer.append(bytes, 0, bytes.length);

        assertEquals(bytes.length, buffer.array().length);
        assertEquals(text, buffer.toString());
    }

    /**
     * A non ASCII single byte makes the buffer non ASCII, even if ASCII bytes
     * follow.
     */
    @Test
    void isAscii_whenNonAsciiByteAppended_returnsFalse() {
        final var buffer = new TextBuffer();

        buffer.append(MALFORMED_BYTE);
        buffer.append((byte) 'a');

        assertFalse(buffer.isAscii());
    }

    /**
     * A range containing non ASCII bytes makes the buffer non ASCII, even if
     * ASCII ranges follow.
     */
    @Test
    void isAscii_whenNonAsciiRangeAppended_returnsFalse() {
        final var buffer = new TextBuffer();
        final var nonAscii = bytes(NON_ASCII_TEXT);
        final var ascii = bytes(ASCII_TEXT);

        buffer.append(nonAscii, 0, nonAscii.length);
        buffer.append(ascii, 0, ascii.length);

        assertFalse(buffer.isAscii());
    }

    /**
     * Non ASCII bytes outside the appended range are ignored.
     */
    @Test
    void isAscii_whenNonAsciiBytesOutsideRange_returnsTrue() {
        final var buffer = new TextBuffer();
        final var bytes = new byte[]{MALFORMED_BYTE, 'a', MALFORMED_BYTE};

        buffer.append(bytes, 1, 1);

        assertTrue(buffer.isAscii());
    }

    /**
     * Text is decoded as UTF-8.
     */
    @Test
    void toString_whenUtf8Bytes_decodesText() {
        final var buffer = new TextBuffer();
        final var bytes = bytes(NON_ASCII_TEXT);

        buffer.append(bytes, 0, bytes.length);

        assertEquals(NON_ASCII_TEXT, buffer.toString());
    }

    /**
     * Malformed bytes are decoded as the replacement character.
     */
    @Test
    void toString_whenMalformedBytes_returnsReplacementCharacter() {
        final var buffer = new TextBuffer();

        buffer.append((byte) 'a');
        buffer.append(MALFORMED_BYTE);
        buffer.append((byte) 'b');

        assertEquals("a\ufffdb", buffer.toString());
    }

    /**
     * A range outside the source array is rejected and nothing is appended.
     */
    @Test
    void append_whenRangeOutOfBounds_throwsIndexOutOfBoundsException() {
        final var buffer = new TextBuffer();
        final var bytes = bytes("abc");

        assertThrows(IndexOutOfBoundsException.class, () -> buffer.append(bytes, -1, 1));
        assertThrows(IndexOutOfBoundsException.class, () -> buffer.append(bytes, 0, -1));
        assertThrows(IndexOutOfBoundsException.class, () -> buffer.append(bytes, 2, 2));
        assertEquals(0, buffer.length());
    }

    /**
     * A null source array is rejected.
     */
    @Test
    void append_whenSourceIsNull_throwsNullPointerException() {
        final var buffer = new TextBuffer();

        assertThrows(NullPointerException.class, () -> buffer.append(null, 0, 0));
    }

    /**
     * Clearing removes the content and resets the ASCII flag.
     */
    @Test
    void clear_whenBufferHasContent_emptiesBuffer() {
        final var buffer = new TextBuffer();
        buffer.append(MALFORMED_BYTE);

        buffer.clear();

        assertEquals(0, buffer.length());
        assertTrue(buffer.isAscii());
        assertEquals("", buffer.toString());
    }

    /**
     * A capacity of up to 64 KB is reused after clearing.
     */
    @Test
    void clear_whenCapacityNotExceeded_keepsArray() {
        final var buffer = new TextBuffer();
        buffer.append(new byte[MAX_RETAINED_CAPACITY], 0, MAX_RETAINED_CAPACITY);
        final var array = buffer.array();

        buffer.clear();

        assertSame(array, buffer.array());
    }

    /**
     * A capacity over 64 KB is released when clearing.
     */
    @Test
    void clear_whenCapacityExceeded_restoresInitialCapacity() {
        final var buffer = new TextBuffer();
        buffer.append(new byte[MAX_RETAINED_CAPACITY + 1], 0, MAX_RETAINED_CAPACITY + 1);

        buffer.clear();

        assertEquals(INITIAL_CAPACITY, buffer.array().length);
    }

    /**
     * Encodes a text as UTF-8.
     *
     * @param text text to be encoded.
     * @return encoded bytes.
     */
    private static byte[] bytes(final String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }
}
