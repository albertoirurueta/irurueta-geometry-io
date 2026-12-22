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
package com.irurueta.geometry.io.internal.dxf;

import java.nio.charset.StandardCharsets;

/**
 * Detects DXF files from their leading bytes.
 */
public final class DXFFormat {

    /**
     * Group code of a comment.
     */
    private static final String COMMENT_CODE = "999";

    /**
     * Group code of the start of an entity or a section.
     */
    private static final String START_CODE = "0";

    /**
     * Value of the group that starts a section.
     */
    private static final String SECTION = "SECTION";

    /**
     * Prevents instantiation.
     */
    private DXFFormat() {
    }

    /**
     * Indicates whether leading bytes of a file are those of a DXF file: the sentinel of the binary encoding, or the
     * group {@code 0} with the value {@code SECTION} (as pairs of lines), after optional comments (group 999).
     *
     * @param head   leading bytes of the file.
     * @param length number of valid bytes in {@code head}.
     * @return true if the bytes are those of a DXF file, false otherwise.
     */
    public static boolean isDxfHead(final byte[] head, final int length) {
        final var sentinel = DXFGroupReader.SENTINEL;
        if (length >= sentinel.length) {
            var same = true;
            for (var i = 0; i < sentinel.length && same; i++) {
                same = head[i] == sentinel[i];
            }
            if (same) {
                return true;
            }
        }
        final var lines = new String(head, 0, length, StandardCharsets.ISO_8859_1).split("\\R", -1);
        var i = 0;
        // the last line may be cut by the end of the head
        while (i + 1 < lines.length) {
            final var code = lines[i].strip();
            if (COMMENT_CODE.equals(code)) {
                i += 2;
            } else {
                return START_CODE.equals(code) && SECTION.equals(lines[i + 1].strip());
            }
        }
        return false;
    }
}
