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
package com.irurueta.geometry.io.internal.usd;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntFunction;

/**
 * Test helper that decodes a crate (USDC) file as OpenUSD's {@code crateFile.cpp} reads it: the header, the table of
 * contents and the six structural sections ({@code TOKENS}, {@code STRINGS}, {@code FIELDS}, {@code FIELDSETS},
 * {@code PATHS} and {@code SPECS}). It gives the specs with their fields and the values they hold, whatever the
 * writer that produced the file. It is a prototype: the whole file and all its values are kept in memory.
 * <p>
 * Versions 0.4.0 and 0.7.0 to 0.12.0 are accepted. Versions 0.5.0 and 0.6.0 and later ones are rejected, because no
 * file was available to check them. Non-empty arrays of a 0.4.0 file are not decoded for the same reason.
 * <p>
 * Decoded values are:
 * <ul>
 * <li>{@link Boolean}, {@link Integer} ({@code int} and {@code uchar}), {@link Long} ({@code uint}, {@code int64}
 * and {@code uint64}), {@link Float} ({@code half} and {@code float}), {@link Double} ({@code double} and
 * {@code timecode}) and {@link String} (tokens, strings, asset paths, specifiers and variabilities, the last two
 * by name).</li>
 * <li>{@code float[]}, {@code double[]} and {@code int[]} for vectors, quaternions (stored as i, j, k, real),
 * matrices and their arrays (components are consecutive; half components are widened to {@code float}).</li>
 * <li>{@code boolean[]}, {@code int[]}, {@code long[]}, {@code float[]}, {@code double[]} and {@code String[]} for
 * arrays.</li>
 * <li>{@link List} for vectors of tokens, strings, paths ({@code String}) and {@code double[]} for vectors of
 * doubles, {@link ListOp} for lists of tokens, strings, paths and integers, and {@link Map} for dictionaries.</li>
 * <li>{@link TimeSamples} and {@link ValueBlock}.</li>
 * </ul>
 * Any other type, such as references, payloads, variant selections, layer offsets, relocates, path expressions or
 * splines, is given as {@link Unsupported}, so that the structure of the file is still read.
 */
public final class USDCTestReader {

    /**
     * Type of a spec: prim.
     */
    public static final int SPEC_PRIM = 6;

    /**
     * Number of bytes of the header.
     */
    static final int HEADER_SIZE = 88;

    /**
     * Type of a value: {@code bool}.
     */
    static final int TYPE_BOOL = 1;

    /**
     * Type of a value: {@code uchar}.
     */
    static final int TYPE_UCHAR = 2;

    /**
     * Type of a value: {@code int}.
     */
    static final int TYPE_INT = 3;

    /**
     * Type of a value: {@code uint}.
     */
    static final int TYPE_UINT = 4;

    /**
     * Type of a value: {@code int64}.
     */
    static final int TYPE_INT64 = 5;

    /**
     * Type of a value: {@code uint64}.
     */
    static final int TYPE_UINT64 = 6;

    /**
     * Type of a value: {@code float}.
     */
    static final int TYPE_FLOAT = 8;

    /**
     * Type of a value: {@code double}.
     */
    static final int TYPE_DOUBLE = 9;

    /**
     * Type of a value: {@code string}.
     */
    static final int TYPE_STRING = 10;

    /**
     * Type of a value: {@code token}.
     */
    static final int TYPE_TOKEN = 11;

    /**
     * Type of a value: {@code asset}.
     */
    static final int TYPE_ASSET = 12;

    /**
     * Type of a value: {@code matrix2d}.
     */
    static final int TYPE_MATRIX2D = 13;

    /**
     * Type of a value: {@code matrix3d}.
     */
    static final int TYPE_MATRIX3D = 14;

    /**
     * Type of a value: {@code matrix4d}.
     */
    static final int TYPE_MATRIX4D = 15;

    /**
     * Type of a value: {@code token list op}.
     */
    static final int TYPE_TOKEN_LIST_OP = 32;

    /**
     * Type of a value: {@code path list op}.
     */
    static final int TYPE_PATH_LIST_OP = 34;

    /**
     * Type of a value: vector of tokens.
     */
    static final int TYPE_TOKEN_VECTOR = 41;

    /**
     * Type of a value: specifier.
     */
    static final int TYPE_SPECIFIER = 42;

    /**
     * Type of a value: variability.
     */
    static final int TYPE_VARIABILITY = 44;

    /**
     * Type of a value: {@code half}.
     */
    static final int TYPE_HALF = 7;

    /**
     * Type of a value: {@code quatd}.
     */
    static final int TYPE_QUATD = 16;

    /**
     * Type of a value: {@code quatf}.
     */
    static final int TYPE_QUATF = 17;

    /**
     * Type of a value: {@code quath}.
     */
    static final int TYPE_QUATH = 18;

    /**
     * Type of a value: {@code half2}.
     */
    static final int TYPE_VEC2H = 21;

    /**
     * Type of a value: {@code half3}.
     */
    static final int TYPE_VEC3H = 25;

    /**
     * Type of a value: {@code half4}.
     */
    static final int TYPE_VEC4H = 29;

    /**
     * Type of a value: {@code dictionary}.
     */
    static final int TYPE_DICTIONARY = 31;

    /**
     * Type of a value: {@code string list op}.
     */
    static final int TYPE_STRING_LIST_OP = 33;

    /**
     * Type of a value: {@code int list op}.
     */
    static final int TYPE_INT_LIST_OP = 36;

    /**
     * Type of a value: {@code int64 list op}.
     */
    static final int TYPE_INT64_LIST_OP = 37;

    /**
     * Type of a value: {@code uint list op}.
     */
    static final int TYPE_UINT_LIST_OP = 38;

    /**
     * Type of a value: {@code uint64 list op}.
     */
    static final int TYPE_UINT64_LIST_OP = 39;

    /**
     * Type of a value: {@code vector of paths}.
     */
    static final int TYPE_PATH_VECTOR = 40;

    /**
     * Type of a value: {@code time samples}.
     */
    static final int TYPE_TIME_SAMPLES = 46;

    /**
     * Type of a value: {@code vector of doubles}.
     */
    static final int TYPE_DOUBLE_VECTOR = 48;

    /**
     * Type of a value: {@code vector of strings}.
     */
    static final int TYPE_STRING_VECTOR = 50;

    /**
     * Type of a value: {@code blocked value}.
     */
    static final int TYPE_VALUE_BLOCK = 51;

    /**
     * Type of a value: {@code timecode}.
     */
    static final int TYPE_TIMECODE = 56;

    /**
     * Type of a spec: attribute.
     */
    static final int SPEC_ATTRIBUTE = 1;

    /**
     * Type of a spec: pseudo root.
     */
    static final int SPEC_PSEUDO_ROOT = 7;

    /**
     * Type of a spec: relationship.
     */
    static final int SPEC_RELATIONSHIP = 8;

    /**
     * Number of bytes of the name of a section in the table of contents.
     */
    private static final int SECTION_NAME_SIZE = 16;

    /**
     * Mask of the bytes of an integer.
     */
    private static final int BYTE_MASK = 0xFF;

    /**
     * Number of bits of a byte.
     */
    private static final int BYTE_BITS = 8;

    /**
     * Number of bits of a code of the integer coding.
     */
    private static final int CODE_BITS = 2;

    /**
     * Mask of a code of the integer coding.
     */
    private static final int CODE_MASK = 3;

    /**
     * Number of bytes of an integer.
     */
    private static final int INT_BYTES = 4;

    /**
     * Number of bytes of a long.
     */
    private static final int LONG_BYTES = 8;

    /**
     * Shift of the type in a value representation.
     */
    private static final int TYPE_SHIFT = 48;

    /**
     * Mask of the type in a value representation.
     */
    private static final int TYPE_MASK = 0xFF;

    /**
     * Mask of the payload in a value representation.
     */
    private static final long PAYLOAD_MASK = (1L << TYPE_SHIFT) - 1L;

    /**
     * Index of the bit that marks an array.
     */
    private static final int ARRAY_BIT_INDEX = 63;

    /**
     * Index of the bit that marks an inlined value.
     */
    private static final int INLINED_BIT_INDEX = 62;

    /**
     * Index of the bit that marks a compressed array.
     */
    private static final int COMPRESSED_BIT_INDEX = 61;

    /**
     * Bit of a value representation that marks an array.
     */
    private static final long ARRAY_BIT = 1L << ARRAY_BIT_INDEX;

    /**
     * Bit of a value representation that marks an inlined value.
     */
    private static final long INLINED_BIT = 1L << INLINED_BIT_INDEX;

    /**
     * Bit of a value representation that marks a compressed array.
     */
    private static final long COMPRESSED_BIT = 1L << COMPRESSED_BIT_INDEX;

    /**
     * Shift of the high nibble of a token of LZ4.
     */
    private static final int TOKEN_SHIFT = 4;

    /**
     * Largest value of a nibble of a token of LZ4.
     */
    private static final int NIBBLE_MAX = 15;

    /**
     * Value of a byte of length that continues.
     */
    private static final int LENGTH_CONTINUES = 255;

    /**
     * Shortest match of LZ4.
     */
    private static final int MIN_MATCH = 4;

    /**
     * Number of floats of a matrix of 4 by 4.
     */
    private static final int MATRIX_SIZE = 16;

    /**
     * Number of parts of the version of the file.
     */
    private static final int VERSION_PARTS = 3;

    /**
     * Number of compressed arrays that make up a table of paths or specs.
     */
    private static final int COMPRESSED_ARRAYS = 3;

    /**
     * Type of a value: vector of 2 doubles.
     */
    private static final int TYPE_VEC2D = 19;

    /**
     * Type of a value: vector of 2 floats.
     */
    private static final int TYPE_VEC2F = 20;

    /**
     * Type of a value: vector of 2 ints.
     */
    private static final int TYPE_VEC2I = 22;

    /**
     * Type of a value: vector of 3 doubles.
     */
    private static final int TYPE_VEC3D = 23;

    /**
     * Type of a value: vector of 3 floats.
     */
    private static final int TYPE_VEC3F = 24;

    /**
     * Type of a value: vector of 3 ints.
     */
    private static final int TYPE_VEC3I = 26;

    /**
     * Type of a value: vector of 4 doubles.
     */
    private static final int TYPE_VEC4D = 27;

    /**
     * Type of a value: vector of 4 floats.
     */
    private static final int TYPE_VEC4F = 28;

    /**
     * Type of a value: vector of 4 ints.
     */
    private static final int TYPE_VEC4I = 30;

    /**
     * Kind of the components of a tuple: double.
     */
    private static final int KIND_DOUBLE = 0;

    /**
     * Kind of the components of a tuple: float.
     */
    private static final int KIND_FLOAT = 1;

    /**
     * Kind of the components of a tuple: int.
     */
    private static final int KIND_INT = 2;

    /**
     * Kind of the components of a tuple: half.
     */
    private static final int KIND_HALF = 3;

    /**
     * Number of bits of a half.
     */
    private static final int HALF_BITS = 16;

    /**
     * Number of elements from which an array is compressed.
     */
    private static final int MIN_COMPRESSED_COUNT = 16;

    /**
     * Largest number of values nested in each other, which stops a loop of a corrupt file.
     */
    private static final int MAX_DEPTH = 64;

    /**
     * Minor number of the only accepted version before arrays had 64-bit counts.
     */
    private static final int OLD_VERSION_MINOR = 4;

    /**
     * First minor number of the accepted range of versions.
     */
    private static final int FIRST_VERSION_MINOR = 7;

    /**
     * Last minor number of the accepted range of versions.
     */
    private static final int LAST_VERSION_MINOR = 12;

    /**
     * Flags of the lists of a list operation, in the order in which the lists are stored: explicit, added,
     * prepended, appended, deleted and ordered.
     */
    private static final int[] LIST_OP_ORDER = {2, 4, 32, 64, 8, 16};

    /**
     * Version of the file: major, minor and patch.
     */
    private final int[] version = new int[VERSION_PARTS];

    /**
     * Sections of the table of contents: name to start and size.
     */
    private final Map<String, long[]> sections = new LinkedHashMap<>();

    /**
     * Bytes of the file.
     */
    private final byte[] data;

    /**
     * Little-endian view of the file.
     */
    private final ByteBuffer view;

    /**
     * Tokens.
     */
    private String[] tokens;

    /**
     * Index of the token of each string.
     */
    private int[] strings;

    /**
     * Index of the token of the name of each field.
     */
    private int[] fieldTokens;

    /**
     * Value representation of each field.
     */
    private long[] fieldReps;

    /**
     * Sets of fields: indices of fields, each set terminated by {@code -1}.
     */
    private int[] fieldSets;

    /**
     * Text of each path, by index.
     */
    private String[] paths;

    /**
     * Specs in the order of the file.
     */
    private final List<Spec> specs = new ArrayList<>();

    /**
     * Decodes a file.
     *
     * @param data bytes of the file.
     */
    public USDCTestReader(final byte[] data) {
        this.data = data;
        view = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
        readHeaderAndTableOfContents();
        checkVersion();
        readTokens();
        readStrings();
        readFields();
        readFieldSets();
        readPaths();
        readSpecs();
    }

    /**
     * Gets the specs.
     *
     * @return specs, in the order of the file.
     */
    public List<Spec> getSpecs() {
        return List.copyOf(specs);
    }

    /**
     * Finds a spec.
     *
     * @param path path of the spec.
     * @return the spec, or {@code null} when there is none.
     */
    public Spec find(final String path) {
        for (final var spec : specs) {
            if (spec.path().equals(path)) {
                return spec;
            }
        }
        return null;
    }

    /**
     * Indicates if a value representation is of a compressed array.
     *
     * @param rep value representation.
     * @return true if compressed.
     */
    public static boolean isCompressed(final long rep) {
        return (rep & COMPRESSED_BIT) != 0;
    }

    /**
     * Gets the version.
     *
     * @return major, minor and patch.
     */
    int[] getVersion() {
        return version.clone();
    }

    /**
     * Gets the names of the sections in the order of the table of contents.
     *
     * @return names.
     */
    List<String> getSectionNames() {
        return new ArrayList<>(sections.keySet());
    }

    /**
     * Gets the start of a section.
     *
     * @param name name of the section.
     * @return position of its first byte.
     */
    long getSectionStart(final String name) {
        return sections.get(name)[0];
    }

    /**
     * Gets the size of a section.
     *
     * @param name name of the section.
     * @return number of bytes.
     */
    long getSectionSize(final String name) {
        return sections.get(name)[1];
    }

    /**
     * Gets the tokens.
     *
     * @return tokens, in the order of the file.
     */
    List<String> getTokens() {
        return List.of(tokens);
    }

    /**
     * Gets the number of strings.
     *
     * @return number of strings.
     */
    int getStringCount() {
        return strings.length;
    }

    /**
     * Gets the number of fields.
     *
     * @return number of fields.
     */
    int getFieldCount() {
        return fieldTokens.length;
    }

    /**
     * Gets the number of sets of fields.
     *
     * @return number of sets (those that end with the terminator).
     */
    int getFieldSetCount() {
        var count = 0;
        for (final var index : fieldSets) {
            if (index < 0) {
                count++;
            }
        }
        return count;
    }

    /**
     * Gets the paths.
     *
     * @return the text of each path, by index; {@code null} for an index that no path uses.
     */
    List<String> getPaths() {
        return Arrays.asList(paths);
    }

    /**
     * Gets the position of the data of the value representation of a field, or the inlined value.
     *
     * @param rep value representation.
     * @return position in the file; meaningful only when the value is not inlined.
     */
    static long payloadOf(final long rep) {
        return rep & PAYLOAD_MASK;
    }

    /**
     * Gets the type of a value representation.
     *
     * @param rep value representation.
     * @return type enumeration of the crate format.
     */
    static int typeOf(final long rep) {
        return (int) (rep >> TYPE_SHIFT) & TYPE_MASK;
    }

    /**
     * Indicates if a value representation is of an array.
     *
     * @param rep value representation.
     * @return true for an array.
     */
    static boolean isArray(final long rep) {
        return (rep & ARRAY_BIT) != 0;
    }

    /**
     * Indicates if a value representation is of an inlined value.
     *
     * @param rep value representation.
     * @return true if inlined.
     */
    static boolean isInlined(final long rep) {
        return (rep & INLINED_BIT) != 0;
    }

    /**
     * Decodes the value of a value representation.
     *
     * @param rep value representation.
     * @return the value (see the class description).
     */
    Object value(final long rep) {
        return decodeValue(rep, 0);
    }

    /**
     * Decompresses data framed as {@code TfFastCompression} does: a byte with the number of chunks, and then either
     * one LZ4 block, when it is zero, or each chunk with its compressed size.
     *
     * @param source bytes that hold the framed data.
     * @param pos    position of the framed data.
     * @param size   number of framed bytes.
     * @param bound  largest number of decompressed bytes.
     * @return the decompressed bytes.
     */
    static byte[] decompress(final byte[] source, final int pos, final int size, final int bound) {
        final var out = new byte[bound];
        var length = 0;
        final var chunks = source[pos];
        if (chunks == 0) {
            length = lz4Block(source, pos + 1, pos + size, out, length);
        } else {
            final var buffer = ByteBuffer.wrap(source).order(ByteOrder.LITTLE_ENDIAN);
            var cursor = pos + 1;
            for (var i = 0; i < chunks; i++) {
                final var chunkSize = buffer.getInt(cursor);
                cursor += INT_BYTES;
                length = lz4Block(source, cursor, cursor + chunkSize, out, length);
                cursor += chunkSize;
            }
            if (cursor != pos + size) {
                throw new IllegalArgumentException("Wrong size of compressed data");
            }
        }
        return length == bound ? out : Arrays.copyOf(out, length);
    }

    /**
     * Decodes an LZ4 block, with matches too. A match refers to bytes of the same block only, and it may overlap the
     * bytes that it produces.
     *
     * @param source bytes that hold the block.
     * @param start  position of the block.
     * @param end    position after the block.
     * @param out    destination of the decoded bytes.
     * @param offset position of the first decoded byte in the destination.
     * @return position after the last decoded byte in the destination.
     * @throws IllegalArgumentException if a match has an offset that is not valid or the block does not fit.
     */
    static int lz4Block(final byte[] source, final int start, final int end, final byte[] out, final int offset) {
        var pos = start;
        var length = offset;
        while (pos < end) {
            final var token = source[pos++] & BYTE_MASK;
            var literals = token >> TOKEN_SHIFT;
            if (literals == NIBBLE_MAX) {
                int extra;
                do {
                    extra = source[pos++] & BYTE_MASK;
                    literals += extra;
                } while (extra == LENGTH_CONTINUES);
            }
            if (literals > out.length - length || literals > end - pos) {
                throw new IllegalArgumentException("Wrong length of literals");
            }
            System.arraycopy(source, pos, out, length, literals);
            pos += literals;
            length += literals;
            if (pos >= end) {
                break;
            }
            final var distance = (source[pos] & BYTE_MASK) | ((source[pos + 1] & BYTE_MASK) << BYTE_BITS);
            pos += 2;
            if (distance == 0 || distance > length - offset) {
                throw new IllegalArgumentException("Wrong offset of match: " + distance);
            }
            var matchLength = token & NIBBLE_MAX;
            if (matchLength == NIBBLE_MAX) {
                int extra;
                do {
                    extra = source[pos++] & BYTE_MASK;
                    matchLength += extra;
                } while (extra == LENGTH_CONTINUES);
            }
            matchLength += MIN_MATCH;
            if (matchLength > out.length - length) {
                throw new IllegalArgumentException("Wrong length of match");
            }
            for (var i = 0; i < matchLength; i++) {
                out[length] = out[length - distance];
                length++;
            }
        }
        return length;
    }

    /**
     * Reads the header and the table of contents.
     */
    private void readHeaderAndTableOfContents() {
        final var magic = new String(data, 0, LONG_BYTES, StandardCharsets.US_ASCII);
        if (!USDFormat.USDC_MAGIC.equals(magic)) {
            throw new IllegalArgumentException("Not a crate file");
        }
        for (var i = 0; i < version.length; i++) {
            version[i] = data[LONG_BYTES + i] & BYTE_MASK;
        }
        final var tocOffset = (int) view.getLong(LONG_BYTES + LONG_BYTES);
        final var count = (int) view.getLong(tocOffset);
        var pos = tocOffset + LONG_BYTES;
        for (var i = 0; i < count; i++) {
            var length = 0;
            while (length < SECTION_NAME_SIZE && data[pos + length] != 0) {
                length++;
            }
            final var name = new String(data, pos, length, StandardCharsets.US_ASCII);
            pos += SECTION_NAME_SIZE;
            final var start = view.getLong(pos);
            final var size = view.getLong(pos + LONG_BYTES);
            pos += 2 * LONG_BYTES;
            sections.put(name, new long[]{start, size});
        }
    }

    /**
     * Fails if the version of the file is not one of those that can be decoded.
     */
    private void checkVersion() {
        final var minor = version[1];
        final var accepted = version[0] == 0
                && (minor == OLD_VERSION_MINOR || minor >= FIRST_VERSION_MINOR && minor <= LAST_VERSION_MINOR);
        if (!accepted) {
            throw new IllegalArgumentException(
                    "Unsupported crate version " + version[0] + "." + minor + "." + version[2]);
        }
    }

    /**
     * Reads the tokens.
     */
    private void readTokens() {
        var pos = (int) getSectionStart("TOKENS");
        final var count = (int) view.getLong(pos);
        final var size = (int) view.getLong(pos + LONG_BYTES);
        final var compressedSize = (int) view.getLong(pos + 2 * LONG_BYTES);
        pos += 3 * LONG_BYTES;
        final var text = decompress(data, pos, compressedSize, size);
        if (text.length != size) {
            throw new IllegalArgumentException("Wrong size of tokens");
        }
        tokens = new String[count];
        var start = 0;
        var index = 0;
        for (var i = 0; i < text.length; i++) {
            if (text[i] == 0) {
                tokens[index++] = new String(text, start, i - start, StandardCharsets.UTF_8);
                start = i + 1;
            }
        }
        if (index != count) {
            throw new IllegalArgumentException("Wrong number of tokens");
        }
    }

    /**
     * Reads the strings.
     */
    private void readStrings() {
        var pos = (int) getSectionStart("STRINGS");
        final var count = (int) view.getLong(pos);
        pos += LONG_BYTES;
        strings = new int[count];
        for (var i = 0; i < count; i++) {
            strings[i] = view.getInt(pos);
            pos += INT_BYTES;
        }
    }

    /**
     * Reads the fields.
     */
    private void readFields() {
        var pos = (int) getSectionStart("FIELDS");
        final var count = (int) view.getLong(pos);
        pos += LONG_BYTES;
        fieldTokens = integerBlock(pos, count);
        pos = afterBlock(pos);
        final var repsSize = (int) view.getLong(pos);
        pos += LONG_BYTES;
        final var reps = ByteBuffer.wrap(decompress(data, pos, repsSize, count * LONG_BYTES))
                .order(ByteOrder.LITTLE_ENDIAN);
        fieldReps = new long[count];
        for (var i = 0; i < count; i++) {
            fieldReps[i] = reps.getLong();
        }
    }

    /**
     * Reads the sets of fields.
     */
    private void readFieldSets() {
        final var pos = (int) getSectionStart("FIELDSETS");
        final var count = (int) view.getLong(pos);
        fieldSets = integerBlock(pos + LONG_BYTES, count);
    }

    /**
     * Reads the paths.
     */
    private void readPaths() {
        var pos = (int) getSectionStart("PATHS");
        final var total = (int) view.getLong(pos);
        final var count = (int) view.getLong(pos + LONG_BYTES);
        pos += 2 * LONG_BYTES;
        final var arrays = new int[COMPRESSED_ARRAYS][];
        for (var i = 0; i < arrays.length; i++) {
            arrays[i] = integerBlock(pos, count);
            pos = afterBlock(pos);
        }
        paths = new String[total];
        buildPaths(arrays[0], arrays[1], arrays[2], 0, null);
    }

    /**
     * Rebuilds the paths from their compressed form, as {@code _BuildDecompressedPathsImpl} does.
     *
     * @param indices  index of each path.
     * @param elements index of the token of the element of each path, negative for a property.
     * @param jumps    jumps.
     * @param start    first entry to decode.
     * @param parent   path of the parent, or {@code null} for the first entry.
     */
    private void buildPaths(final int[] indices, final int[] elements, final int[] jumps, final int start,
                            final String parent) {
        var current = start;
        var parentPath = parent;
        var hasChild = true;
        var hasSibling = true;
        while (hasChild || hasSibling) {
            final var index = current++;
            final String path;
            if (parentPath == null) {
                path = "/";
                parentPath = path;
            } else {
                final var element = elements[index];
                final var name = tokens[Math.abs(element)];
                if (element < 0) {
                    path = parentPath + "." + name;
                } else if (name.startsWith("{") || parentPath.endsWith("}")) {
                    // a variant selection, or a child of one: no separator
                    path = parentPath + name;
                } else {
                    path = "/".equals(parentPath) ? "/" + name : parentPath + "/" + name;
                }
            }
            paths[indices[index]] = path;
            final var jump = jumps[index];
            hasChild = jump > 0 || jump == -1;
            hasSibling = jump >= 0;
            if (hasChild) {
                if (hasSibling) {
                    buildPaths(indices, elements, jumps, current, path);
                    current = index + jump;
                } else {
                    parentPath = path;
                }
            }
        }
    }

    /**
     * Reads the specs.
     */
    private void readSpecs() {
        var pos = (int) getSectionStart("SPECS");
        final var count = (int) view.getLong(pos);
        pos += LONG_BYTES;
        final var arrays = new int[COMPRESSED_ARRAYS][];
        for (var i = 0; i < arrays.length; i++) {
            arrays[i] = integerBlock(pos, count);
            pos = afterBlock(pos);
        }
        for (var i = 0; i < count; i++) {
            final var fields = new LinkedHashMap<String, Object>();
            final var reps = new LinkedHashMap<String, Long>();
            var set = arrays[1][i];
            while (fieldSets[set] >= 0) {
                final var field = fieldSets[set++];
                final var name = tokens[fieldTokens[field]];
                reps.put(name, fieldReps[field]);
                fields.put(name, value(fieldReps[field]));
            }
            specs.add(new Spec(paths[arrays[0][i]], arrays[2][i], fields, reps));
        }
    }

    /**
     * Decodes the value of a value representation that may be nested in others.
     *
     * @param rep   value representation.
     * @param depth number of values in which this one is nested.
     * @return the value (see the class description).
     */
    private Object decodeValue(final long rep, final int depth) {
        if (depth > MAX_DEPTH) {
            throw new IllegalArgumentException("Too many nested values");
        }
        final var type = typeOf(rep);
        final var payload = payloadOf(rep);
        if (isArray(rep)) {
            return arrayValue(rep, type, payload);
        }
        final var inline = (int) payload;
        final var pos = (int) payload;
        return switch (type) {
            case TYPE_BOOL -> inline != 0;
            case TYPE_UCHAR, TYPE_INT -> inline;
            case TYPE_UINT -> Integer.toUnsignedLong(inline);
            case TYPE_INT64 -> isInlined(rep) ? (Object) (long) inline : view.getLong(pos);
            case TYPE_UINT64 -> isInlined(rep) ? (Object) Integer.toUnsignedLong(inline) : view.getLong(pos);
            case TYPE_HALF -> Float.float16ToFloat((short) inline);
            case TYPE_FLOAT -> Float.intBitsToFloat(inline);
            case TYPE_DOUBLE -> isInlined(rep) ? (Object) (double) Float.intBitsToFloat(inline)
                    : view.getDouble(pos);
            case TYPE_TIMECODE -> view.getDouble(pos);
            case TYPE_STRING -> tokens[strings[inline]];
            case TYPE_TOKEN, TYPE_ASSET -> tokens[inline];
            case TYPE_SPECIFIER -> new String[]{"def", "over", "class"}[inline];
            case TYPE_VARIABILITY -> new String[]{"varying", "uniform"}[inline];
            case TYPE_TOKEN_VECTOR, TYPE_STRING_VECTOR, TYPE_PATH_VECTOR -> names(type, pos);
            case TYPE_DOUBLE_VECTOR -> components(KIND_DOUBLE, (int) view.getLong(pos),
                    i -> view.getDouble(pos + LONG_BYTES + i * Double.BYTES));
            case TYPE_TOKEN_LIST_OP, TYPE_STRING_LIST_OP, TYPE_PATH_LIST_OP, TYPE_INT_LIST_OP,
                 TYPE_INT64_LIST_OP, TYPE_UINT_LIST_OP, TYPE_UINT64_LIST_OP -> listOp(type, pos);
            case TYPE_DICTIONARY -> dictionary(rep, pos, depth);
            case TYPE_TIME_SAMPLES -> timeSamples(pos, depth);
            case TYPE_VALUE_BLOCK -> new ValueBlock();
            default -> tupleValue(rep, type, payload);
        };
    }

    /**
     * Decodes a dictionary: a count and, for each entry, the string index of its key and a relative offset to the
     * representation of its value.
     *
     * @param rep   value representation.
     * @param start position of the count.
     * @param depth number of values in which the dictionary is nested.
     * @return the entries, in the order of the file.
     */
    private Map<String, Object> dictionary(final long rep, final int start, final int depth) {
        final var result = new LinkedHashMap<String, Object>();
        if (isInlined(rep)) {
            return result;
        }
        final var count = (int) view.getLong(start);
        var pos = start + LONG_BYTES;
        for (var i = 0; i < count; i++) {
            final var key = tokens[strings[view.getInt(pos)]];
            pos += INT_BYTES;
            final var repPos = pos + (int) view.getLong(pos);
            result.put(key, decodeValue(view.getLong(repPos), depth + 1));
            pos = repPos + LONG_BYTES;
        }
        return result;
    }

    /**
     * Decodes time samples: a relative offset to the representation of the times, and another one to the
     * representations of the values.
     *
     * @param start position of the first offset.
     * @param depth number of values in which the time samples are nested.
     * @return the times and the values.
     */
    private TimeSamples timeSamples(final int start, final int depth) {
        final var timesPos = start + (int) view.getLong(start);
        final var times = (double[]) decodeValue(view.getLong(timesPos), depth + 1);
        final var offsetPos = timesPos + LONG_BYTES;
        var pos = offsetPos + (int) view.getLong(offsetPos);
        final var count = (int) view.getLong(pos);
        if (count != times.length) {
            throw new IllegalArgumentException("Wrong number of time samples");
        }
        pos += LONG_BYTES;
        final var values = new ArrayList<>();
        for (var i = 0; i < count; i++) {
            values.add(decodeValue(view.getLong(pos + i * LONG_BYTES), depth + 1));
        }
        return new TimeSamples(times, values);
    }

    /**
     * Reads a vector of tokens, strings or paths.
     *
     * @param type type of the vector.
     * @param pos  position of the count.
     * @return the names.
     */
    private List<String> names(final int type, final int pos) {
        final var count = (int) view.getLong(pos);
        final var result = new ArrayList<String>();
        for (var i = 0; i < count; i++) {
            final var index = view.getInt(pos + LONG_BYTES + i * INT_BYTES);
            result.add(switch (type) {
                case TYPE_TOKEN_VECTOR -> tokens[index];
                case TYPE_STRING_VECTOR -> tokens[strings[index]];
                default -> paths[index];
            });
        }
        return result;
    }

    /**
     * Reads a list operation.
     *
     * @param type type of the list operation.
     * @param pos  position of its header.
     * @return the list operation.
     */
    private ListOp listOp(final int type, final int pos) {
        final var bits = data[pos] & BYTE_MASK;
        final var itemSize = type == TYPE_INT64_LIST_OP || type == TYPE_UINT64_LIST_OP ? LONG_BYTES : INT_BYTES;
        var cursor = pos + 1;
        final var lists = new ArrayList<List<Object>>();
        for (final var bit : LIST_OP_ORDER) {
            if ((bits & bit) == 0) {
                continue;
            }
            final var count = (int) view.getLong(cursor);
            cursor += LONG_BYTES;
            final var items = new ArrayList<>();
            for (var i = 0; i < count; i++) {
                items.add(listItem(type, cursor));
                cursor += itemSize;
            }
            lists.add(items);
        }
        return new ListOp(bits, lists);
    }

    /**
     * Reads an item of a list operation.
     *
     * @param type type of the list operation.
     * @param pos  position of the item.
     * @return the item.
     */
    private Object listItem(final int type, final int pos) {
        return switch (type) {
            case TYPE_TOKEN_LIST_OP -> tokens[view.getInt(pos)];
            case TYPE_STRING_LIST_OP -> tokens[strings[view.getInt(pos)]];
            case TYPE_PATH_LIST_OP -> paths[view.getInt(pos)];
            case TYPE_INT_LIST_OP -> view.getInt(pos);
            case TYPE_UINT_LIST_OP -> Integer.toUnsignedLong(view.getInt(pos));
            default -> view.getLong(pos);
        };
    }

    /**
     * Decodes a tuple or a matrix.
     *
     * @param rep     value representation.
     * @param type    type of the value.
     * @param payload payload of the representation.
     * @return the components, or {@link Unsupported} when the type is not a tuple.
     */
    private Object tupleValue(final long rep, final int type, final long payload) {
        final var info = tupleInfo(type);
        if (info == null) {
            return new Unsupported(type);
        }
        final var count = info[0];
        final var kind = info[1];
        if (isInlined(rep)) {
            final var inline = (int) payload;
            if (type >= TYPE_MATRIX2D && type <= TYPE_MATRIX4D) {
                final var matrix = new double[count];
                final var dimension = (int) Math.round(Math.sqrt(count));
                for (var i = 0; i < dimension; i++) {
                    matrix[i * dimension + i] = (byte) (inline >> (i * BYTE_BITS));
                }
                return matrix;
            }
            if (type == TYPE_VEC2H) {
                // two halves fit in the payload as they are
                return components(kind, count, i -> Float.float16ToFloat((short) (inline >> (i * HALF_BITS))));
            }
            return components(kind, count, i -> (byte) (inline >> (i * BYTE_BITS)));
        }
        return numbers(kind, (int) payload, count);
    }

    /**
     * Reads consecutive numbers.
     *
     * @param kind  kind of the numbers.
     * @param start position of the first one.
     * @param count how many there are.
     * @return the array.
     */
    private Object numbers(final int kind, final int start, final int count) {
        final var size = sizeOf(kind);
        return components(kind, count, i -> number(kind, start + i * size));
    }

    /**
     * Reads one number.
     *
     * @param kind kind of the number.
     * @param pos  position of the number.
     * @return the number.
     */
    private Number number(final int kind, final int pos) {
        return switch (kind) {
            case KIND_DOUBLE -> view.getDouble(pos);
            case KIND_FLOAT -> view.getFloat(pos);
            case KIND_HALF -> Float.float16ToFloat(view.getShort(pos));
            default -> view.getInt(pos);
        };
    }

    /**
     * Gets the number of bytes of a number.
     *
     * @param kind kind of the number.
     * @return number of bytes.
     */
    private static int sizeOf(final int kind) {
        return switch (kind) {
            case KIND_DOUBLE -> Double.BYTES;
            case KIND_HALF -> Short.BYTES;
            default -> INT_BYTES;
        };
    }

    /**
     * Makes the array of components of a tuple.
     *
     * @param kind   kind of the components; halves are widened to float.
     * @param count  number of components.
     * @param source gives the component at an index.
     * @return the array.
     */
    private static Object components(final int kind, final int count,
                                     final IntFunction<Number> source) {
        return switch (kind) {
            case KIND_DOUBLE -> {
                final var result = new double[count];
                for (var i = 0; i < count; i++) {
                    result[i] = source.apply(i).doubleValue();
                }
                yield result;
            }
            case KIND_FLOAT, KIND_HALF -> {
                final var result = new float[count];
                for (var i = 0; i < count; i++) {
                    result[i] = source.apply(i).floatValue();
                }
                yield result;
            }
            default -> {
                final var result = new int[count];
                for (var i = 0; i < count; i++) {
                    result[i] = source.apply(i).intValue();
                }
                yield result;
            }
        };
    }

    /**
     * Gets the number of components of a type, and their kind.
     *
     * @param type type of the crate format.
     * @return number of components and kind, or {@code null} if it is not a tuple.
     */
    private static int[] tupleInfo(final int type) {
        return switch (type) {
            case TYPE_MATRIX2D -> new int[]{4, KIND_DOUBLE};
            case TYPE_MATRIX3D -> new int[]{9, KIND_DOUBLE};
            case TYPE_MATRIX4D -> new int[]{MATRIX_SIZE, KIND_DOUBLE};
            case TYPE_QUATD, TYPE_VEC4D -> new int[]{4, KIND_DOUBLE};
            case TYPE_QUATF, TYPE_VEC4F -> new int[]{4, KIND_FLOAT};
            case TYPE_QUATH, TYPE_VEC4H -> new int[]{4, KIND_HALF};
            case TYPE_VEC2D -> new int[]{2, KIND_DOUBLE};
            case TYPE_VEC2F -> new int[]{2, KIND_FLOAT};
            case TYPE_VEC2H -> new int[]{2, KIND_HALF};
            case TYPE_VEC2I -> new int[]{2, KIND_INT};
            case TYPE_VEC3D -> new int[]{3, KIND_DOUBLE};
            case TYPE_VEC3F -> new int[]{3, KIND_FLOAT};
            case TYPE_VEC3H -> new int[]{3, KIND_HALF};
            case TYPE_VEC3I -> new int[]{3, KIND_INT};
            case TYPE_VEC4I -> new int[]{4, KIND_INT};
            default -> null;
        };
    }

    /**
     * Decodes an array. Arrays of integers and of floating point numbers with at least
     * {@value #MIN_COMPRESSED_COUNT} elements may be compressed; shorter ones are raw even if they are marked as
     * compressed.
     *
     * @param rep     value representation.
     * @param type    type of the elements.
     * @param payload position of the data, or 0 for an empty array.
     * @return the array, or {@link Unsupported} when it cannot be decoded.
     */
    private Object arrayValue(final long rep, final int type, final long payload) {
        if (payload == 0) {
            return elements(type, 0, 0);
        }
        if (version[1] < FIRST_VERSION_MINOR) {
            return new Unsupported(type);
        }
        var pos = (int) payload;
        final var count = (int) view.getLong(pos);
        pos += LONG_BYTES;
        if (isCompressed(rep) && count >= MIN_COMPRESSED_COUNT) {
            return compressedElements(type, pos, count);
        }
        return elements(type, pos, count);
    }

    /**
     * Decodes the elements of a raw array.
     *
     * @param type  type of the elements.
     * @param start position of the first element.
     * @param count number of elements.
     * @return the array, or {@link Unsupported} when the type is not known.
     */
    private Object elements(final int type, final int start, final int count) {
        return switch (type) {
            case TYPE_BOOL -> {
                final var result = new boolean[count];
                for (var i = 0; i < count; i++) {
                    result[i] = data[start + i] != 0;
                }
                yield result;
            }
            case TYPE_UCHAR -> components(KIND_INT, count, i -> data[start + i] & BYTE_MASK);
            case TYPE_INT, TYPE_UINT -> numbers(KIND_INT, start, count);
            case TYPE_INT64, TYPE_UINT64 -> {
                final var result = new long[count];
                for (var i = 0; i < count; i++) {
                    result[i] = view.getLong(start + i * LONG_BYTES);
                }
                yield result;
            }
            case TYPE_HALF -> numbers(KIND_HALF, start, count);
            case TYPE_FLOAT -> numbers(KIND_FLOAT, start, count);
            case TYPE_DOUBLE, TYPE_TIMECODE -> numbers(KIND_DOUBLE, start, count);
            case TYPE_TOKEN, TYPE_STRING, TYPE_ASSET -> {
                final var result = new String[count];
                for (var i = 0; i < count; i++) {
                    final var index = view.getInt(start + i * INT_BYTES);
                    // elements of asset arrays are string indices, unlike a single asset
                    result[i] = tokens[type == TYPE_TOKEN ? index : strings[index]];
                }
                yield result;
            }
            default -> {
                final var info = tupleInfo(type);
                yield info == null ? new Unsupported(type) : numbers(info[1], start, count * info[0]);
            }
        };
    }

    /**
     * Decodes the elements of a compressed array.
     *
     * @param type  type of the elements.
     * @param start position after the number of elements.
     * @param count number of elements.
     * @return the array, or {@link Unsupported} when arrays of the type are never compressed.
     */
    private Object compressedElements(final int type, final int start, final int count) {
        return switch (type) {
            case TYPE_INT, TYPE_UINT -> integerBlock(start, count);
            case TYPE_INT64, TYPE_UINT64 -> {
                final var size = (int) view.getLong(start);
                yield decodeLongs(
                        decompress(data, start + LONG_BYTES, size, codingBound(count, LONG_BYTES)), count);
            }
            case TYPE_HALF -> compressedNumbers(KIND_HALF, start, count);
            case TYPE_FLOAT -> compressedNumbers(KIND_FLOAT, start, count);
            case TYPE_DOUBLE -> compressedNumbers(KIND_DOUBLE, start, count);
            default -> new Unsupported(type);
        };
    }

    /**
     * Decodes a compressed array of floating point numbers, stored as integers or with a lookup table.
     *
     * @param kind  kind of the numbers.
     * @param start position of the byte that gives the coding.
     * @param count number of elements.
     * @return the array.
     */
    private Object compressedNumbers(final int kind, final int start, final int count) {
        final var code = data[start];
        if (code == 'i') {
            final var values = integerBlock(start + 1, count);
            return components(kind, count, i -> values[i]);
        }
        if (code != 't') {
            throw new IllegalArgumentException("Unknown coding of compressed numbers: " + code);
        }
        final var tableSize = view.getInt(start + 1);
        final var table = start + 1 + INT_BYTES;
        final var size = sizeOf(kind);
        final var indices = integerBlock(table + tableSize * size, count);
        return components(kind, count, i -> {
            if (indices[i] < 0 || indices[i] >= tableSize) {
                throw new IllegalArgumentException("Wrong index of lookup table");
            }
            return number(kind, table + indices[i] * size);
        });
    }

    /**
     * Reads a block of compressed integers: its compressed size and the data.
     *
     * @param pos   position of the size.
     * @param count number of integers.
     * @return the integers.
     */
    private int[] integerBlock(final int pos, final int count) {
        final var size = (int) view.getLong(pos);
        return decodeIntegers(decompress(data, pos + LONG_BYTES, size, codingBound(count, INT_BYTES)), count);
    }

    /**
     * Gets the position after a block of compressed integers.
     *
     * @param pos position of the block.
     * @return position of the next byte after it.
     */
    private int afterBlock(final int pos) {
        return pos + LONG_BYTES + (int) view.getLong(pos);
    }

    /**
     * Gets the largest size of the coding of integers.
     *
     * @param count number of integers.
     * @param bytes number of bytes of each integer.
     * @return number of bytes: the common value, the codes and all the differences.
     */
    private static int codingBound(final int count, final int bytes) {
        return bytes + (count * CODE_BITS + BYTE_BITS - 1) / BYTE_BITS + count * bytes;
    }

    /**
     * Decodes integers as {@code _DecodeIntegers} of OpenUSD does.
     *
     * @param encoded encoded bytes.
     * @param count   number of integers.
     * @return the integers.
     */
    private static int[] decodeIntegers(final byte[] encoded, final int count) {
        final var result = new int[count];
        if (count == 0) {
            return result;
        }
        final var buffer = ByteBuffer.wrap(encoded).order(ByteOrder.LITTLE_ENDIAN);
        final var common = buffer.getInt(0);
        final var codes = INT_BYTES;
        var values = codes + (count * CODE_BITS + BYTE_BITS - 1) / BYTE_BITS;
        var prev = 0;
        for (var i = 0; i < count; i++) {
            final var shift = CODE_BITS * (i % (BYTE_BITS / CODE_BITS));
            final var code = (encoded[codes + i / (BYTE_BITS / CODE_BITS)] >> shift) & CODE_MASK;
            switch (code) {
                case 0 -> prev += common;
                case 1 -> prev += encoded[values++];
                case 2 -> {
                    prev += buffer.getShort(values);
                    values += 2;
                }
                default -> {
                    prev += buffer.getInt(values);
                    values += INT_BYTES;
                }
            }
            result[i] = prev;
        }
        if (values > encoded.length) {
            throw new IllegalArgumentException("Wrong size of encoded integers");
        }
        return result;
    }

    /**
     * Decodes 64-bit integers: as {@link #decodeIntegers(byte[], int)}, with a 64-bit common value and differences of
     * 16, 32 or 64 bits.
     *
     * @param encoded encoded bytes.
     * @param count   number of integers.
     * @return the integers.
     */
    private static long[] decodeLongs(final byte[] encoded, final int count) {
        final var result = new long[count];
        if (count == 0) {
            return result;
        }
        final var buffer = ByteBuffer.wrap(encoded).order(ByteOrder.LITTLE_ENDIAN);
        final var common = buffer.getLong(0);
        var values = LONG_BYTES + (count * CODE_BITS + BYTE_BITS - 1) / BYTE_BITS;
        var prev = 0L;
        for (var i = 0; i < count; i++) {
            final var shift = CODE_BITS * (i % (BYTE_BITS / CODE_BITS));
            final var code = (encoded[LONG_BYTES + i / (BYTE_BITS / CODE_BITS)] >> shift) & CODE_MASK;
            switch (code) {
                case 0 -> prev += common;
                case 1 -> {
                    prev += buffer.getShort(values);
                    values += Short.BYTES;
                }
                case 2 -> {
                    prev += buffer.getInt(values);
                    values += INT_BYTES;
                }
                default -> {
                    prev += buffer.getLong(values);
                    values += LONG_BYTES;
                }
            }
            result[i] = prev;
        }
        return result;
    }

    /**
     * A spec with its fields.
     *
     * @param path   path of the spec.
     * @param type   type of the spec (1 attribute, 6 prim, 7 pseudo root, 8 relationship...).
     * @param fields decoded value of each field, in the order of the file.
     * @param reps   value representation of each field.
     */
    public record Spec(String path, int type, Map<String, Object> fields, Map<String, Long> reps) {

        /**
         * Gets the value of a field.
         *
         * @param name name of the field.
         * @return the decoded value, or {@code null} when the spec has no such field.
         */
        public Object get(final String name) {
            return fields.get(name);
        }
    }

    /**
     * A list operation: its flag bits and the lists that it holds, in the order of the file (explicit, added,
     * prepended, appended, deleted, ordered, each only when present).
     *
     * @param bits  flag bits of the header.
     * @param lists items of each list that is present.
     */
    record ListOp(int bits, List<List<Object>> lists) {

        /**
         * Gets the items of the first list.
         *
         * @return the items.
         */
        List<Object> items() {
            return lists.get(0);
        }
    }

    /**
     * The values of an attribute over time.
     *
     * @param times  time codes, in the order of the file.
     * @param values value at each time, decoded as any other value.
     */
    record TimeSamples(double[] times, List<Object> values) {
    }

    /**
     * A blocked value ({@code None} in a text layer).
     */
    record ValueBlock() {
    }

    /**
     * A value that is not decoded.
     *
     * @param type type of the crate format.
     */
    record Unsupported(int type) {
    }
}
