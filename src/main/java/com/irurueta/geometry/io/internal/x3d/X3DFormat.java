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
package com.irurueta.geometry.io.internal.x3d;

import com.irurueta.geometry.io.internal.core.XmlHeads;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * Detects VRML and X3D files, and their encoding, from their leading bytes.
 */
public final class X3DFormat {

    /**
     * Number of bytes that are examined to detect the encoding of a file.
     */
    public static final int HEAD_SIZE = 16 * 1024;

    /**
     * Name of the root element of the XML encoding.
     */
    private static final String XML_ROOT = "X3D";

    /**
     * Start of the first line of the classic encoding of VRML 2.0.
     */
    private static final String VRML_2 = "#VRML V2";

    /**
     * Start of the first line of the classic encoding of X3D.
     */
    private static final String X3D_CLASSIC = "#X3D V";

    /**
     * Start of the first line of VRML 1.0.
     */
    private static final String VRML_1 = "#VRML V1";

    /**
     * Cookie that starts the binary encoding of X3D (EXI).
     */
    private static final String EXI_COOKIE = "$EXI";

    /**
     * Extension of the files of the binary encoding.
     */
    private static final String BINARY_EXTENSION = ".x3db";

    /**
     * Length of the UTF-8 byte order mark.
     */
    private static final int BOM_LENGTH = 3;

    /**
     * First byte of the UTF-8 byte order mark.
     */
    private static final int BOM_0 = 0xEF;

    /**
     * Second byte of the UTF-8 byte order mark.
     */
    private static final int BOM_1 = 0xBB;

    /**
     * Third byte of the UTF-8 byte order mark.
     */
    private static final int BOM_2 = 0xBF;

    /**
     * Mask to read a byte as unsigned.
     */
    private static final int BYTE_MASK = 0xFF;

    /**
     * Prevents instantiation.
     */
    private X3DFormat() {
    }

    /**
     * Indicates whether the leading bytes of a file, decompressed when it is gzip, are those of a VRML 2.0 or X3D
     * file. VRML 1.0 and the binary encoding are recognised too, so that loading them gives a clear error.
     *
     * @param head leading bytes of the file, decompressed.
     * @param name name of the file.
     * @return true if the file is recognised, false otherwise.
     */
    public static boolean isX3DHead(final byte[] head, final String name) {
        return kindOf(head, name) != Encoding.UNKNOWN;
    }

    /**
     * Finds the encoding of a file from its first bytes.
     *
     * @param head leading bytes of the file, decompressed.
     * @param name name of the file.
     * @return encoding, or {@link Encoding#UNKNOWN} if it is not a VRML or X3D file.
     */
    public static Encoding kindOf(final byte[] head, final String name) {
        final var bom = bomLength(head);
        final var text = new String(head, bom, head.length - bom, StandardCharsets.ISO_8859_1);
        if (text.startsWith(VRML_2) || text.startsWith(X3D_CLASSIC)) {
            return Encoding.CLASSIC;
        }
        if (text.startsWith(VRML_1)) {
            return Encoding.VRML_1;
        }
        if (text.startsWith(EXI_COOKIE)) {
            return Encoding.BINARY;
        }
        if (XML_ROOT.equals(XmlHeads.rootName(head))) {
            return Encoding.XML;
        }
        return name.toLowerCase(Locale.ROOT).endsWith(BINARY_EXTENSION) ? Encoding.BINARY : Encoding.UNKNOWN;
    }

    /**
     * Gets the length of the UTF-8 byte order mark at the start of some bytes.
     *
     * @param head leading bytes of a file.
     * @return 3 if there is a mark, 0 otherwise.
     */
    private static int bomLength(final byte[] head) {
        return head.length >= BOM_LENGTH && (head[0] & BYTE_MASK) == BOM_0 && (head[1] & BYTE_MASK) == BOM_1
                && (head[2] & BYTE_MASK) == BOM_2 ? BOM_LENGTH : 0;
    }

    /**
     * Encodings of the files that this loader recognises.
     */
    public enum Encoding {

        /**
         * Classic text encoding of VRML 2.0 and X3D.
         */
        CLASSIC,

        /**
         * XML encoding of X3D.
         */
        XML,

        /**
         * VRML 1.0, which is not supported.
         */
        VRML_1,

        /**
         * Binary encoding of X3D, which is not supported.
         */
        BINARY,

        /**
         * Not a VRML or X3D file.
         */
        UNKNOWN
    }
}
