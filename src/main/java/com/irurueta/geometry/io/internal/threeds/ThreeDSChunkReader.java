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
package com.irurueta.geometry.io.internal.threeds;

import com.irurueta.geometry.io.AbstractFileAccess;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.ThreeDSChunk;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Utility methods to walk the chunks of a 3D Studio (3DS) file and to validate their sizes. Every chunk is checked
 * against the end of its parent, so that a malformed file produces a {@link GeometryDataException} instead of reading
 * out of bounds. Positions and sizes are {@code long}, so files over 2 GB are supported.
 */
public final class ThreeDSChunkReader {

    /**
     * Size in bytes of the header of a chunk (16-bit identifier and 32-bit size).
     */
    static final int HEADER_SIZE = 6;

    /**
     * Maximum number of bytes of a name. Valid names are much shorter (10 bytes for objects, 16 for materials and 12
     * for file names), so a longer one means that the file is corrupt, and reading stops instead of keeping in memory
     * a name as long as its chunk.
     */
    static final int MAX_NAME_LENGTH = 1024;

    /**
     * Start of the messages that refer to a chunk by its position.
     */
    private static final String CHUNK_AT_POSITION = "Chunk at position ";

    /**
     * Size of the buffer used to read names.
     */
    private static final int NAME_BUFFER_SIZE = 64;

    /**
     * Constructor to prevent instantiation.
     */
    private ThreeDSChunkReader() {
    }

    /**
     * Reads the header of a child chunk at the current position of the file access, and leaves the file access right
     * after it.
     *
     * @param fileAccess file access to read from.
     * @param parentEnd  position where the parent chunk ends.
     * @return the header of the child chunk.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if fewer than {@link #HEADER_SIZE} bytes are left before the end of the parent, if
     *                               the size of the child is smaller than its header or if the child ends after its
     *                               parent.
     */
    public static ThreeDSChunk readChild(final AbstractFileAccess fileAccess, final long parentEnd)
            throws IOException, GeometryDataException {
        final var position = fileAccess.getPosition();
        if (parentEnd - position < HEADER_SIZE) {
            throw new GeometryDataException("Truncated chunk header at position " + position);
        }

        final var chunk = ThreeDSChunk.read(fileAccess);
        if (chunk.getSize() < HEADER_SIZE) {
            throw new GeometryDataException("Invalid chunk size " + chunk.getSize() + " at position " + position);
        }
        if (chunk.getEndStreamPosition() > parentEnd) {
            throw new GeometryDataException(CHUNK_AT_POSITION + position + " ends after its parent");
        }
        return chunk;
    }

    /**
     * Reads a zero-terminated name decoded as ISO-8859-1, so that every byte maps to a character. The file access is
     * left right after the zero byte.
     *
     * @param fileAccess file access to read from.
     * @param end        position where the enclosing chunk ends; the name cannot go beyond it.
     * @return the name, without the zero byte.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if {@code end} is reached without finding a zero byte, or if the name is longer
     *                               than {@link #MAX_NAME_LENGTH} bytes.
     */
    public static String readName(final AbstractFileAccess fileAccess, final long end)
            throws IOException, GeometryDataException {
        final var buffer = new byte[NAME_BUFFER_SIZE];
        final var builder = new StringBuilder();
        var position = fileAccess.getPosition();
        while (position < end) {
            final var length = (int) Math.min(NAME_BUFFER_SIZE, end - position);
            final var read = fileAccess.read(buffer, 0, length);
            if (read <= 0) {
                break;
            }

            for (var i = 0; i < read; i++) {
                if (buffer[i] == 0) {
                    builder.append(new String(buffer, 0, i, StandardCharsets.ISO_8859_1));
                    fileAccess.seek(position + i + 1);
                    return builder.toString();
                }
            }
            builder.append(new String(buffer, 0, read, StandardCharsets.ISO_8859_1));
            position += read;
            if (builder.length() > MAX_NAME_LENGTH) {
                throw new GeometryDataException("Name longer than " + MAX_NAME_LENGTH + " bytes before position "
                        + position);
            }
        }
        throw new GeometryDataException("Unterminated name before position " + end);
    }

    /**
     * Moves the file access to the end of the chunk.
     *
     * @param fileAccess file access to move.
     * @param chunk      chunk to skip.
     * @throws IOException if an I/O error occurs.
     */
    public static void skip(final AbstractFileAccess fileAccess, final ThreeDSChunk chunk) throws IOException {
        fileAccess.seek(chunk.getEndStreamPosition());
    }

    /**
     * Checks that the chunk has at least the required number of bytes left from the current position.
     *
     * @param fileAccess file access to get the current position from.
     * @param chunk      chunk being read.
     * @param required   number of bytes required.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if fewer than {@code required} bytes are left in the chunk.
     */
    static void require(final AbstractFileAccess fileAccess, final ThreeDSChunk chunk, final long required)
            throws IOException, GeometryDataException {
        final var position = fileAccess.getPosition();
        if (chunk.getEndStreamPosition() - position < required) {
            throw new GeometryDataException(CHUNK_AT_POSITION + chunk.getStartStreamPosition()
                    + " is too short: " + required + " bytes required at position " + position);
        }
    }
}
