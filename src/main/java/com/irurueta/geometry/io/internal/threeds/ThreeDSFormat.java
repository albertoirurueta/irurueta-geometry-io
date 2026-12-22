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
package com.irurueta.geometry.io.internal.threeds;

import com.irurueta.geometry.io.ThreeDSChunk;

/**
 * Detects 3DS files from their leading bytes.
 */
public final class ThreeDSFormat {

    /**
     * Number of bytes of the head of a file that are needed to detect the format: the header of the first chunk and
     * the header of its first child.
     */
    public static final int HEAD_SIZE = 2 * ThreeDSChunkReader.HEADER_SIZE;

    /**
     * Number of bytes of the identifier of a chunk.
     */
    private static final int ID_BYTES = 2;

    /**
     * Mask to read the unsigned value of a byte.
     */
    private static final int BYTE_MASK = 0xff;

    /**
     * Number of bits of a byte.
     */
    private static final int BYTE_BITS = 8;

    /**
     * Prevents instantiation.
     */
    private ThreeDSFormat() {
    }

    /**
     * Indicates whether leading bytes of a file are those of a 3DS file: the first chunk is {@code M3DMAGIC}, its
     * size is at least the size of a header and at most the length of the file, and, when it has room for a child,
     * the first child is {@code M3D_VERSION}, {@code MDATA} or {@code KFDATA}.
     *
     * @param head       leading bytes of the file.
     * @param length     number of valid bytes in {@code head}.
     * @param fileLength length of the file in bytes.
     * @return true if the bytes are those of a 3DS file, false otherwise.
     */
    public static boolean isThreeDSHead(final byte[] head, final int length, final long fileLength) {
        final var header = ThreeDSChunkReader.HEADER_SIZE;
        if (length < header || readId(head, 0) != ThreeDSChunk.M3DMAGIC) {
            return false;
        }
        final var size = readSize(head);
        if (size < header || size > fileLength) {
            return false;
        }
        if (size < HEAD_SIZE) {
            return true;
        }
        if (length < HEAD_SIZE) {
            return false;
        }
        final var childId = readId(head, header);
        return childId == ThreeDSChunk.M3D_VERSION || childId == ThreeDSChunk.MDATA
                || childId == ThreeDSChunk.KFDATA;
    }

    /**
     * Reads the identifier of a chunk.
     *
     * @param head   bytes to read from.
     * @param offset offset of the identifier.
     * @return identifier of the chunk.
     */
    private static int readId(final byte[] head, final int offset) {
        return (head[offset] & BYTE_MASK) | ((head[offset + 1] & BYTE_MASK) << BYTE_BITS);
    }

    /**
     * Reads the size of the first chunk of the head.
     *
     * @param head bytes to read from.
     * @return size of the chunk.
     */
    private static long readSize(final byte[] head) {
        var size = 0L;
        for (var i = Integer.BYTES - 1; i >= 0; i--) {
            size = (size << BYTE_BITS) | (head[ID_BYTES + i] & BYTE_MASK);
        }
        return size;
    }
}
