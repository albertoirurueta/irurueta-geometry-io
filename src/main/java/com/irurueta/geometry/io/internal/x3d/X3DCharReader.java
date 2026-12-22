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
package com.irurueta.geometry.io.internal.x3d;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;

/**
 * Reads the characters of a UTF-8 stream of X3D (text or XML) one by one, through a buffer of fixed size, with one
 * character of look ahead. The byte order mark is skipped.
 */
final class X3DCharReader {

    /**
     * Value returned at the end of the stream.
     */
    static final int END = -1;

    /**
     * Default number of characters of the buffer.
     */
    static final int DEFAULT_BUFFER_SIZE = 8192;

    /**
     * Byte order mark, as a character.
     */
    private static final char BYTE_ORDER_MARK = '\uFEFF';

    /**
     * Source of characters.
     */
    private final Reader reader;

    /**
     * Buffer.
     */
    private final char[] buffer;

    /**
     * Number of valid characters of the buffer.
     */
    private int length;

    /**
     * Index of the next character of the buffer.
     */
    private int position;

    /**
     * Indicates whether the end of the stream has been reached.
     */
    private boolean ended;

    /**
     * Indicates whether the first character has been read.
     */
    private boolean started;

    /**
     * Constructor.
     *
     * @param in         stream, which is not closed.
     * @param bufferSize number of characters of the buffer, at least 1.
     * @throws IllegalArgumentException if the size is not positive.
     */
    X3DCharReader(final InputStream in, final int bufferSize) {
        if (bufferSize < 1) {
            throw new IllegalArgumentException("the buffer needs at least 1 character");
        }
        this.reader = new InputStreamReader(in, StandardCharsets.UTF_8);
        this.buffer = new char[bufferSize];
    }

    /**
     * Gets the next character without consuming it.
     *
     * @return the character, or {@link #END}.
     * @throws IOException if an I/O error occurs.
     */
    int peek() throws IOException {
        if (position >= length && !fill()) {
            return END;
        }
        return buffer[position];
    }

    /**
     * Consumes the next character.
     *
     * @return the character, or {@link #END}.
     * @throws IOException if an I/O error occurs.
     */
    int read() throws IOException {
        if (position >= length && !fill()) {
            return END;
        }
        return buffer[position++];
    }

    /**
     * Fills the buffer.
     *
     * @return true if there is at least one character.
     * @throws IOException if an I/O error occurs.
     */
    private boolean fill() throws IOException {
        while (!ended) {
            final var n = reader.read(buffer, 0, buffer.length);
            if (n < 0) {
                ended = true;
                length = 0;
                position = 0;
                return false;
            }
            position = 0;
            length = n;
            if (!started && n > 0) {
                started = true;
                if (buffer[0] == BYTE_ORDER_MARK) {
                    position = 1;
                }
            }
            if (position < length) {
                return true;
            }
        }
        return false;
    }
}
