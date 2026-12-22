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

import java.io.ByteArrayOutputStream;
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
 * {@code PATHS} and {@code SPECS}). It gives the specs with their fields and the values they hold: scalars, tuples
 * and arrays (raw or compressed), whatever the writer that produced the file (this library or {@code usdcat}).
 * <p>
 * Decoded values are: {@link Boolean}, {@link Integer}, {@link Long}, {@link Float}, {@link Double}, {@link String}
 * (tokens, strings, asset paths, specifiers and variabilities, the last two by name), {@code float[]},
 * {@code double[]} and {@code int[]} for tuples, matrices and arrays (components of tuples are consecutive),
 * {@code String[]} for arrays of tokens, strings and assets, {@link List} of {@link String} for vectors of tokens,
 * and {@link ListOp} for lists of tokens and paths.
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
        final var type = typeOf(rep);
        final var payload = payloadOf(rep);
        if (isArray(rep)) {
            return arrayValue(rep, type, payload);
        }
        final var inline = (int) payload;
        return switch (type) {
            case TYPE_BOOL -> inline != 0;
            case TYPE_UCHAR, TYPE_INT -> inline;
            case TYPE_UINT -> Integer.toUnsignedLong(inline);
            case TYPE_INT64, TYPE_UINT64 -> isInlined(rep) ? (Object) (long) inline : view.getLong((int) payload);
            case TYPE_FLOAT -> Float.intBitsToFloat(inline);
            case TYPE_DOUBLE -> isInlined(rep) ? (Object) (double) Float.intBitsToFloat(inline)
                    : view.getDouble((int) payload);
            case TYPE_STRING -> tokens[strings[inline]];
            case TYPE_TOKEN, TYPE_ASSET -> tokens[inline];
            case TYPE_SPECIFIER -> new String[]{"def", "over", "class"}[inline];
            case TYPE_VARIABILITY -> new String[]{"varying", "uniform"}[inline];
            case TYPE_TOKEN_VECTOR -> tokenVector((int) payload);
            case TYPE_TOKEN_LIST_OP, TYPE_PATH_LIST_OP -> listOp(type, (int) payload);
            default -> tupleValue(rep, type, payload);
        };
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
     * Reads the tokens.
     */
    private void readTokens() {
        var pos = (int) getSectionStart("TOKENS");
        final var count = (int) view.getLong(pos);
        final var size = (int) view.getLong(pos + LONG_BYTES);
        final var compressedSize = (int) view.getLong(pos + 2 * LONG_BYTES);
        pos += 3 * LONG_BYTES;
        final var text = decompress(pos, compressedSize);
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
        final var tokensSize = (int) view.getLong(pos);
        pos += LONG_BYTES;
        fieldTokens = decodeIntegers(decompress(pos, tokensSize), count);
        pos += tokensSize;
        final var repsSize = (int) view.getLong(pos);
        pos += LONG_BYTES;
        final var reps = ByteBuffer.wrap(decompress(pos, repsSize)).order(ByteOrder.LITTLE_ENDIAN);
        fieldReps = new long[count];
        for (var i = 0; i < count; i++) {
            fieldReps[i] = reps.getLong();
        }
    }

    /**
     * Reads the sets of fields.
     */
    private void readFieldSets() {
        var pos = (int) getSectionStart("FIELDSETS");
        final var count = (int) view.getLong(pos);
        final var size = (int) view.getLong(pos + LONG_BYTES);
        pos += 2 * LONG_BYTES;
        fieldSets = decodeIntegers(decompress(pos, size), count);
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
            final var size = (int) view.getLong(pos);
            pos += LONG_BYTES;
            arrays[i] = decodeIntegers(decompress(pos, size), count);
            pos += size;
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
            final var size = (int) view.getLong(pos);
            pos += LONG_BYTES;
            arrays[i] = decodeIntegers(decompress(pos, size), count);
            pos += size;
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
     * Decodes a tuple or a matrix.
     *
     * @param rep     value representation.
     * @param type    type of the value.
     * @param payload payload of the representation.
     * @return the components.
     */
    private Object tupleValue(final long rep, final int type, final long payload) {
        final var info = tupleInfo(type);
        if (info == null) {
            throw new IllegalArgumentException("Unsupported type " + type);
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
            return components(kind, count, i -> (byte) (inline >> (i * BYTE_BITS)));
        }
        final var start = (int) payload;
        final var size = kind == 0 ? Double.BYTES : kind == 1 ? Float.BYTES : INT_BYTES;
        return components(kind, count, i -> kind == 0 ? view.getDouble(start + i * size)
                : kind == 1 ? view.getFloat(start + i * size) : view.getInt(start + i * size));
    }

    /**
     * Makes the array of components of a tuple.
     *
     * @param kind   0 for double, 1 for float and 2 for int.
     * @param count  number of components.
     * @param source gives the component at an index.
     * @return the array.
     */
    private static Object components(final int kind, final int count,
                                     final IntFunction<Number> source) {
        return switch (kind) {
            case 0 -> {
                final var result = new double[count];
                for (var i = 0; i < count; i++) {
                    result[i] = source.apply(i).doubleValue();
                }
                yield result;
            }
            case 1 -> {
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
     * @return number of components and kind (0 double, 1 float, 2 int), or {@code null} if it is not a tuple.
     */
    private static int[] tupleInfo(final int type) {
        return switch (type) {
            case TYPE_MATRIX2D -> new int[]{4, 0};
            case TYPE_MATRIX3D -> new int[]{9, 0};
            case TYPE_MATRIX4D -> new int[]{MATRIX_SIZE, 0};
            case TYPE_VEC2D -> new int[]{2, 0};
            case TYPE_VEC2F -> new int[]{2, 1};
            case TYPE_VEC2I -> new int[]{2, 2};
            case TYPE_VEC3D -> new int[]{3, 0};
            case TYPE_VEC3F -> new int[]{3, 1};
            case TYPE_VEC3I -> new int[]{3, 2};
            case TYPE_VEC4D -> new int[]{4, 0};
            case TYPE_VEC4F -> new int[]{4, 1};
            case TYPE_VEC4I -> new int[]{4, 2};
            default -> null;
        };
    }

    /**
     * Decodes an array.
     *
     * @param rep     value representation.
     * @param type    type of the elements.
     * @param payload position of the data, or 0 for an empty array.
     * @return the array.
     */
    private Object arrayValue(final long rep, final int type, final long payload) {
        final var elementsPerComponent = tupleInfo(type);
        final var tupleSize = elementsPerComponent == null ? 1 : elementsPerComponent[0];
        if (payload == 0) {
            return switch (type) {
                case TYPE_TOKEN, TYPE_STRING, TYPE_ASSET -> new String[0];
                case TYPE_INT, TYPE_UINT -> new int[0];
                case TYPE_DOUBLE -> new double[0];
                default -> elementsPerComponent == null || elementsPerComponent[1] == 1 ? new float[0]
                        : elementsPerComponent[1] == 0 ? new double[0] : new int[0];
            };
        }
        var pos = (int) payload;
        final var count = (int) view.getLong(pos);
        pos += LONG_BYTES;
        if (isCompressed(rep)) {
            if (type != TYPE_INT && type != TYPE_UINT) {
                throw new IllegalArgumentException("Unsupported compressed array of type " + type);
            }
            final var size = (int) view.getLong(pos);
            return decodeIntegers(decompress(pos + LONG_BYTES, size), count);
        }
        final var start = pos;
        final var total = count * tupleSize;
        return switch (type) {
            case TYPE_INT, TYPE_UINT -> ints(start, total);
            case TYPE_FLOAT -> floats(start, total);
            case TYPE_DOUBLE -> doubles(start, total);
            case TYPE_TOKEN -> {
                final var result = new String[count];
                for (var i = 0; i < count; i++) {
                    result[i] = tokens[view.getInt(start + i * INT_BYTES)];
                }
                yield result;
            }
            case TYPE_STRING, TYPE_ASSET -> {
                final var result = new String[count];
                for (var i = 0; i < count; i++) {
                    result[i] = tokens[strings[view.getInt(start + i * INT_BYTES)]];
                }
                yield result;
            }
            default -> {
                if (elementsPerComponent == null) {
                    throw new IllegalArgumentException("Unsupported array of type " + type);
                }
                yield switch (elementsPerComponent[1]) {
                    case 0 -> doubles(start, total);
                    case 1 -> floats(start, total);
                    default -> ints(start, total);
                };
            }
        };
    }

    /**
     * Reads raw integers.
     *
     * @param start position of the first integer.
     * @param count number of integers.
     * @return the integers.
     */
    private int[] ints(final int start, final int count) {
        final var result = new int[count];
        for (var i = 0; i < count; i++) {
            result[i] = view.getInt(start + i * INT_BYTES);
        }
        return result;
    }

    /**
     * Reads raw floats.
     *
     * @param start position of the first float.
     * @param count number of floats.
     * @return the floats.
     */
    private float[] floats(final int start, final int count) {
        final var result = new float[count];
        for (var i = 0; i < count; i++) {
            result[i] = view.getFloat(start + i * Float.BYTES);
        }
        return result;
    }

    /**
     * Reads raw doubles.
     *
     * @param start position of the first double.
     * @param count number of doubles.
     * @return the doubles.
     */
    private double[] doubles(final int start, final int count) {
        final var result = new double[count];
        for (var i = 0; i < count; i++) {
            result[i] = view.getDouble(start + i * Double.BYTES);
        }
        return result;
    }

    /**
     * Reads a vector of tokens.
     *
     * @param pos position of the count.
     * @return the tokens.
     */
    private List<String> tokenVector(final int pos) {
        final var count = (int) view.getLong(pos);
        final var result = new ArrayList<String>();
        for (var i = 0; i < count; i++) {
            result.add(tokens[view.getInt(pos + LONG_BYTES + i * INT_BYTES)]);
        }
        return result;
    }

    /**
     * Reads a list operation of tokens or paths.
     *
     * @param type type of the list operation.
     * @param pos  position of its header.
     * @return the list operation.
     */
    private ListOp listOp(final int type, final int pos) {
        final var bits = data[pos] & BYTE_MASK;
        var cursor = pos + 1;
        final var lists = new ArrayList<List<String>>();
        for (final var bit : LIST_OP_ORDER) {
            if ((bits & bit) == 0) {
                continue;
            }
            final var count = (int) view.getLong(cursor);
            cursor += LONG_BYTES;
            final var items = new ArrayList<String>();
            for (var i = 0; i < count; i++) {
                final var index = view.getInt(cursor);
                cursor += INT_BYTES;
                items.add(type == TYPE_TOKEN_LIST_OP ? tokens[index] : paths[index]);
            }
            lists.add(items);
        }
        return new ListOp(bits, lists);
    }

    /**
     * Decompresses data framed as {@code TfFastCompression} does.
     *
     * @param pos  position of the framed data.
     * @param size number of framed bytes.
     * @return the decompressed bytes.
     */
    private byte[] decompress(final int pos, final int size) {
        final var out = new ByteArrayOutputStream();
        final var chunks = data[pos];
        if (chunks == 0) {
            lz4Block(pos + 1, pos + size, out);
        } else {
            var cursor = pos + 1;
            for (var i = 0; i < chunks; i++) {
                final var chunkSize = view.getInt(cursor);
                cursor += INT_BYTES;
                lz4Block(cursor, cursor + chunkSize, out);
                cursor += chunkSize;
            }
            if (cursor != pos + size) {
                throw new IllegalArgumentException("Wrong size of compressed data");
            }
        }
        return out.toByteArray();
    }

    /**
     * Decodes an LZ4 block, with matches too.
     *
     * @param start position of the block.
     * @param end   position after the block.
     * @param out   destination of the decoded bytes.
     */
    private void lz4Block(final int start, final int end, final ByteArrayOutputStream out) {
        final var block = new ByteArrayOutputStream();
        var pos = start;
        while (pos < end) {
            final var token = data[pos++] & BYTE_MASK;
            var literals = token >> TOKEN_SHIFT;
            if (literals == NIBBLE_MAX) {
                int extra;
                do {
                    extra = data[pos++] & BYTE_MASK;
                    literals += extra;
                } while (extra == LENGTH_CONTINUES);
            }
            block.write(data, pos, literals);
            pos += literals;
            if (pos >= end) {
                break;
            }
            final var offset = (data[pos] & BYTE_MASK) | ((data[pos + 1] & BYTE_MASK) << BYTE_BITS);
            pos += 2;
            var matchLength = token & NIBBLE_MAX;
            if (matchLength == NIBBLE_MAX) {
                int extra;
                do {
                    extra = data[pos++] & BYTE_MASK;
                    matchLength += extra;
                } while (extra == LENGTH_CONTINUES);
            }
            matchLength += MIN_MATCH;
            for (var i = 0; i < matchLength; i++) {
                final var bytes = block.toByteArray();
                block.write(bytes[bytes.length - offset]);
            }
        }
        final var bytes = block.toByteArray();
        out.write(bytes, 0, bytes.length);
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
    record ListOp(int bits, List<List<String>> lists) {

        /**
         * Gets the items of the first list.
         *
         * @return the items.
         */
        List<String> items() {
            return lists.get(0);
        }
    }
}
