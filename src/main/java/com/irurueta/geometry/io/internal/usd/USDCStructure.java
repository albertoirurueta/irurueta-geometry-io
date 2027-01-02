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

import com.irurueta.geometry.io.GeometryDataException;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Structure of a USDC (binary crate) layer: its version and its six sections (tokens, strings, fields, field sets,
 * paths and specs), as versions 0.7.0 to 0.12.0 store them. Values are not decoded: each field keeps its
 * {@link USDCValueRep value representation}.
 * <p>
 * The whole structure is kept in the heap, in proportion to the number of prims and properties, never to the size of
 * their values. It is stored in arrays of primitives; the text of a path is only built when it is asked for. Before
 * each section is allocated, the heap that the sections read so far need is estimated, and reading fails when it is
 * over half of the maximum heap of the virtual machine.
 * <p>
 * Every index that the structure holds is checked while it is read, so the accessors only fail for indexes that are
 * given by their callers, e.g. those found in values.
 */
public final class USDCStructure {

    /**
     * Name of the section of the tokens.
     */
    static final String SECTION_TOKENS = "TOKENS";

    /**
     * Name of the section of the strings.
     */
    static final String SECTION_STRINGS = "STRINGS";

    /**
     * Name of the section of the fields.
     */
    static final String SECTION_FIELDS = "FIELDS";

    /**
     * Name of the section of the field sets.
     */
    static final String SECTION_FIELDSETS = "FIELDSETS";

    /**
     * Name of the section of the paths.
     */
    static final String SECTION_PATHS = "PATHS";

    /**
     * Name of the section of the specs.
     */
    static final String SECTION_SPECS = "SPECS";

    /**
     * Number of bytes of the name of a section in the table of contents.
     */
    static final int SECTION_NAME_BYTES = 16;

    /**
     * Maximum number of sections of the table of contents.
     */
    static final int MAX_SECTIONS = 64;

    /**
     * Type of a spec: attribute.
     */
    static final int SPEC_ATTRIBUTE = 1;

    /**
     * Type of a spec: prim.
     */
    static final int SPEC_PRIM = 6;

    /**
     * Type of a spec: pseudo-root, which is the layer itself.
     */
    static final int SPEC_PSEUDO_ROOT = 7;

    /**
     * Type of a spec: relationship.
     */
    static final int SPEC_RELATIONSHIP = 8;

    /**
     * Largest number of characters of the text of a path.
     */
    static final int MAX_PATH_LENGTH = 1048576;

    /**
     * Largest number of fields of a spec.
     */
    static final int MAX_FIELDS_PER_SPEC = 4096;

    /**
     * Largest code of a type of spec.
     */
    private static final int MAX_SPEC_TYPE = 11;

    /**
     * Names of the sections that a layer must have.
     */
    private static final List<String> SECTIONS = List.of(SECTION_TOKENS, SECTION_STRINGS, SECTION_FIELDS,
            SECTION_FIELDSETS, SECTION_PATHS, SECTION_SPECS);

    /**
     * Only major number of the accepted versions.
     */
    private static final int VERSION_MAJOR = 0;

    /**
     * First accepted minor number.
     */
    private static final int FIRST_VERSION_MINOR = 7;

    /**
     * Last accepted minor number.
     */
    private static final int LAST_VERSION_MINOR = 12;

    /**
     * Number of bytes of the version in the header.
     */
    private static final int VERSION_BYTES = 8;

    /**
     * Number of bytes of an entry of the table of contents.
     */
    private static final int SECTION_BYTES = SECTION_NAME_BYTES + 2 * Long.BYTES;

    /**
     * Largest number of elements of an array of Java.
     */
    private static final int MAX_ARRAY_LENGTH = Integer.MAX_VALUE - 8;

    /**
     * Largest expansion of the compressed data.
     */
    private static final long MAX_EXPANSION = 255;

    /**
     * Number of bytes that are decompressed at once, a multiple of the size of a long.
     */
    private static final int BUFFER_SIZE = 8192;

    /**
     * Heap of a token, without its text: the string, its array and the reference to it.
     */
    private static final long TOKEN_HEAP = 56;

    /**
     * Heap of each byte of the text of the tokens: two in a string and one while it is being decoded.
     */
    private static final long TOKEN_BYTE_HEAP = 3;

    /**
     * Heap of a string.
     */
    private static final long STRING_HEAP = Integer.BYTES;

    /**
     * Heap of a field.
     */
    private static final long FIELD_HEAP = Integer.BYTES + Long.BYTES;

    /**
     * Heap of an entry of the field sets.
     */
    private static final long FIELD_SET_HEAP = Integer.BYTES;

    /**
     * Heap of a path: its parent, its element, its bit, the key that finds repetitions and its spec.
     */
    private static final long PATH_HEAP = 3L * Integer.BYTES + Long.BYTES + 2;

    /**
     * Value of a field set that ends a run.
     */
    private static final int END_OF_SET = -1;

    /**
     * Parent of the pseudo-root.
     */
    private static final int NO_PARENT = -1;

    /**
     * Parent of a path that the layer does not define.
     */
    private static final int UNDEFINED = -2;

    /**
     * Jump of an entry of the paths that has a child, which follows it, and no sibling.
     */
    private static final int JUMP_ONLY_CHILD = -1;

    /**
     * Jump of an entry of the paths that has neither child nor sibling.
     */
    private static final int JUMP_LEAF = -2;

    /**
     * Start of the messages of invalid data.
     */
    private static final String INVALID = "Invalid USDC layer: ";

    /**
     * Mask of a byte.
     */
    private static final int BYTE_MASK = 0xFF;

    /**
     * Number of numbers of a version, one byte each.
     */
    private static final int VERSION_NUMBERS = 3;

    /**
     * Separator of the numbers of a version.
     */
    private static final char DOT = '.';

    /**
     * Name of a token in messages.
     */
    private static final String TOKEN = "token";

    /**
     * Name of a field in messages.
     */
    private static final String FIELD = "field";

    /**
     * Name of a path in messages.
     */
    private static final String PATH = "path";

    /**
     * Link of a message with what follows.
     */
    private static final String OF = " of ";

    /**
     * Start of the position of a message.
     */
    private static final String AT_POSITION = " at position ";

    /**
     * Start of the messages of a wrong size.
     */
    private static final String WRONG_SIZE = INVALID + "wrong size ";

    /**
     * Layer that is read.
     */
    private final USDCInput input;

    /**
     * Heap that the sections are allowed to use.
     */
    private final long heapLimit;

    /**
     * Estimate of the heap that the sections read so far need.
     */
    private long heap;

    /**
     * Version of the layer, as text.
     */
    private final String version;

    /**
     * Tokens.
     */
    private String[] tokens;

    /**
     * Token of each string.
     */
    private int[] strings;

    /**
     * Token of the name of each field.
     */
    private int[] fieldTokens;

    /**
     * Value representation of each field.
     */
    private long[] fieldValues;

    /**
     * Runs of indexes of fields, each one ended by {@link #END_OF_SET}.
     */
    private int[] fieldSets;

    /**
     * Parent of each path.
     */
    private int[] parents;

    /**
     * Token of the last element of each path.
     */
    private int[] elements;

    /**
     * Paths that are of a property.
     */
    private BitSet properties;

    /**
     * Index of the path of the pseudo-root.
     */
    private int root;

    /**
     * Start of the field set of the spec of each path, or {@link #END_OF_SET} for a path without a spec.
     */
    private int[] specFieldSets;

    /**
     * Type of the spec of each path, or 0 for a path without a spec.
     */
    private byte[] specTypes;

    /**
     * Reads the structure of a layer.
     *
     * @param input     layer.
     * @param maxMemory maximum heap of the virtual machine; the sections can use half of it.
     * @throws IOException           if the layer cannot be read.
     * @throws GeometryDataException if the layer is invalid, of an unsupported version or too large for the heap.
     */
    private USDCStructure(final USDCInput input, final long maxMemory) throws IOException, GeometryDataException {
        this.input = input;
        heapLimit = maxMemory / 2;

        final var header = input.cursor(0, headerSize(input));
        final var magic = new byte[USDFormat.USDC_MAGIC.length()];
        header.readFully(magic, 0, magic.length);
        if (!USDFormat.USDC_MAGIC.equals(new String(magic, StandardCharsets.US_ASCII))) {
            throw new GeometryDataException("Not a USDC layer");
        }
        final var major = header.readByte() & BYTE_MASK;
        final var minor = header.readByte() & BYTE_MASK;
        final var patch = header.readByte() & BYTE_MASK;
        version = String.valueOf(major) + DOT + minor + DOT + patch;
        if (!isAccepted(major, minor)) {
            throw new GeometryDataException("Unsupported USDC version " + version + ", expected 0.7.0 to 0.12.0");
        }
        header.skip((long) VERSION_BYTES - VERSION_NUMBERS);

        final var sections = readTableOfContents(header.readLong());
        readTokens(sections.get(SECTION_TOKENS));
        readStrings(sections.get(SECTION_STRINGS));
        readFields(sections.get(SECTION_FIELDS));
        readFieldSets(sections.get(SECTION_FIELDSETS));
        readPaths(sections.get(SECTION_PATHS));
        readSpecs(sections.get(SECTION_SPECS));
    }

    /**
     * Indicates whether the first bytes of a file are the header of a layer that can be read: a complete header of an
     * accepted version. Nothing else of the layer is checked.
     *
     * @param head first bytes of the file.
     * @return true if the header is complete and its version is accepted.
     */
    public static boolean isReadableHeader(final byte[] head) {
        final var magic = USDFormat.USDC_MAGIC;
        return head.length >= USDFormat.USDC_HEADER_SIZE
                && magic.equals(new String(head, 0, magic.length(), StandardCharsets.US_ASCII))
                && isAccepted(head[magic.length()] & BYTE_MASK, head[magic.length() + 1] & BYTE_MASK);
    }

    /**
     * Reads the structure of a layer, limited to half of the maximum heap of the virtual machine.
     *
     * @param input layer.
     * @return the structure.
     * @throws IOException           if the layer cannot be read.
     * @throws GeometryDataException if the layer is invalid, of an unsupported version or too large for the heap.
     */
    static USDCStructure read(final USDCInput input) throws IOException, GeometryDataException {
        return read(input, Runtime.getRuntime().maxMemory());
    }

    /**
     * Reads the structure of a layer.
     *
     * @param input     layer.
     * @param maxMemory maximum heap of the virtual machine; the sections can use half of it.
     * @return the structure.
     * @throws IOException           if the layer cannot be read.
     * @throws GeometryDataException if the layer is invalid, of an unsupported version or too large for the heap.
     */
    static USDCStructure read(final USDCInput input, final long maxMemory)
            throws IOException, GeometryDataException {
        Objects.requireNonNull(input);
        return new USDCStructure(input, maxMemory);
    }

    /**
     * Gets the version of the layer.
     *
     * @return major, minor and patch numbers separated by dots.
     */
    String version() {
        return version;
    }

    /**
     * Gets the number of tokens.
     *
     * @return number of tokens.
     */
    int tokenCount() {
        return tokens.length;
    }

    /**
     * Gets a token.
     *
     * @param index index of the token.
     * @return the token.
     * @throws GeometryDataException if there is no such token.
     */
    String token(final long index) throws GeometryDataException {
        return tokens[checkIndex(index, tokens.length, TOKEN)];
    }

    /**
     * Gets the number of strings.
     *
     * @return number of strings.
     */
    int stringCount() {
        return strings.length;
    }

    /**
     * Gets a string.
     *
     * @param index index of the string.
     * @return the string.
     * @throws GeometryDataException if there is no such string.
     */
    String string(final long index) throws GeometryDataException {
        return tokens[strings[checkIndex(index, strings.length, "string")]];
    }

    /**
     * Gets the number of fields.
     *
     * @return number of fields.
     */
    int fieldCount() {
        return fieldTokens.length;
    }

    /**
     * Gets the name of a field.
     *
     * @param field index of the field.
     * @return its name.
     * @throws GeometryDataException if there is no such field.
     */
    String fieldName(final int field) throws GeometryDataException {
        return tokens[fieldTokens[checkIndex(field, fieldTokens.length, FIELD)]];
    }

    /**
     * Gets the value of a field.
     *
     * @param field index of the field.
     * @return its value representation.
     * @throws GeometryDataException if there is no such field.
     */
    long fieldValue(final int field) throws GeometryDataException {
        return fieldValues[checkIndex(field, fieldValues.length, FIELD)];
    }

    /**
     * Gets the number of paths, including those that the layer does not define.
     *
     * @return number of paths.
     */
    int pathCount() {
        return parents.length;
    }

    /**
     * Gets the path of the pseudo-root.
     *
     * @return index of the path.
     */
    int rootPath() {
        return root;
    }

    /**
     * Indicates if the layer defines a path.
     *
     * @param path index of the path, which can be any number.
     * @return true if it is defined.
     */
    boolean hasPath(final long path) {
        return path >= 0 && path < parents.length && parents[(int) path] != UNDEFINED;
    }

    /**
     * Gets the parent of a path.
     *
     * @param path index of the path.
     * @return index of its parent, or -1 for the pseudo-root.
     * @throws GeometryDataException if the path is not defined.
     */
    int parent(final long path) throws GeometryDataException {
        return parents[checkPath(path)];
    }

    /**
     * Indicates if a path is of a property.
     *
     * @param path index of the path.
     * @return true if it is.
     * @throws GeometryDataException if the path is not defined.
     */
    boolean isProperty(final long path) throws GeometryDataException {
        return properties.get(checkPath(path));
    }

    /**
     * Gets the name of the last element of a path.
     *
     * @param path index of the path.
     * @return the name, empty for the pseudo-root.
     * @throws GeometryDataException if the path is not defined.
     */
    String name(final long path) throws GeometryDataException {
        final var index = checkPath(path);
        return index == root ? "" : tokens[elements[index]];
    }

    /**
     * Builds the text of a path.
     *
     * @param path index of the path.
     * @return the path, e.g. {@code /Root/Mesh.points}.
     * @throws GeometryDataException if the path is not defined or it has over {@value #MAX_PATH_LENGTH} characters.
     */
    String path(final long path) throws GeometryDataException {
        var current = checkPath(path);
        if (current == root) {
            return "/";
        }
        // names are shared by paths, so a small layer can have paths of any length
        if (pathLength(path) > MAX_PATH_LENGTH) {
            throw new GeometryDataException(INVALID + "a path has over " + MAX_PATH_LENGTH + " characters");
        }
        // the depth was limited while reading
        final var chain = new int[USDAParser.MAX_PRIM_DEPTH + 1];
        var length = 0;
        while (current != root) {
            chain[length++] = current;
            current = parents[current];
        }
        final var builder = new StringBuilder();
        for (var i = length - 1; i >= 0; i--) {
            final var name = tokens[elements[chain[i]]];
            if (properties.get(chain[i])) {
                builder.append(DOT);
            } else if (!name.startsWith("{") && (builder.isEmpty() || builder.charAt(builder.length() - 1) != '}')) {
                // a variant selection, and a child of one, have no separator
                builder.append('/');
            }
            builder.append(name);
        }
        return builder.toString();
    }

    /**
     * Gets the number of characters of the text of a path, without building it.
     *
     * @param path index of the path.
     * @return number of characters, which can include a few separators that the text does not have.
     * @throws GeometryDataException if the path is not defined.
     */
    long pathLength(final long path) throws GeometryDataException {
        var result = 0L;
        for (var current = checkPath(path); current != root; current = parents[current]) {
            result += 1L + tokens[elements[current]].length();
        }
        return result;
    }

    /**
     * Indicates if a path has a spec.
     *
     * @param path index of the path, which can be any number.
     * @return true if it has one.
     */
    boolean hasSpec(final long path) {
        return path >= 0 && path < specTypes.length && specTypes[(int) path] != 0;
    }

    /**
     * Gets the type of the spec of a path.
     *
     * @param path index of the path.
     * @return type of the spec, e.g. {@link #SPEC_PRIM}.
     * @throws GeometryDataException if the path has no spec.
     */
    int specType(final long path) throws GeometryDataException {
        return specTypes[checkSpec(path)];
    }

    /**
     * Gets the fields of the spec of a path.
     *
     * @param path index of the path.
     * @return new array with the indexes of the fields.
     * @throws GeometryDataException if the path has no spec or it has over {@value #MAX_FIELDS_PER_SPEC} fields.
     */
    int[] fields(final long path) throws GeometryDataException {
        final var start = specFieldSets[checkSpec(path)];
        var end = start;
        while (fieldSets[end] != END_OF_SET) {
            // a field set is shared by specs and copied for each one, so a huge one would take quadratic time
            if (end - start == MAX_FIELDS_PER_SPEC) {
                throw new GeometryDataException(INVALID + "a spec has over " + MAX_FIELDS_PER_SPEC + " fields");
            }
            end++;
        }
        return Arrays.copyOfRange(fieldSets, start, end);
    }

    /**
     * Gets the number of bytes of the header, limited to the size of the layer.
     *
     * @param input layer.
     * @return number of bytes.
     * @throws GeometryDataException if the layer is shorter than its header.
     */
    private static int headerSize(final USDCInput input) throws GeometryDataException {
        try {
            input.cursor(0, USDFormat.USDC_HEADER_SIZE);
        } catch (final GeometryDataException e) {
            throw new GeometryDataException(INVALID + "it is shorter than its header", e);
        }
        return USDFormat.USDC_HEADER_SIZE;
    }

    /**
     * Indicates if a version of the format can be read.
     *
     * @param major major number.
     * @param minor minor number.
     * @return true if it is accepted.
     */
    private static boolean isAccepted(final int major, final int minor) {
        return major == VERSION_MAJOR && minor >= FIRST_VERSION_MINOR && minor <= LAST_VERSION_MINOR;
    }

    /**
     * Checks an index.
     *
     * @param index index.
     * @param count number of elements.
     * @param what  name of the elements.
     * @return the index.
     * @throws GeometryDataException if the index is out of range.
     */
    private static int checkIndex(final long index, final int count, final String what)
            throws GeometryDataException {
        if (index < 0 || index >= count) {
            throw new GeometryDataException(INVALID + "wrong index of " + what + " " + index + OF + count);
        }
        return (int) index;
    }

    /**
     * Reads a count of elements.
     *
     * @param cursor cursor of a section.
     * @return the count.
     * @throws IOException           if the layer cannot be read.
     * @throws GeometryDataException if the count is negative or too large for an array.
     */
    private static int readCount(final USDCInput.Cursor cursor) throws IOException, GeometryDataException {
        final var position = cursor.position();
        final var count = cursor.readLong();
        if (count < 0 || count > MAX_ARRAY_LENGTH) {
            throw new GeometryDataException(INVALID + "wrong count " + count + AT_POSITION + position);
        }
        return (int) count;
    }

    /**
     * Reads the size of a block of compressed data.
     *
     * @param cursor cursor of a section, left at the start of the block.
     * @return number of bytes of the block.
     * @throws IOException           if the layer cannot be read.
     * @throws GeometryDataException if the block does not fit in the section.
     */
    private static long readSize(final USDCInput.Cursor cursor) throws IOException, GeometryDataException {
        final var position = cursor.position();
        final var size = cursor.readLong();
        if (size < 0 || size > cursor.remaining()) {
            throw new GeometryDataException(WRONG_SIZE + size + AT_POSITION + position);
        }
        return size;
    }

    /**
     * Builds the error of a tree of paths whose jumps are wrong.
     *
     * @return the error.
     */
    private static GeometryDataException wrongTree() {
        return new GeometryDataException(INVALID + "wrong tree of paths");
    }

    /**
     * Checks that a path is defined.
     *
     * @param path index of the path.
     * @return the index.
     * @throws GeometryDataException if it is not defined.
     */
    private int checkPath(final long path) throws GeometryDataException {
        if (!hasPath(path)) {
            throw new GeometryDataException(INVALID + "wrong index of path " + path);
        }
        return (int) path;
    }

    /**
     * Checks that a path has a spec.
     *
     * @param path index of the path.
     * @return the index.
     * @throws GeometryDataException if it has none.
     */
    private int checkSpec(final long path) throws GeometryDataException {
        if (!hasSpec(path)) {
            throw new GeometryDataException(INVALID + "no spec for the path of index " + path);
        }
        return (int) path;
    }

    /**
     * Adds to the estimate of the heap, before something is allocated.
     *
     * @param bytes number of bytes that are going to be allocated.
     * @throws GeometryDataException if the sections need more than the limit.
     */
    private void reserve(final long bytes) throws GeometryDataException {
        heap += bytes;
        if (heap > heapLimit) {
            throw new GeometryDataException("The prims and properties of a USDC layer need about " + heap
                    + " bytes of memory, over the limit of " + heapLimit + " bytes (half of the maximum heap)");
        }
    }

    /**
     * Reads the table of contents.
     *
     * @param offset position of the table.
     * @return cursor of each known section, by name.
     * @throws IOException           if the layer cannot be read.
     * @throws GeometryDataException if the table is invalid or a section is missing.
     */
    private Map<String, Range> readTableOfContents(final long offset) throws IOException, GeometryDataException {
        final var length = input.length();
        if (offset < USDFormat.USDC_HEADER_SIZE || offset > length - Long.BYTES) {
            throw new GeometryDataException(INVALID + "wrong position of the table of contents " + offset);
        }
        final var cursor = input.cursor(offset, length);
        final var count = cursor.readLong();
        if (count < 0 || count > MAX_SECTIONS || count > cursor.remaining() / SECTION_BYTES) {
            throw new GeometryDataException(INVALID + "wrong number of sections " + count);
        }
        final var result = new HashMap<String, Range>();
        final var bytes = new byte[SECTION_NAME_BYTES];
        for (var i = 0; i < count; i++) {
            cursor.readFully(bytes, 0, bytes.length);
            var size = 0;
            while (size < bytes.length && bytes[size] != 0) {
                size++;
            }
            final var name = new String(bytes, 0, size, StandardCharsets.US_ASCII);
            final var start = cursor.readLong();
            final var sectionSize = cursor.readLong();
            if (start < USDFormat.USDC_HEADER_SIZE || start > length || sectionSize < 0
                    || sectionSize > length - start) {
                throw new GeometryDataException(INVALID + "section out of the layer: " + name);
            }
            if (SECTIONS.contains(name) && result.put(name, new Range(start, sectionSize)) != null) {
                throw new GeometryDataException(INVALID + "repeated section: " + name);
            }
        }
        for (final var name : SECTIONS) {
            if (!result.containsKey(name)) {
                throw new GeometryDataException(INVALID + "missing section: " + name);
            }
        }
        return result;
    }

    /**
     * Gets a cursor over a section.
     *
     * @param range range of the section.
     * @return the cursor.
     * @throws GeometryDataException never, the range is already checked.
     */
    private USDCInput.Cursor cursor(final Range range) throws GeometryDataException {
        return input.cursor(range.start(), range.start() + range.size());
    }

    /**
     * Finds the next block of compressed integers of a section and checks that it can hold them.
     *
     * @param cursor cursor of the section, left after the block.
     * @param count  number of integers of the block.
     * @return range of the compressed bytes.
     * @throws IOException           if the layer cannot be read.
     * @throws GeometryDataException if the block is invalid.
     */
    private Range integerBlock(final USDCInput.Cursor cursor, final int count)
            throws IOException, GeometryDataException {
        final var size = readSize(cursor);
        USDCIntegerDecoder.checkCount(count, size, Integer.BYTES);
        final var result = new Range(cursor.position(), size);
        cursor.skip(size);
        return result;
    }

    /**
     * Creates the decoder of a block of integers.
     *
     * @param block range of the compressed bytes.
     * @param count number of integers.
     * @return decoder.
     * @throws IOException           if the layer cannot be read.
     * @throws GeometryDataException if the block is invalid.
     */
    private USDCIntegerDecoder decoder(final Range block, final int count) throws IOException, GeometryDataException {
        return new USDCIntegerDecoder(input, block.start(), block.size(), count, false);
    }

    /**
     * Reads the section of the tokens, which are NUL-terminated strings in UTF-8, compressed together.
     *
     * @param range range of the section.
     * @throws IOException           if the layer cannot be read.
     * @throws GeometryDataException if the section is invalid.
     */
    private void readTokens(final Range range) throws IOException, GeometryDataException {
        final var cursor = cursor(range);
        final var count = readCount(cursor);
        final var size = cursor.readLong();
        final var compressedSize = readSize(cursor);
        if (size < 0 || size > MAX_ARRAY_LENGTH || size > compressedSize * MAX_EXPANSION || count > size) {
            throw new GeometryDataException(WRONG_SIZE + size + OF + count + " tokens");
        }
        reserve(count * TOKEN_HEAP + size * TOKEN_BYTE_HEAP);
        tokens = new String[count];
        if (size == 0) {
            return;
        }

        final var decoder = new USDCBlockDecoder(input.cursor(cursor.position(), cursor.position() + compressedSize),
                size);
        final var buffer = new byte[(int) Math.min(BUFFER_SIZE, size)];
        final var pending = new ByteArrayOutputStream();
        var index = 0;
        var left = size;
        while (left > 0) {
            final var read = decoder.read(buffer, 0, (int) Math.min(buffer.length, left));
            if (read == 0) {
                throw new GeometryDataException(INVALID + "the tokens end early");
            }
            var start = 0;
            for (var i = 0; i < read; i++) {
                if (buffer[i] == 0) {
                    if (index == count) {
                        throw new GeometryDataException(INVALID + "more tokens than " + count);
                    }
                    pending.write(buffer, start, i - start);
                    tokens[index++] = pending.toString(StandardCharsets.UTF_8);
                    pending.reset();
                    start = i + 1;
                }
            }
            pending.write(buffer, start, read - start);
            left -= read;
        }
        if (index != count || pending.size() > 0 || !decoder.isAtEnd()) {
            throw new GeometryDataException(INVALID + "the tokens do not match their number " + count);
        }
    }

    /**
     * Reads the section of the strings, which are indexes of tokens.
     *
     * @param range range of the section.
     * @throws IOException           if the layer cannot be read.
     * @throws GeometryDataException if the section is invalid.
     */
    private void readStrings(final Range range) throws IOException, GeometryDataException {
        final var cursor = cursor(range);
        final var count = readCount(cursor);
        if (count > cursor.remaining() / Integer.BYTES) {
            throw new GeometryDataException(INVALID + "wrong number of strings " + count);
        }
        reserve(count * STRING_HEAP);
        strings = new int[count];
        for (var i = 0; i < count; i++) {
            strings[i] = checkIndex(cursor.readInt(), tokens.length, TOKEN);
        }
    }

    /**
     * Reads the section of the fields: a block with the token of the name of each one, and their value
     * representations, compressed together.
     *
     * @param range range of the section.
     * @throws IOException           if the layer cannot be read.
     * @throws GeometryDataException if the section is invalid.
     */
    private void readFields(final Range range) throws IOException, GeometryDataException {
        final var cursor = cursor(range);
        final var count = readCount(cursor);
        final var names = integerBlock(cursor, count);
        final var compressedSize = readSize(cursor);
        final var size = (long) count * Long.BYTES;
        if (size > compressedSize * MAX_EXPANSION) {
            throw new GeometryDataException(INVALID + "wrong number of fields " + count);
        }
        reserve(count * FIELD_HEAP);

        fieldTokens = new int[count];
        final var decoder = decoder(names, count);
        for (var i = 0; i < count; i++) {
            fieldTokens[i] = checkIndex(decoder.nextInt(), tokens.length, TOKEN);
        }

        fieldValues = new long[count];
        if (count == 0) {
            return;
        }
        final var values = new USDCBlockDecoder(
                input.cursor(cursor.position(), cursor.position() + compressedSize), size);
        final var buffer = new byte[(int) Math.min(BUFFER_SIZE, size)];
        final var view = ByteBuffer.wrap(buffer).order(ByteOrder.LITTLE_ENDIAN);
        var index = 0;
        while (index < count) {
            final var wanted = (int) Math.min(buffer.length, (long) (count - index) * Long.BYTES);
            if (values.read(buffer, 0, wanted) < wanted) {
                throw new GeometryDataException(INVALID + "the values of the fields end early");
            }
            for (var i = 0; i < wanted; i += Long.BYTES) {
                fieldValues[index++] = view.getLong(i);
            }
        }
        if (!values.isAtEnd()) {
            throw new GeometryDataException(INVALID + "the values of the fields are more than " + count);
        }
    }

    /**
     * Reads the section of the field sets.
     *
     * @param range range of the section.
     * @throws IOException           if the layer cannot be read.
     * @throws GeometryDataException if the section is invalid.
     */
    private void readFieldSets(final Range range) throws IOException, GeometryDataException {
        final var cursor = cursor(range);
        final var count = readCount(cursor);
        final var block = integerBlock(cursor, count);
        reserve(count * FIELD_SET_HEAP);

        fieldSets = new int[count];
        final var decoder = decoder(block, count);
        for (var i = 0; i < count; i++) {
            final var field = decoder.nextInt();
            fieldSets[i] = field == END_OF_SET ? END_OF_SET : checkIndex(field, fieldTokens.length, FIELD);
        }
        if (count > 0 && fieldSets[count - 1] != END_OF_SET) {
            throw new GeometryDataException(INVALID + "the last field set does not end");
        }
    }

    /**
     * Reads the section of the paths: the tree of the paths in depth-first order, as three blocks with the index of
     * the path of each entry, the token of its element (negative for a property) and its jump. The tree is built
     * without recursion: entries are visited once, in order, and each jump must agree with the place where the
     * subtree of the entry ends.
     *
     * @param range range of the section.
     * @throws IOException           if the layer cannot be read.
     * @throws GeometryDataException if the section is invalid.
     */
    private void readPaths(final Range range) throws IOException, GeometryDataException {
        final var cursor = cursor(range);
        final var pathCount = readCount(cursor);
        final var count = readCount(cursor);
        if (count < 1 || count > pathCount) {
            throw new GeometryDataException(INVALID + "wrong numbers of paths " + pathCount + " and " + count);
        }
        USDCIntegerDecoder.checkCount(pathCount, range.size(), Integer.BYTES);
        final var indexBlock = integerBlock(cursor, count);
        final var elementBlock = integerBlock(cursor, count);
        final var jumpBlock = integerBlock(cursor, count);
        reserve(pathCount * PATH_HEAP);

        parents = new int[pathCount];
        Arrays.fill(parents, UNDEFINED);
        elements = new int[pathCount];
        properties = new BitSet(pathCount);
        final var keys = new long[count - 1];

        final var indexes = decoder(indexBlock, count);
        final var names = decoder(elementBlock, count);
        final var jumps = decoder(jumpBlock, count);
        // pending siblings, one at most for each level of the tree
        final var siblings = new int[USDAParser.MAX_PRIM_DEPTH + 2];
        final var siblingParents = new int[siblings.length];
        final var siblingDepths = new int[siblings.length];
        var pending = 0;
        var parent = NO_PARENT;
        var parentDepth = -1;
        for (var i = 0; i < count; i++) {
            final var index = checkIndex(indexes.nextInt(), pathCount, PATH);
            final var element = names.nextInt();
            final var jump = jumps.nextInt();
            if (parents[index] != UNDEFINED) {
                throw new GeometryDataException(INVALID + "the path of index " + index + " is defined twice");
            }
            parents[index] = parent;
            final var depth = parentDepth + 1;
            if (i == 0) {
                root = index;
                if (jump != JUMP_LEAF && jump != JUMP_ONLY_CHILD) {
                    throw new GeometryDataException(INVALID + "the root of the paths has a sibling");
                }
            } else {
                final var property = element < 0;
                // the token of the minimum integer has no positive value and is rejected too
                elements[index] = checkIndex(Math.abs((long) element), tokens.length, TOKEN);
                properties.set(index, property);
                // a property can be one level deeper than the deepest prim
                if (depth > USDAParser.MAX_PRIM_DEPTH + (property ? 1 : 0)) {
                    throw new GeometryDataException("Prims nested over the limit of " + USDAParser.MAX_PRIM_DEPTH);
                }
                keys[i - 1] = (long) parent << Integer.SIZE | Integer.toUnsignedLong(element);
            }

            final var hasChild = jump == JUMP_ONLY_CHILD || jump > 0;
            final var last = i == count - 1;
            if (jump < JUMP_LEAF || jump == 1 || jump > count - 1 - i || last && jump != JUMP_LEAF) {
                throw wrongTree();
            }
            if (jump > 0) {
                siblings[pending] = i + jump;
                siblingParents[pending] = parent;
                siblingDepths[pending] = parentDepth;
                pending++;
            }
            if (hasChild) {
                parent = index;
                parentDepth = depth;
            } else if (jump == JUMP_LEAF) {
                if (pending > 0) {
                    pending--;
                    if (siblings[pending] != i + 1) {
                        throw wrongTree();
                    }
                    parent = siblingParents[pending];
                    parentDepth = siblingDepths[pending];
                } else if (!last) {
                    throw wrongTree();
                }
            }
        }

        Arrays.sort(keys);
        for (var i = 1; i < keys.length; i++) {
            if (keys[i] == keys[i - 1]) {
                throw new GeometryDataException(INVALID + "repeated path with element "
                        + tokens[Math.abs((int) keys[i])]);
            }
        }
    }

    /**
     * Reads the section of the specs: three blocks with the path, the field set and the type of each one.
     *
     * @param range range of the section.
     * @throws IOException           if the layer cannot be read.
     * @throws GeometryDataException if the section is invalid.
     */
    private void readSpecs(final Range range) throws IOException, GeometryDataException {
        final var cursor = cursor(range);
        final var count = readCount(cursor);
        if (count > parents.length) {
            throw new GeometryDataException(INVALID + "more specs than paths: " + count);
        }
        final var pathBlock = integerBlock(cursor, count);
        final var setBlock = integerBlock(cursor, count);
        final var typeBlock = integerBlock(cursor, count);

        // their heap is part of that of the paths
        specFieldSets = new int[parents.length];
        specTypes = new byte[parents.length];
        final var paths = decoder(pathBlock, count);
        final var sets = decoder(setBlock, count);
        final var types = decoder(typeBlock, count);
        for (var i = 0; i < count; i++) {
            final var path = checkPath(paths.nextInt());
            final var set = checkIndex(sets.nextInt(), fieldSets.length, "field set");
            final var type = types.nextInt();
            if (set > 0 && fieldSets[set - 1] != END_OF_SET) {
                throw new GeometryDataException(INVALID + "no field set starts at " + set);
            }
            if (type < SPEC_ATTRIBUTE || type > MAX_SPEC_TYPE || type == SPEC_PSEUDO_ROOT != (path == root)) {
                throw new GeometryDataException(INVALID + "wrong type of spec " + type + OF + path(path));
            }
            if (specTypes[path] != 0) {
                throw new GeometryDataException(INVALID + "two specs for " + path(path));
            }
            specFieldSets[path] = set;
            specTypes[path] = (byte) type;
        }
        if (specTypes[root] == 0) {
            throw new GeometryDataException(INVALID + "the pseudo-root has no spec");
        }
    }

    /**
     * Range of the bytes of a layer.
     *
     * @param start position of the first byte.
     * @param size  number of bytes.
     */
    private record Range(long start, long size) {
    }
}
