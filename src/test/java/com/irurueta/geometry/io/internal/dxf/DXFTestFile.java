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
package com.irurueta.geometry.io.internal.dxf;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Builds the content of DXF files for tests from text with one group for each line (the code, a space and the value),
 * which is encoded as a text DXF file or as a binary one with codes of 1 or 2 bytes, so that the same content can be
 * read in every encoding. It is a support class of the DXF tests.
 */
public final class DXFTestFile {

    /**
     * Type of the values that are doubles, as {@link DXFGroupReader#typeOf(int)} gives it.
     */
    private static final int TYPE_DOUBLE = 1;

    /**
     * Type of the values that are 16-bit integers.
     */
    private static final int TYPE_SHORT = 2;

    /**
     * Type of the values that are 32-bit integers.
     */
    private static final int TYPE_INT = 3;

    /**
     * Type of the values that are 64-bit integers.
     */
    private static final int TYPE_LONG = 4;

    /**
     * Type of the values that are one byte.
     */
    private static final int TYPE_BYTE = 5;

    /**
     * Type of the values that are chunks of binary data.
     */
    private static final int TYPE_CHUNK = 6;

    /**
     * Number of bytes of a 16-bit integer.
     */
    private static final int SHORT_BYTES = 2;

    /**
     * Number of bytes of a 32-bit integer.
     */
    private static final int INT_BYTES = 4;

    /**
     * Number of bytes of a 64-bit integer or a double.
     */
    private static final int LONG_BYTES = 8;

    /**
     * Mask of a byte.
     */
    private static final int BYTE_MASK = 0xFF;

    /**
     * Code that, in files with codes of 1 byte, announces a code of 2 bytes.
     */
    private static final int ESCAPE = 255;

    /**
     * Radix of the digits of a chunk of binary data.
     */
    private static final int HEX = 16;

    /**
     * Number of hexadecimal digits of a byte.
     */
    private static final int HEX_DIGITS = 2;

    /**
     * Groups.
     */
    private final List<Group> groups = new ArrayList<>();

    /**
     * Constructor.
     *
     * @param text one group for each line: the code, a space and the value.
     */
    private DXFTestFile(final String text) {
        for (final var line : text.split("\\R")) {
            final var stripped = line.strip();
            if (stripped.isEmpty()) {
                continue;
            }
            final var space = stripped.indexOf(' ');
            final var code = Integer.parseInt(space < 0 ? stripped : stripped.substring(0, space));
            final var raw = space < 0 ? "" : stripped.substring(space + 1).strip();
            groups.add(new Group(code, raw, valueOf(code, raw)));
        }
    }

    /**
     * Creates a file.
     *
     * @param parts pieces of text with one group for each line, which are joined.
     * @return the file.
     */
    public static DXFTestFile of(final String... parts) {
        return new DXFTestFile(String.join("\n", parts));
    }

    /**
     * Builds a {@code 3DFACE}.
     *
     * @param layer  name of the layer.
     * @param points x, y and z of each corner (3 or 4 corners).
     * @return the groups, as text.
     */
    public static String face(final String layer, final double[] points) {
        final var text = new StringBuilder("0 3DFACE\n8 ").append(layer).append('\n');
        for (var i = 0; i < points.length / 3; i++) {
            text.append(10 + i).append(' ').append(points[3 * i]).append('\n')
                    .append(20 + i).append(' ').append(points[3 * i + 1]).append('\n')
                    .append(30 + i).append(' ').append(points[3 * i + 2]).append('\n');
        }
        return text.toString();
    }

    /**
     * Encodes the groups.
     *
     * @param encoding encoding.
     * @return bytes of the file.
     */
    public byte[] encode(final Encoding encoding) {
        final var out = new ByteArrayOutputStream();
        if (encoding == Encoding.TEXT) {
            for (final var group : groups) {
                out.writeBytes(("  " + group.code() + "\r\n" + group.raw() + "\r\n").getBytes(StandardCharsets.UTF_8));
            }
        } else {
            out.writeBytes(DXFGroupReader.SENTINEL);
            for (final var group : groups) {
                encodeBinary(out, group, encoding == Encoding.BINARY_WIDE);
            }
        }
        return out.toByteArray();
    }

    /**
     * Writes the file.
     *
     * @param directory directory.
     * @param name      name of the file.
     * @param encoding  encoding.
     * @return the file.
     * @throws IOException if the file cannot be written.
     */
    public File write(final Path directory, final String name, final Encoding encoding) throws IOException {
        final var file = directory.resolve(name).toFile();
        Files.write(file.toPath(), encode(encoding));
        return file;
    }

    /**
     * Builds an {@code INSERT}, in the layer 0.
     *
     * @param block name of the block.
     * @param point point.
     * @param extra more groups, as text.
     * @return the groups, as text.
     */
    static String insert(final String block, final double[] point, final String... extra) {
        return "0 INSERT\n8 0\n2 " + block + "\n10 " + point[0] + "\n20 " + point[1] + "\n30 " + point[2] + "\n"
                + String.join("\n", extra) + "\n";
    }

    /**
     * Builds a block with its base point.
     *
     * @param name name of the block.
     * @param base base point.
     * @param body entities of the block, as text.
     * @return the groups, as text.
     */
    static String block(final String name, final double[] base, final String body) {
        return "0 BLOCK\n8 0\n2 " + name + "\n70 0\n10 " + base[0] + "\n20 " + base[1] + "\n30 " + base[2] + "\n"
                + body + "\n0 ENDBLK\n";
    }

    /**
     * Gets the number of groups.
     *
     * @return number of groups.
     */
    int size() {
        return groups.size();
    }

    /**
     * Converts the text of a value to the type of its code.
     *
     * @param code group code.
     * @param raw  text.
     * @return value.
     */
    private static Object valueOf(final int code, final String raw) {
        final var type = DXFGroupReader.typeOf(code);
        if (type == TYPE_DOUBLE) {
            return Double.parseDouble(raw);
        } else if (type == TYPE_SHORT || type == TYPE_INT || type == TYPE_LONG || type == TYPE_BYTE) {
            return Long.parseLong(raw);
        } else if (type == TYPE_CHUNK) {
            final var bytes = new byte[raw.length() / HEX_DIGITS];
            for (var i = 0; i < bytes.length; i++) {
                bytes[i] = (byte) Integer.parseInt(raw.substring(HEX_DIGITS * i, HEX_DIGITS * (i + 1)), HEX);
            }
            return bytes;
        }
        return raw;
    }

    /**
     * Encodes a group in binary.
     *
     * @param out   destination.
     * @param group group.
     * @param wide  whether codes have 2 bytes.
     */
    private static void encodeBinary(final ByteArrayOutputStream out, final Group group, final boolean wide) {
        final var code = group.code();
        if (wide || code >= ESCAPE) {
            if (!wide) {
                out.write(ESCAPE);
            }
            out.write(code & BYTE_MASK);
            out.write(code >> Byte.SIZE);
        } else {
            out.write(code);
        }
        final var buffer = ByteBuffer.allocate(LONG_BYTES).order(ByteOrder.LITTLE_ENDIAN);
        final var type = DXFGroupReader.typeOf(code);
        final var value = group.value();
        if (type == TYPE_CHUNK) {
            final var bytes = (byte[]) value;
            out.write(bytes.length);
            out.writeBytes(bytes);
        } else if (type == TYPE_DOUBLE) {
            buffer.putDouble((Double) value);
            out.write(buffer.array(), 0, LONG_BYTES);
        } else if (type == TYPE_SHORT) {
            buffer.putShort(((Long) value).shortValue());
            out.write(buffer.array(), 0, SHORT_BYTES);
        } else if (type == TYPE_INT) {
            buffer.putInt(((Long) value).intValue());
            out.write(buffer.array(), 0, INT_BYTES);
        } else if (type == TYPE_LONG) {
            buffer.putLong((Long) value);
            out.write(buffer.array(), 0, LONG_BYTES);
        } else if (type == TYPE_BYTE) {
            out.write(((Long) value).intValue());
        } else {
            out.writeBytes(String.valueOf(value).getBytes(StandardCharsets.UTF_8));
            out.write(0);
        }
    }

    /**
     * Encodings of a DXF file.
     */
    public enum Encoding {
        /**
         * Pairs of lines.
         */
        TEXT,
        /**
         * Binary with codes of 1 byte.
         */
        BINARY_NARROW,
        /**
         * Binary with codes of 2 bytes.
         */
        BINARY_WIDE
    }

    /**
     * Group of a file.
     *
     * @param code  group code.
     * @param raw   text of the value.
     * @param value value of the type of the code.
     */
    private record Group(int code, String raw, Object value) {
    }
}
