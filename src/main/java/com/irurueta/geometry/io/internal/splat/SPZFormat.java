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
package com.irurueta.geometry.io.internal.splat;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Detects SPZ files from their leading decompressed bytes.
 */
public final class SPZFormat {

    /**
     * Magic number of the files, as a little endian integer ({@code NGSP}).
     */
    public static final int MAGIC = 0x5053474E;

    /**
     * Prevents instantiation.
     */
    private SPZFormat() {
    }

    /**
     * Indicates whether some leading bytes, decompressed, start with the SPZ magic number.
     *
     * @param head leading bytes of the decompressed content.
     * @return true if the first 4 bytes are the magic number.
     */
    public static boolean isSpzMagic(final byte[] head) {
        return head != null && head.length >= Integer.BYTES
                && ByteBuffer.wrap(head).order(ByteOrder.LITTLE_ENDIAN).getInt() == MAGIC;
    }
}
