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

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Objects;

/**
 * Reusable buffer of the bytes of a piece of text, such as a line or a token.
 * <p>
 * It lets text readers accumulate bytes and parse numbers directly from them,
 * creating a {@link String} only when one is needed, so that the same buffer is
 * reused for the whole file without producing garbage.
 * <p>
 * The buffer doubles its capacity when it is full. When {@link #clear()} is
 * called and the capacity has exceeded 64 KB, the buffer goes back to its
 * initial capacity, so that one very long line does not hold memory.
 * <p>
 * Instances are not thread safe.
 */
public final class TextBuffer {

    /**
     * Initial capacity in bytes, enough for the usual lines of text files.
     */
    private static final int INITIAL_CAPACITY = 128;

    /**
     * Largest capacity in bytes that is kept when the buffer is cleared.
     */
    private static final int MAX_RETAINED_CAPACITY = 64 * 1024;

    /**
     * Largest capacity reached by doubling. Some virtual machines cannot
     * allocate arrays of {@link Integer#MAX_VALUE} elements.
     */
    private static final int MAX_DOUBLED_CAPACITY = Integer.MAX_VALUE - 8;

    /**
     * Stored bytes. Only the first {@link #length} ones are valid.
     */
    private byte[] data = new byte[INITIAL_CAPACITY];

    /**
     * Number of bytes stored.
     */
    private int length;

    /**
     * Indicates whether all the stored bytes are ASCII.
     */
    private boolean ascii = true;

    /**
     * Removes all the bytes of this buffer.
     */
    public void clear() {
        if (data.length > MAX_RETAINED_CAPACITY) {
            data = new byte[INITIAL_CAPACITY];
        }
        length = 0;
        ascii = true;
    }

    /**
     * Appends one byte.
     *
     * @param value byte to be appended.
     * @throws ArithmeticException if the length would exceed
     *                             {@link Integer#MAX_VALUE}.
     */
    public void append(final byte value) {
        if (length == data.length) {
            grow(Math.addExact(length, 1));
        }
        data[length++] = value;
        // non ASCII bytes are negative when signed
        if (value < 0) {
            ascii = false;
        }
    }

    /**
     * Appends a range of bytes.
     *
     * @param source array containing the bytes to be appended.
     * @param offset position of the first byte to be appended.
     * @param count  number of bytes to be appended.
     * @throws NullPointerException      if source is null.
     * @throws IndexOutOfBoundsException if the range is not within source.
     * @throws ArithmeticException       if the length would exceed
     *                                   {@link Integer#MAX_VALUE}.
     */
    public void append(final byte[] source, final int offset, final int count) {
        Objects.checkFromIndexSize(offset, count, source.length);
        final var newLength = Math.addExact(length, count);
        if (newLength > data.length) {
            grow(newLength);
        }
        System.arraycopy(source, offset, data, length, count);
        length = newLength;

        for (var i = offset; ascii && i < offset + count; i++) {
            ascii = source[i] >= 0;
        }
    }

    /**
     * Gets the internal array of this buffer, without copying it. Only the first
     * {@link #length()} bytes are valid, and the array is only valid until this
     * buffer is modified.
     *
     * @return internal array of this buffer.
     */
    public byte[] array() {
        return data;
    }

    /**
     * Gets the number of bytes stored in this buffer.
     *
     * @return number of bytes stored.
     */
    public int length() {
        return length;
    }

    /**
     * Indicates whether all the bytes stored in this buffer are ASCII.
     *
     * @return true if all bytes are ASCII or the buffer is empty, false
     * otherwise.
     */
    public boolean isAscii() {
        return ascii;
    }

    /**
     * Decodes the stored bytes as UTF-8 text. Malformed input is replaced by
     * {@code U+FFFD}.
     *
     * @return decoded text.
     */
    @Override
    public String toString() {
        return new String(data, 0, length, StandardCharsets.UTF_8);
    }

    /**
     * Increases the capacity of this buffer, doubling it, or more if that is not
     * enough.
     *
     * @param requiredCapacity minimum capacity needed.
     */
    private void grow(final int requiredCapacity) {
        final var doubled = (int) Math.min(2L * data.length, MAX_DOUBLED_CAPACITY);
        data = Arrays.copyOf(data, Math.max(doubled, requiredCapacity));
    }
}
