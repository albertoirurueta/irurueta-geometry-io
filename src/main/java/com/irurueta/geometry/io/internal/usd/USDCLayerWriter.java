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
import com.irurueta.geometry.io.USDUpAxis;
import com.irurueta.geometry.io.internal.core.UTF8Encoder;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Writes the calls of {@link USDLayerWriter} as a crate (USDC) file of version 0.8.0, the binary encoding of OpenUSD
 * (specified only by {@code crateFile.cpp}). Every call describes the same prims, properties and values as
 * {@link USDALayerWriter}, so {@code usdcat} prints the same text for both.
 * <p>
 * The file is written to a {@link File}, because the header, which comes first, is completed at the end (it holds the
 * position of the table of contents). Values (arrays and out-of-line scalars) are written in the order of the calls,
 * and when the layer ends the six structural sections follow: {@code TOKENS}, {@code STRINGS}, {@code FIELDS},
 * {@code FIELDSETS}, {@code PATHS} and {@code SPECS}, and the table of contents. Their integers use the coding of
 * OpenUSD and LZ4 blocks made only of literals ({@link USDCCompression}).
 * <p>
 * Arrays of floats and of integers are written raw, aligned to 8 bytes and straight from the arrays of the caller,
 * which are never kept. The exceptions are the arrays of equal integers written by
 * {@link #constantIntArray(String, int, long)} and, when enabled with {@link #setCompressedIntArrayLimit(int)}, the
 * integer arrays written by {@link #intArray(String, int[], int)}; those of at least {@value #MIN_COMPRESSED_ARRAY}
 * elements are compressed, as OpenUSD does.
 * <p>
 * Memory: only tokens, strings, paths, fields, sets of fields and specs are kept in the heap, in primitive arrays that
 * grow with the number of prims and properties, never with the number of vertices or faces. Positions are
 * {@code long}. This class does not use {@code GLTFBufferOutput}: that class stages several buffers and keeps the
 * locations of its arrays, while this one needs only a little-endian block over a single file whose header is
 * rewritten at the end.
 * <p>
 * The output is deterministic: the same calls give the same bytes.
 */
public class USDCLayerWriter extends USDLayerWriter {

    /**
     * Default size in bytes of the block that is written to the file at once.
     */
    static final int DEFAULT_BUFFER_SIZE = 65536;

    /**
     * Number of elements from which OpenUSD compresses an array of integers; shorter arrays are always raw.
     */
    static final int MIN_COMPRESSED_ARRAY = 16;

    /**
     * Smallest block size.
     */
    private static final int MIN_BUFFER_SIZE = 16;

    /**
     * Alignment in bytes of the arrays written raw.
     */
    private static final int ALIGNMENT = 8;

    /**
     * Number of bytes of an integer.
     */
    private static final int INT_BYTES = 4;

    /**
     * Number of bytes of a long.
     */
    private static final int LONG_BYTES = 8;

    /**
     * Number of bytes of the name of a section in the table of contents.
     */
    private static final int SECTION_NAME_BYTES = 16;

    /**
     * Number of reserved bytes at the end of the header.
     */
    private static final int RESERVED_BYTES = 64;

    /**
     * Largest number of bytes of an array or an out-of-line value that is compared with the previous ones to write
     * it only once.
     */
    private static final int DEDUP_LIMIT = 1024;

    /**
     * Shift of the type in a value representation.
     */
    private static final int TYPE_SHIFT = 48;

    /**
     * Position of the bit of a value representation that marks an array.
     */
    private static final int ARRAY_BIT_POSITION = 63;

    /**
     * Position of the bit of a value representation that marks an inlined value.
     */
    private static final int INLINED_BIT_POSITION = 62;

    /**
     * Position of the bit of a value representation that marks a compressed array.
     */
    private static final int COMPRESSED_BIT_POSITION = 61;

    /**
     * Jump value of a prim that has a child but no sibling.
     */
    private static final int JUMP_ONLY_CHILD = -1;

    /**
     * Jump value of a prim that has neither child nor sibling.
     */
    private static final int JUMP_LEAF = -2;

    /**
     * Bit of a value representation that marks an array.
     */
    private static final long ARRAY_BIT = 1L << ARRAY_BIT_POSITION;

    /**
     * Bit of a value representation that marks an inlined value.
     */
    private static final long INLINED_BIT = 1L << INLINED_BIT_POSITION;

    /**
     * Bit of a value representation that marks a compressed array.
     */
    private static final long COMPRESSED_BIT = 1L << COMPRESSED_BIT_POSITION;

    /**
     * Mask of 32 bits.
     */
    private static final long INT_MASK = 0xFFFFFFFFL;

    /**
     * Mask of a byte.
     */
    private static final int BYTE_MASK = 0xFF;

    /**
     * Number of bits of a byte.
     */
    private static final int BYTE_BITS = 8;

    /**
     * Number of bits of the token of a key of a path.
     */
    private static final int TOKEN_BITS = 31;

    /**
     * Smallest integer that a signed byte holds.
     */
    private static final int MIN_BYTE = -128;

    /**
     * Largest integer that a signed byte holds.
     */
    private static final int MAX_BYTE = 127;

    /**
     * Largest integer that an unsigned byte holds.
     */
    private static final int MAX_UNSIGNED_BYTE = 255;

    /**
     * Code of the type of a value: {@code bool}.
     */
    private static final int T_BOOL = 1;

    /**
     * Code of the type of a value: {@code uchar}.
     */
    private static final int T_UCHAR = 2;

    /**
     * Code of the type of a value: {@code int}.
     */
    private static final int T_INT = 3;

    /**
     * Code of the type of a value: {@code uint}.
     */
    private static final int T_UINT = 4;

    /**
     * Code of the type of a value: {@code int64}.
     */
    private static final int T_INT64 = 5;

    /**
     * Code of the type of a value: {@code uint64}.
     */
    private static final int T_UINT64 = 6;

    /**
     * Code of the type of a value: {@code float}.
     */
    private static final int T_FLOAT = 8;

    /**
     * Code of the type of a value: {@code double}.
     */
    private static final int T_DOUBLE = 9;

    /**
     * Code of the type of a value: {@code string}.
     */
    private static final int T_STRING = 10;

    /**
     * Code of the type of a value: {@code token}.
     */
    private static final int T_TOKEN = 11;

    /**
     * Code of the type of a value: {@code asset}.
     */
    private static final int T_ASSET = 12;

    /**
     * Code of the type of a value: {@code matrix2d}.
     */
    private static final int T_MATRIX2D = 13;

    /**
     * Code of the type of a value: {@code matrix3d}.
     */
    private static final int T_MATRIX3D = 14;

    /**
     * Code of the type of a value: {@code matrix4d}.
     */
    private static final int T_MATRIX4D = 15;

    /**
     * Code of the type of a value: {@code double2}.
     */
    private static final int T_VEC2D = 19;

    /**
     * Code of the type of a value: {@code float2}.
     */
    private static final int T_VEC2F = 20;

    /**
     * Code of the type of a value: {@code int2}.
     */
    private static final int T_VEC2I = 22;

    /**
     * Code of the type of a value: {@code double3}.
     */
    private static final int T_VEC3D = 23;

    /**
     * Code of the type of a value: {@code float3}.
     */
    private static final int T_VEC3F = 24;

    /**
     * Code of the type of a value: {@code int3}.
     */
    private static final int T_VEC3I = 26;

    /**
     * Code of the type of a value: {@code double4}.
     */
    private static final int T_VEC4D = 27;

    /**
     * Code of the type of a value: {@code float4}.
     */
    private static final int T_VEC4F = 28;

    /**
     * Code of the type of a value: {@code int4}.
     */
    private static final int T_VEC4I = 30;

    /**
     * Code of the type of a value: list of tokens with operations.
     */
    private static final int T_TOKEN_LIST_OP = 32;

    /**
     * Code of the type of a value: list of paths with operations.
     */
    private static final int T_PATH_LIST_OP = 34;

    /**
     * Code of the type of a value: vector of tokens.
     */
    private static final int T_TOKEN_VECTOR = 41;

    /**
     * Code of the type of a value: specifier of a prim.
     */
    private static final int T_SPECIFIER = 42;

    /**
     * Code of the type of a value: variability of a property.
     */
    private static final int T_VARIABILITY = 44;

    /**
     * Code of a spec: attribute.
     */
    private static final int SPEC_ATTRIBUTE = 1;

    /**
     * Code of a spec: prim.
     */
    private static final int SPEC_PRIM = 6;

    /**
     * Code of a spec: pseudo root.
     */
    private static final int SPEC_PSEUDO_ROOT = 7;

    /**
     * Code of a spec: relationship.
     */
    private static final int SPEC_RELATIONSHIP = 8;

    /**
     * Header of a list operation with explicit items.
     */
    private static final int LIST_EXPLICIT = 3;

    /**
     * Header of a list operation with prepended items.
     */
    private static final int LIST_PREPENDED = 32;

    /**
     * Name of the field of the specifier of a prim.
     */
    private static final String F_SPECIFIER = "specifier";

    /**
     * Name of the field of the type of a prim or a property.
     */
    private static final String F_TYPE_NAME = "typeName";

    /**
     * Name of the field of the names of the children of a prim.
     */
    private static final String F_PRIM_CHILDREN = "primChildren";

    /**
     * Name of the field of the names of the properties of a prim.
     */
    private static final String F_PROPERTIES = "properties";

    /**
     * Name of the field that tells that a property is custom.
     */
    private static final String F_CUSTOM = "custom";

    /**
     * Name of the field of the variability of a property.
     */
    private static final String F_VARIABILITY = "variability";

    /**
     * Name of the field of the value of an attribute.
     */
    private static final String F_DEFAULT = "default";

    /**
     * Name of the field of the connections of an attribute.
     */
    private static final String F_CONNECTION_PATHS = "connectionPaths";

    /**
     * Name of the field of the targets of a relationship.
     */
    private static final String F_TARGET_PATHS = "targetPaths";

    /**
     * Name of the section of tokens.
     */
    private static final String S_TOKENS = "TOKENS";

    /**
     * Name of the section of strings.
     */
    private static final String S_STRINGS = "STRINGS";

    /**
     * Name of the section of fields.
     */
    private static final String S_FIELDS = "FIELDS";

    /**
     * Name of the section of sets of fields.
     */
    private static final String S_FIELDSETS = "FIELDSETS";

    /**
     * Name of the section of paths.
     */
    private static final String S_PATHS = "PATHS";

    /**
     * Name of the section of specs.
     */
    private static final String S_SPECS = "SPECS";

    /**
     * Name of the token that is always the first one: it cannot be the element of a property, and negative indices
     * mark properties in the paths.
     */
    private static final String FIRST_TOKEN = ";-)";

    /**
     * Start of the message of a value that does not fit its type.
     */
    private static final String BAD_VALUE = "The value does not fit the type ";

    /**
     * Start of the message of a type that is not supported.
     */
    private static final String UNSUPPORTED_TYPE = "Unsupported type: ";

    /**
     * Message of a count that is not valid.
     */
    private static final String INVALID_COUNT = "Invalid count";

    /**
     * Message of data that did not have the expected size.
     */
    private static final String WRONG_SIZE = "Wrong number of bytes written";

    /**
     * Multiplier of the hash codes.
     */
    private static final int HASH_MULTIPLIER = 31;

    /**
     * Number of components of a tuple of 3.
     */
    private static final int TUPLE_3 = 3;

    /**
     * Number of components of a tuple of 4, and of a matrix of 2 by 2.
     */
    private static final int TUPLE_4 = 4;

    /**
     * Number of components of a matrix of 3 by 3.
     */
    private static final int MATRIX_3_SIZE = 9;

    /**
     * Number of components of a matrix of 4 by 4.
     */
    private static final int MATRIX_4_SIZE = 16;

    /**
     * Number of bytes of the version in the header.
     */
    private static final int VERSION_BYTES = 3;

    /**
     * Start of the message of an invalid path.
     */
    private static final String BAD_PATH = "Invalid path: ";

    /**
     * Suffix of the type of an array.
     */
    private static final String ARRAY_SUFFIX = "[]";

    /**
     * Message of a layer that is not open.
     */
    private static final String NOT_OPEN = "The layer is not open";

    /**
     * Message of a value that is not finite.
     */
    private static final String NOT_FINITE = "A USD layer cannot hold a value that is not finite";

    /**
     * Code point that replaces an unpaired surrogate.
     */
    private static final int REPLACEMENT = 0xFFFD;

    /**
     * First code point that is not in the basic multilingual plane.
     */
    private static final int BMP_LIMIT = 0x10000;

    /**
     * Zeros used as padding.
     */
    private static final byte[] ZEROS = new byte[ALIGNMENT * ALIGNMENT];

    /**
     * Index of the node of the root path.
     */
    private static final int ROOT_NODE = 0;

    /**
     * Value representation of {@code false}.
     */
    private static final long FALSE_REP = rep(T_BOOL, INLINED_BIT, 0L);

    /**
     * Value representation of the specifier {@code def}.
     */
    private static final long DEF_REP = rep(T_SPECIFIER, INLINED_BIT, 0L);

    /**
     * Types by name.
     */
    private static final Map<String, TypeInfo> TYPES = types();

    /**
     * File that is written.
     */
    private final RandomAccessFile file;

    /**
     * Channel of the file.
     */
    private final FileChannel channel;

    /**
     * Block that is written to the file at once.
     */
    private final ByteBuffer buffer;

    /**
     * Scratch space of a value that is compared with the previous ones.
     */
    private final ByteBuffer scratch = ByteBuffer.allocate(DEDUP_LIMIT + LONG_BYTES).order(ByteOrder.LITTLE_ENDIAN);

    /**
     * Stream that writes to the block.
     */
    private final OutputStream sink = new SinkStream();

    /**
     * Tokens, in order.
     */
    private final List<String> tokens = new ArrayList<>();

    /**
     * Index of each token.
     */
    private final Map<String, Integer> tokenIndices = new HashMap<>();

    /**
     * Index of the token of each string.
     */
    private final IntList strings = new IntList();

    /**
     * Index of each string.
     */
    private final Map<String, Integer> stringIndices = new HashMap<>();

    /**
     * Index of the token of the name of each field.
     */
    private final IntList fieldTokens = new IntList();

    /**
     * Value representation of each field.
     */
    private final List<Long> fieldReps = new ArrayList<>();

    /**
     * Index of each different field.
     */
    private final Map<FieldKey, Integer> fieldIndices = new HashMap<>();

    /**
     * Sets of fields: indices of fields, each set terminated by {@code -1}.
     */
    private final IntList fieldSets = new IntList();

    /**
     * Index of each different set of fields.
     */
    private final Map<IntsKey, Integer> fieldSetIndices = new HashMap<>();

    /**
     * Index of the path of each spec.
     */
    private final IntList specPaths = new IntList();

    /**
     * Index of the set of fields of each spec.
     */
    private final IntList specFieldSets = new IntList();

    /**
     * Type of each spec.
     */
    private final IntList specTypes = new IntList();

    /**
     * Parent of each node of the tree of paths (the index of a node is the index of its path).
     */
    private final IntList nodeParents = new IntList();

    /**
     * Element of each node: the index of its token, negated for a property.
     */
    private final IntList nodeElements = new IntList();

    /**
     * First child of each node, or -1.
     */
    private final IntList nodeFirstChildren = new IntList();

    /**
     * Last child of each node, or -1.
     */
    private final IntList nodeLastChildren = new IntList();

    /**
     * Next sibling of each node, or -1.
     */
    private final IntList nodeSiblings = new IntList();

    /**
     * Previous sibling of each node, or -1.
     */
    private final IntList nodePreviousSiblings = new IntList();

    /**
     * Index of the spec of each node, or -1 when it has none (a path that is only referenced).
     */
    private final IntList nodeSpecs = new IntList();

    /**
     * Node of each parent, token and kind of path.
     */
    private final Map<Long, Integer> nodeIndices = new HashMap<>();

    /**
     * Prims that are open, from the outermost to the innermost.
     */
    private final List<OpenPrim> openPrims = new ArrayList<>();

    /**
     * Position and size of each section, in the order in which they were written.
     */
    private final List<long[]> sections = new ArrayList<>();

    /**
     * Representation of each value that was written out of line and compared with the previous ones.
     */
    private final Map<ValueKey, Long> outOfLineValues = new HashMap<>();

    /**
     * Number of bytes that were written to the file.
     */
    private long flushed;

    /**
     * Maximum number of elements of an integer array that is compressed, or 0 to write them raw.
     */
    private int compressedIntArrayLimit;

    /**
     * Name of the default prim.
     */
    private String rootName;

    /**
     * Number of meters of a unit of the scene.
     */
    private double unit;

    /**
     * Up axis of the scene.
     */
    private USDUpAxis axis;

    /**
     * True once the layer has been started.
     */
    private boolean begun;

    /**
     * True once the layer has ended.
     */
    private boolean ended;

    /**
     * True once the file has been closed.
     */
    private boolean closed;

    /**
     * Constructor. The file is created, or truncated if it exists.
     *
     * @param target file to write.
     * @throws IOException if the file cannot be opened.
     */
    public USDCLayerWriter(final File target) throws IOException {
        this(target, DEFAULT_BUFFER_SIZE);
    }

    /**
     * Constructor.
     *
     * @param target     file to write, created or truncated.
     * @param bufferSize size in bytes of the block that is written to the file at once.
     * @throws IOException              if the file cannot be opened.
     * @throws IllegalArgumentException if the block is too small.
     */
    USDCLayerWriter(final File target, final int bufferSize) throws IOException {
        if (bufferSize < MIN_BUFFER_SIZE) {
            throw new IllegalArgumentException("The buffer is too small");
        }
        buffer = ByteBuffer.allocate(bufferSize).order(ByteOrder.LITTLE_ENDIAN);
        file = new RandomAccessFile(target, "rw");
        channel = file.getChannel();
        file.setLength(0);
    }

    @Override
    public void close() throws IOException {
        if (closed) {
            return;
        }
        closed = true;
        try {
            if (begun && !ended) {
                flushBuffer();
            }
        } finally {
            file.close();
        }
    }

    /**
     * Sets the largest integer array (see {@link #intArray(String, int[], int)}) that is written compressed, as
     * OpenUSD does for arrays of at least {@value #MIN_COMPRESSED_ARRAY} elements. By default none is compressed.
     *
     * @param limit maximum number of elements, or 0 to write every array raw.
     */
    public void setCompressedIntArrayLimit(final int limit) {
        compressedIntArrayLimit = limit;
    }

    @Override
    public void begin(final String defaultPrim, final double metersPerUnit, final USDUpAxis upAxis)
            throws IOException, GeometryDataException {
        if (begun) {
            throw new IllegalStateException("The layer was already started");
        }
        requireIdentifier(defaultPrim, false);
        checkFinite(metersPerUnit);
        if (metersPerUnit <= 0.0) {
            throw new IllegalArgumentException("metersPerUnit must be positive");
        }
        begun = true;
        rootName = defaultPrim;
        unit = metersPerUnit;
        axis = upAxis;
        putZeros(USDFormat.USDC_HEADER_SIZE);
        token(FIRST_TOKEN);
        addNode(-1, token(""));
    }

    @Override
    public void beginPrim(final String typeName, final String name, final PrimOptions options) throws IOException {
        checkOpen();
        requireIdentifier(typeName, false);
        pushPrim(name);
        final var parent = openPrims.isEmpty() ? ROOT_NODE : openPrims.get(openPrims.size() - 1).node();
        final var node = child(parent, name, false);
        if (nodeSpecs.get(node) >= 0) {
            popPrim();
            throw new IllegalArgumentException("Duplicated prim: " + name);
        }
        moveToEnd(node);
        final var info = options == null ? PrimOptions.NONE : options;
        for (final var schema : info.apiSchemas()) {
            requireIdentifier(schema, false);
        }
        openPrims.add(new OpenPrim(node, typeName, info));
    }

    @Override
    public void endPrim() throws IOException {
        checkOpen();
        popPrim();
        final var prim = openPrims.remove(openPrims.size() - 1);
        final var options = prim.options();
        final var set = new IntList();
        set.add(field(F_SPECIFIER, DEF_REP));
        set.add(field(F_TYPE_NAME, tokenRep(prim.typeName())));
        if (options.kind() != null) {
            set.add(field(USDFormat.META_KIND, tokenRep(options.kind())));
        }
        if (options.displayName() != null) {
            set.add(field(USDFormat.META_DISPLAY_NAME, rep(T_STRING, INLINED_BIT, string(options.displayName()))));
        }
        if (!options.apiSchemas().isEmpty()) {
            final var schemas = new int[options.apiSchemas().size()];
            for (var i = 0; i < schemas.length; i++) {
                schemas[i] = token(options.apiSchemas().get(i));
            }
            set.add(field(USDFormat.META_API_SCHEMAS, listOp(T_TOKEN_LIST_OP, LIST_PREPENDED, schemas)));
        }
        addChildrenFields(prim.node(), set);
        addSpec(prim.node(), SPEC_PRIM, set);
    }

    @Override
    public void attribute(final String type, final String name, final boolean uniform, final Object value)
            throws IOException, GeometryDataException {
        checkInPrim();
        requireIdentifier(type, true);
        requireIdentifier(name, true);
        final var isArray = type.endsWith(ARRAY_SUFFIX);
        final var info = typeOf(isArray ? type.substring(0, type.length() - ARRAY_SUFFIX.length()) : type);
        final var rep = isArray ? packSmallArray(info, value, type) : packScalar(info, value, type);
        addAttribute(type, name, uniform, rep, null, null);
    }

    @Override
    public void floatArray(final String type, final String name, final int tupleSize, final float[] values,
                    final int count, final String interpolation) throws IOException, GeometryDataException {
        checkInPrim();
        requireIdentifier(type, true);
        requireIdentifier(name, true);
        if (tupleSize < 1 || count < 0 || count > values.length || count % tupleSize != 0) {
            throw new IllegalArgumentException("Invalid count or tuple size");
        }
        if (!type.endsWith(ARRAY_SUFFIX)) {
            throw new IllegalArgumentException("The type is not an array: " + type);
        }
        final var info = typeOf(type.substring(0, type.length() - ARRAY_SUFFIX.length()));
        if (info.kind() != Kind.FLOAT && info.kind() != Kind.FLOAT_SCALAR || info.tupleSize() != tupleSize) {
            throw new IllegalArgumentException("The type does not fit the tuple size: " + type);
        }
        for (var i = 0; i < count; i++) {
            if (!Float.isFinite(values[i])) {
                throw new GeometryDataException(NOT_FINITE);
            }
        }
        final long rep;
        if (count > 0 && (long) count * Float.BYTES <= DEDUP_LIMIT) {
            scratch.clear();
            scratch.putLong(count / tupleSize);
            for (var i = 0; i < count; i++) {
                scratch.putFloat(values[i]);
            }
            rep = outOfLine(info.type(), true);
        } else {
            rep = rawArray(info.type(), count / tupleSize, (long) count * Float.BYTES, () -> putFloats(values,
                    count));
        }
        addAttribute(type, name, false, rep, interpolation, null);
    }

    @Override
    public void intArray(final String name, final int[] values, final int count)
            throws IOException, GeometryDataException {
        checkInPrim();
        requireIdentifier(name, true);
        if (count < 0 || count > values.length) {
            throw new IllegalArgumentException(INVALID_COUNT);
        }
        final long rep;
        if (count >= MIN_COMPRESSED_ARRAY && count <= compressedIntArrayLimit) {
            final var size = USDCCompression.compressedIntegersSize(values, count);
            rep = compressedIntArray(count, size, () -> USDCCompression.compressIntegers(values, count, sink));
        } else if (count > 0 && (long) count * INT_BYTES <= DEDUP_LIMIT) {
            scratch.clear();
            scratch.putLong(count);
            for (var i = 0; i < count; i++) {
                scratch.putInt(values[i]);
            }
            rep = outOfLine(T_INT, true);
        } else {
            rep = rawArray(T_INT, count, (long) count * INT_BYTES, () -> putInts(values, count));
        }
        addAttribute(USDFormat.TYPE_INT_ARRAY, name, false, rep, null, null);
    }

    @Override
    public void constantIntArray(final String name, final int value, final long count) throws IOException {
        checkInPrim();
        requireIdentifier(name, true);
        if (count < 0) {
            throw new IllegalArgumentException(INVALID_COUNT);
        }
        final long array;
        if (count >= MIN_COMPRESSED_ARRAY) {
            final var size = USDCCompression.compressedConstantIntegersSize(value, count);
            array = compressedIntArray(count, size, () -> USDCCompression.compressConstantIntegers(value, count, sink));
        } else {
            if (count == 0) {
                array = rep(T_INT, ARRAY_BIT, 0L);
            } else {
                scratch.clear();
                scratch.putLong(count);
                for (var i = 0; i < count; i++) {
                    scratch.putInt(value);
                }
                array = outOfLine(T_INT, true);
            }
        }
        addAttribute(USDFormat.TYPE_INT_ARRAY, name, false, array, null, null);
    }

    @Override
    public void relationship(final String name, final String targetPath) throws IOException {
        checkInPrim();
        requireIdentifier(name, true);
        final var target = new int[]{pathNode(targetPath)};
        final var node = propertyNode(name);
        final var set = new IntList();
        set.add(field(F_VARIABILITY, rep(T_VARIABILITY, INLINED_BIT, 1L)));
        set.add(field(F_TARGET_PATHS, listOp(T_PATH_LIST_OP, LIST_EXPLICIT, target)));
        addSpec(node, SPEC_RELATIONSHIP, set);
    }

    @Override
    public void end() throws IOException {
        checkOpen();
        if (getDepth() != 0) {
            throw new IllegalStateException("A prim is still open");
        }
        ended = true;
        final var set = new IntList();
        set.add(field(USDFormat.META_DEFAULT_PRIM, tokenRep(rootName)));
        set.add(field(USDFormat.META_METERS_PER_UNIT, doubleRep(unit)));
        set.add(field(USDFormat.META_UP_AXIS, tokenRep(axis.getToken())));
        addChildrenFields(ROOT_NODE, set);
        addSpec(ROOT_NODE, SPEC_PSEUDO_ROOT, set);

        writeTokens();
        writeStrings();
        writeFields();
        writeFieldSets();
        writePaths();
        writeSpecs();
        final var tocOffset = position();
        writeTableOfContents();
        writeHeader(tocOffset);
        flushBuffer();
    }

    @Override
    void connection(final String type, final String name, final String targetPath) throws IOException {
        checkInPrim();
        requireIdentifier(type, true);
        requireIdentifier(name, true);
        final var target = new int[]{pathNode(targetPath)};
        addAttribute(type, name, false, -1L, null, listOp(T_PATH_LIST_OP, LIST_EXPLICIT, target));
    }

    @Override
    void declaration(final String type, final String name) throws IOException {
        checkInPrim();
        requireIdentifier(type, true);
        requireIdentifier(name, true);
        addAttribute(type, name, false, -1L, null, null);
    }

    @Override
    long getLength() {
        return position();
    }

    /**
     * Checks that the layer has been started and has not ended.
     */
    private void checkOpen() {
        if (!begun || ended || closed) {
            throw new IllegalStateException(NOT_OPEN);
        }
    }

    /**
     * Checks that the layer is open and that a prim is open too.
     */
    private void checkInPrim() {
        checkOpen();
        if (openPrims.isEmpty()) {
            throw new IllegalStateException("No prim is open");
        }
    }

    /**
     * Checks that a number is finite.
     *
     * @param value number to check.
     * @throws GeometryDataException if it is not.
     */
    private static void checkFinite(final double value) throws GeometryDataException {
        if (!Double.isFinite(value)) {
            throw new GeometryDataException(NOT_FINITE);
        }
    }

    /**
     * Makes a value representation.
     *
     * @param type    code of the type.
     * @param flags   flags (array, inlined, compressed).
     * @param payload value or position of the value.
     * @return representation.
     */
    private static long rep(final int type, final long flags, final long payload) {
        return ((long) type << TYPE_SHIFT) | flags | payload;
    }

    /**
     * Gets the position in the file where the next byte goes.
     *
     * @return position.
     */
    private long position() {
        return flushed + buffer.position();
    }

    /**
     * Writes the block to the file.
     *
     * @throws IOException if the file cannot be written.
     */
    private void flushBuffer() throws IOException {
        buffer.flip();
        final var length = buffer.remaining();
        while (buffer.hasRemaining()) {
            channel.write(buffer);
        }
        flushed += length;
        buffer.clear();
    }

    /**
     * Makes room for bytes in the block.
     *
     * @param bytes number of bytes that will be put.
     * @throws IOException if the file cannot be written.
     */
    private void reserve(final int bytes) throws IOException {
        if (buffer.remaining() < bytes) {
            flushBuffer();
        }
    }

    /**
     * Writes a little-endian integer.
     *
     * @param value integer.
     * @throws IOException if the file cannot be written.
     */
    private void putInt(final int value) throws IOException {
        reserve(INT_BYTES);
        buffer.putInt(value);
    }

    /**
     * Writes a little-endian long.
     *
     * @param value long.
     * @throws IOException if the file cannot be written.
     */
    private void putLong(final long value) throws IOException {
        reserve(LONG_BYTES);
        buffer.putLong(value);
    }

    /**
     * Writes bytes.
     *
     * @param bytes  array containing the bytes.
     * @param offset position of the first byte.
     * @param length number of bytes.
     * @throws IOException if the file cannot be written.
     */
    private void putBytes(final byte[] bytes, final int offset, final int length) throws IOException {
        var pos = offset;
        var left = length;
        while (left > 0) {
            if (!buffer.hasRemaining()) {
                flushBuffer();
            }
            final var n = Math.min(left, buffer.remaining());
            buffer.put(bytes, pos, n);
            pos += n;
            left -= n;
        }
    }

    /**
     * Writes zeros.
     *
     * @param count number of bytes.
     * @throws IOException if the file cannot be written.
     */
    private void putZeros(final long count) throws IOException {
        var left = count;
        while (left > 0) {
            if (!buffer.hasRemaining()) {
                flushBuffer();
            }
            final var n = (int) Math.min(left, Math.min(buffer.remaining(), ZEROS.length));
            buffer.put(ZEROS, 0, n);
            left -= n;
        }
    }

    /**
     * Writes floats.
     *
     * @param values array containing the floats.
     * @param count  number of floats.
     * @throws IOException if the file cannot be written.
     */
    private void putFloats(final float[] values, final int count) throws IOException {
        var pos = 0;
        while (pos < count) {
            if (buffer.remaining() < Float.BYTES) {
                flushBuffer();
            }
            final var n = Math.min(count - pos, buffer.remaining() / Float.BYTES);
            buffer.asFloatBuffer().put(values, pos, n);
            buffer.position(buffer.position() + n * Float.BYTES);
            pos += n;
        }
    }

    /**
     * Writes integers.
     *
     * @param ints  array containing the integers.
     * @param count number of integers.
     * @throws IOException if the file cannot be written.
     */
    private void putInts(final int[] ints, final int count) throws IOException {
        var pos = 0;
        while (pos < count) {
            if (buffer.remaining() < INT_BYTES) {
                flushBuffer();
            }
            final var n = Math.min(count - pos, buffer.remaining() / INT_BYTES);
            buffer.asIntBuffer().put(ints, pos, n);
            buffer.position(buffer.position() + n * INT_BYTES);
            pos += n;
        }
    }

    /**
     * Pads with zeros up to a multiple of 8 bytes.
     *
     * @return the position after the padding.
     * @throws IOException if the file cannot be written.
     */
    private long align() throws IOException {
        final var remainder = (int) (position() % ALIGNMENT);
        if (remainder != 0) {
            putZeros(ALIGNMENT - remainder);
        }
        return position();
    }

    /**
     * Gets the index of a token, adding it when it is new.
     *
     * @param text text of the token.
     * @return index.
     */
    private int token(final String text) {
        if (text.indexOf('\0') >= 0) {
            throw new IllegalArgumentException("A USDC layer cannot hold a text with a NUL character");
        }
        final var found = tokenIndices.get(text);
        if (found != null) {
            return found;
        }
        final var index = tokens.size();
        tokens.add(text);
        tokenIndices.put(text, index);
        return index;
    }

    /**
     * Gets the index of a string, adding it when it is new.
     *
     * @param text text of the string.
     * @return index.
     */
    private int string(final String text) {
        final var found = stringIndices.get(text);
        if (found != null) {
            return found;
        }
        final var index = strings.size();
        strings.add(token(text));
        stringIndices.put(text, index);
        return index;
    }

    /**
     * Makes the representation of a token.
     *
     * @param text text of the token.
     * @return representation.
     */
    private long tokenRep(final String text) {
        return rep(T_TOKEN, INLINED_BIT, token(text));
    }

    /**
     * Makes the representation of a double.
     *
     * @param value value, which is finite.
     * @return representation: inlined as a float when it is exact, else written out of line.
     * @throws IOException if the file cannot be written.
     */
    private long doubleRep(final double value) throws IOException {
        final var asFloat = (float) value;
        if ((double) asFloat == value) {
            return rep(T_DOUBLE, INLINED_BIT, Float.floatToRawIntBits(asFloat) & INT_MASK);
        }
        scratch.clear();
        scratch.putDouble(value);
        return outOfLine(T_DOUBLE, false);
    }

    /**
     * Writes the content of the scratch space, unless an equal value was already written.
     *
     * @param type  code of the type of the value.
     * @param array true if it is an array whose count has to be written first and which is aligned.
     * @return representation.
     * @throws IOException if the file cannot be written.
     */
    private long outOfLine(final int type, final boolean array) throws IOException {
        final var length = scratch.position();
        final var key = new ValueKey(type, array, Arrays.copyOf(scratch.array(), length));
        final var found = outOfLineValues.get(key);
        if (found != null) {
            return found;
        }
        final var start = array ? align() : position();
        putBytes(scratch.array(), 0, length);
        final var result = rep(type, array ? ARRAY_BIT : 0L, start);
        outOfLineValues.put(key, result);
        return result;
    }

    /**
     * Writes a list operation with one list, unless an equal one was already written.
     *
     * @param type  code of the type (tokens or paths).
     * @param bits  header of the list operation.
     * @param items indices of the tokens or of the paths.
     * @return representation.
     * @throws IOException if the file cannot be written.
     */
    private long listOp(final int type, final int bits, final int[] items) throws IOException {
        scratch.clear();
        scratch.put((byte) bits);
        scratch.putLong(items.length);
        for (final var item : items) {
            scratch.putInt(item);
        }
        return outOfLine(type, false);
    }

    /**
     * Adds the fields that list the children and the properties of a node.
     *
     * @param node index of the node.
     * @param set  set of fields to add to.
     * @throws IOException if the file cannot be written.
     */
    private void addChildrenFields(final int node, final IntList set) throws IOException {
        final var prims = new IntList();
        final var properties = new IntList();
        for (var child = nodeFirstChildren.get(node); child >= 0; child = nodeSiblings.get(child)) {
            if (nodeSpecs.get(child) < 0) {
                continue;
            }
            final var element = nodeElements.get(child);
            if (element < 0) {
                properties.add(-element);
            } else {
                prims.add(element);
            }
        }
        if (prims.size() > 0) {
            set.add(field(F_PRIM_CHILDREN, tokenVector(prims)));
        }
        if (properties.size() > 0) {
            set.add(field(F_PROPERTIES, tokenVector(properties)));
        }
    }

    /**
     * Writes a vector of tokens, unless an equal one was already written.
     *
     * @param indices indices of the tokens.
     * @return representation.
     * @throws IOException if the file cannot be written.
     */
    private long tokenVector(final IntList indices) throws IOException {
        scratch.clear();
        final var needed = LONG_BYTES + (long) indices.size() * INT_BYTES;
        if (needed > scratch.capacity()) {
            return largeTokenVector(indices);
        }
        scratch.putLong(indices.size());
        for (var i = 0; i < indices.size(); i++) {
            scratch.putInt(indices.get(i));
        }
        return outOfLine(T_TOKEN_VECTOR, false);
    }

    /**
     * Writes a vector of tokens that does not fit the scratch space (it is not compared with the previous values).
     *
     * @param indices indices of the tokens.
     * @return representation.
     * @throws IOException if the file cannot be written.
     */
    private long largeTokenVector(final IntList indices) throws IOException {
        final var start = position();
        putLong(indices.size());
        for (var i = 0; i < indices.size(); i++) {
            putInt(indices.get(i));
        }
        return rep(T_TOKEN_VECTOR, 0L, start);
    }

    /**
     * Gets the index of a field, adding it when it is new.
     *
     * @param name token of the name of the field.
     * @param rep  value representation.
     * @return index of the field.
     */
    private int field(final String name, final long rep) {
        final var key = new FieldKey(token(name), rep);
        final var found = fieldIndices.get(key);
        if (found != null) {
            return found;
        }
        final var index = fieldTokens.size();
        fieldTokens.add(key.token());
        fieldReps.add(rep);
        fieldIndices.put(key, index);
        return index;
    }

    /**
     * Gets the index of a set of fields, adding it when it is new.
     *
     * @param set indices of the fields.
     * @return index of the first field of the set in the list of sets.
     */
    private int fieldSet(final IntList set) {
        final var key = new IntsKey(set.toArray());
        final var found = fieldSetIndices.get(key);
        if (found != null) {
            return found;
        }
        final var index = fieldSets.size();
        for (var i = 0; i < set.size(); i++) {
            fieldSets.add(set.get(i));
        }
        fieldSets.add(-1);
        fieldSetIndices.put(key, index);
        return index;
    }

    /**
     * Adds a spec to the node that it belongs to.
     *
     * @param node index of the node.
     * @param type code of the type of spec.
     * @param set  fields of the spec.
     */
    private void addSpec(final int node, final int type, final IntList set) {
        nodeSpecs.set(node, specPaths.size());
        specPaths.add(node);
        specFieldSets.add(fieldSet(set));
        specTypes.add(type);
    }

    /**
     * Adds a node to the tree of paths.
     *
     * @param parent  index of the parent, or -1 for the root.
     * @param element element: index of the token, negated for a property.
     * @return index of the node.
     */
    private int addNode(final int parent, final int element) {
        final var index = nodeParents.size();
        nodeParents.add(parent);
        nodeElements.add(element);
        nodeFirstChildren.add(-1);
        nodeLastChildren.add(-1);
        nodeSiblings.add(-1);
        nodePreviousSiblings.add(-1);
        nodeSpecs.add(-1);
        if (parent >= 0) {
            final var last = nodeLastChildren.get(parent);
            if (last < 0) {
                nodeFirstChildren.set(parent, index);
            } else {
                nodeSiblings.set(last, index);
                nodePreviousSiblings.set(index, last);
            }
            nodeLastChildren.set(parent, index);
        }
        return index;
    }

    /**
     * Moves a node to the end of the children of its parent. A node that was only referenced (as the target of a
     * relationship or a connection) is created before the prims and properties that follow it, but the lists of
     * children and properties must be in the order in which they are defined.
     *
     * @param node index of the node.
     */
    private void moveToEnd(final int node) {
        final var parent = nodeParents.get(node);
        final var last = nodeLastChildren.get(parent);
        if (last == node) {
            return;
        }
        final var previous = nodePreviousSiblings.get(node);
        final var next = nodeSiblings.get(node);
        if (previous < 0) {
            nodeFirstChildren.set(parent, next);
        } else {
            nodeSiblings.set(previous, next);
        }
        nodePreviousSiblings.set(next, previous);
        nodeSiblings.set(last, node);
        nodePreviousSiblings.set(node, last);
        nodeSiblings.set(node, -1);
        nodeLastChildren.set(parent, node);
    }

    /**
     * Gets the child of a node, adding it when it is new.
     *
     * @param parent   index of the parent.
     * @param name     name of the prim or of the property.
     * @param property true for a property.
     * @return index of the node.
     */
    private int child(final int parent, final String name, final boolean property) {
        final var token = token(name);
        final var key = ((((long) parent << TOKEN_BITS) | token) << 1) | (property ? 1L : 0L);
        final var found = nodeIndices.get(key);
        if (found != null) {
            return found;
        }
        final var index = addNode(parent, property ? -token : token);
        nodeIndices.put(key, index);
        return index;
    }

    /**
     * Gets the node of the property of the innermost prim, checking that it is new.
     *
     * @param name name of the property.
     * @return index of the node.
     */
    private int propertyNode(final String name) {
        if (name.indexOf('[') >= 0) {
            throw new IllegalArgumentException("Invalid name: " + name);
        }
        final var node = child(openPrims.get(openPrims.size() - 1).node(), name, true);
        if (nodeSpecs.get(node) >= 0) {
            throw new IllegalArgumentException("Duplicated property: " + name);
        }
        moveToEnd(node);
        return node;
    }

    /**
     * Gets the node of an absolute path, adding the nodes that are missing (a path that is only referenced has no
     * spec).
     *
     * @param path path, such as {@code /Root/Mat/Shader.outputs:surface}.
     * @return index of the node.
     */
    private int pathNode(final String path) {
        if (path == null || path.length() < 2 || path.charAt(0) != '/') {
            throw new IllegalArgumentException(BAD_PATH + path);
        }
        final var dot = path.indexOf('.');
        final var primPart = dot < 0 ? path : path.substring(0, dot);
        var node = ROOT_NODE;
        var start = 1;
        while (start <= primPart.length()) {
            var end = primPart.indexOf('/', start);
            if (end < 0) {
                end = primPart.length();
            }
            final var segment = primPart.substring(start, end);
            try {
                requireIdentifier(segment, false);
            } catch (final IllegalArgumentException e) {
                throw new IllegalArgumentException(BAD_PATH + path, e);
            }
            node = child(node, segment, false);
            start = end + 1;
        }
        if (dot >= 0) {
            final var property = path.substring(dot + 1);
            try {
                requireIdentifier(property, true);
            } catch (final IllegalArgumentException e) {
                throw new IllegalArgumentException(BAD_PATH + path, e);
            }
            node = child(node, property, true);
        }
        return node;
    }

    /**
     * Adds the spec of an attribute to the innermost prim.
     *
     * @param type          USD type name.
     * @param name          name of the attribute.
     * @param uniform       true for a uniform attribute.
     * @param value         representation of its value, or -1 for none.
     * @param interpolation interpolation of a primvar, or {@code null} for none.
     * @param connections   representation of its connections, or {@code null} for none.
     * @throws IOException if the file cannot be written.
     */
    private void addAttribute(final String type, final String name, final boolean uniform, final long value,
                              final String interpolation, final Long connections) throws IOException {
        final var node = propertyNode(name);
        final var set = new IntList();
        set.add(field(F_CUSTOM, FALSE_REP));
        set.add(field(F_TYPE_NAME, tokenRep(type)));
        set.add(field(F_VARIABILITY, rep(T_VARIABILITY, INLINED_BIT, uniform ? 1L : 0L)));
        if (value != -1L) {
            set.add(field(F_DEFAULT, value));
        }
        if (interpolation != null) {
            set.add(field(USDFormat.META_INTERPOLATION, tokenRep(interpolation)));
        }
        if (connections != null) {
            set.add(field(F_CONNECTION_PATHS, connections));
        }
        addSpec(node, SPEC_ATTRIBUTE, set);
    }

    /**
     * Writes an array of fixed size, aligned to 8 bytes and preceded by its count, without comparing it with the
     * previous ones.
     *
     * @param type  code of the type of the elements.
     * @param count number of elements.
     * @param bytes number of bytes of the elements.
     * @param data  writes the elements.
     * @return representation.
     * @throws IOException if the file cannot be written.
     */
    private long rawArray(final int type, final long count, final long bytes, final DataWriter data)
            throws IOException {
        if (count == 0) {
            return rep(type, ARRAY_BIT, 0L);
        }
        final var start = align();
        putLong(count);
        final var before = position();
        data.write();
        if (position() - before != bytes) {
            throw new IllegalStateException(WRONG_SIZE);
        }
        return rep(type, ARRAY_BIT, start);
    }

    /**
     * Writes a compressed array of integers: its count, its compressed size and the compressed data.
     *
     * @param count number of elements.
     * @param size  size in bytes of the compressed data.
     * @param data  writes the compressed data.
     * @return representation.
     * @throws IOException if the file cannot be written.
     */
    private long compressedIntArray(final long count, final long size, final DataWriter data) throws IOException {
        final var start = position();
        putLong(count);
        putLong(size);
        data.write();
        if (position() - start != 2L * LONG_BYTES + size) {
            throw new IllegalStateException(WRONG_SIZE);
        }
        return rep(T_INT, ARRAY_BIT | COMPRESSED_BIT, start);
    }

    /**
     * Gets the description of a type.
     *
     * @param base USD type name without the {@code []} suffix.
     * @return description.
     * @throws IllegalArgumentException if the type is not supported.
     */
    private static TypeInfo typeOf(final String base) {
        final var info = TYPES.get(base);
        if (info == null) {
            throw new IllegalArgumentException(UNSUPPORTED_TYPE + base);
        }
        return info;
    }

    /**
     * Makes the representation of a scalar, a tuple or a matrix.
     *
     * @param info  type.
     * @param value value.
     * @param type  USD type name, for messages.
     * @return representation.
     * @throws IOException           if the file cannot be written.
     * @throws GeometryDataException if a number is not finite.
     */
    private long packScalar(final TypeInfo info, final Object value, final String type)
            throws IOException, GeometryDataException {
        return switch (info.kind()) {
            case BOOL -> {
                if (!(value instanceof Boolean flag)) {
                    throw new IllegalArgumentException(BAD_VALUE + type);
                }
                yield rep(T_BOOL, INLINED_BIT, flag ? 1L : 0L);
            }
            case UCHAR -> {
                final var number = integerOf(value, type);
                if (number < 0 || number > MAX_UNSIGNED_BYTE) {
                    throw new IllegalArgumentException(BAD_VALUE + type);
                }
                yield rep(T_UCHAR, INLINED_BIT, number);
            }
            case INT -> {
                final var number = integerOf(value, type);
                if (number < Integer.MIN_VALUE || number > Integer.MAX_VALUE) {
                    throw new IllegalArgumentException(BAD_VALUE + type);
                }
                yield rep(T_INT, INLINED_BIT, number & INT_MASK);
            }
            case UINT -> {
                final var number = integerOf(value, type);
                if (number < 0 || number > INT_MASK) {
                    throw new IllegalArgumentException(BAD_VALUE + type);
                }
                yield rep(T_UINT, INLINED_BIT, number);
            }
            case INT64 -> wideInteger(T_INT64, integerOf(value, type), Integer.MIN_VALUE, Integer.MAX_VALUE);
            case UINT64 -> {
                final var number = integerOf(value, type);
                if (number < 0) {
                    throw new IllegalArgumentException(BAD_VALUE + type);
                }
                yield wideInteger(T_UINT64, number, 0L, INT_MASK);
            }
            case FLOAT_SCALAR -> {
                final var number = numberOf(value, type);
                final var asFloat = (float) number;
                checkFinite(asFloat);
                yield rep(T_FLOAT, INLINED_BIT, Float.floatToRawIntBits(asFloat) & INT_MASK);
            }
            case DOUBLE_SCALAR -> {
                final var number = numberOf(value, type);
                checkFinite(number);
                yield doubleRep(number);
            }
            case STRING -> rep(T_STRING, INLINED_BIT, string(textOf(value, type)));
            case TOKEN -> tokenRep(textOf(value, type));
            case ASSET -> rep(T_ASSET, INLINED_BIT, token(textOf(value, type)));
            case FLOAT, DOUBLE -> packTuple(info, value, type);
            case INT_TUPLE -> throw new IllegalArgumentException(UNSUPPORTED_TYPE + type);
        };
    }

    /**
     * Makes the representation of an integer that is inlined when it fits.
     *
     * @param type  code of the type.
     * @param value value.
     * @param min   smallest value that is inlined.
     * @param max   largest value that is inlined.
     * @return representation.
     * @throws IOException if the file cannot be written.
     */
    private long wideInteger(final int type, final long value, final long min, final long max) throws IOException {
        if (value >= min && value <= max) {
            return rep(type, INLINED_BIT, value & INT_MASK);
        }
        scratch.clear();
        scratch.putLong(value);
        return outOfLine(type, false);
    }

    /**
     * Makes the representation of a tuple or a matrix: inlined when all its components are small integers (for a
     * matrix, when it is diagonal), else written out of line.
     *
     * @param info  type.
     * @param value components, in a {@code float[]}, a {@code double[]} or an {@code int[]}.
     * @param type  USD type name, for messages.
     * @return representation.
     * @throws IOException           if the file cannot be written.
     * @throws GeometryDataException if a component is not finite.
     */
    private long packTuple(final TypeInfo info, final Object value, final String type)
            throws IOException, GeometryDataException {
        final var size = info.tupleSize();
        final var components = componentsOf(value, type);
        if (components.length != size) {
            throw new IllegalArgumentException(BAD_VALUE + type);
        }
        final var inline = inlineTuple(info, components);
        if (inline >= 0) {
            return rep(info.type(), INLINED_BIT, inline);
        }
        scratch.clear();
        for (final var component : components) {
            putComponent(info, component);
        }
        return outOfLine(info.type(), false);
    }

    /**
     * Packs the components of a tuple that has small integers into 4 bytes.
     *
     * @param info       type.
     * @param components components.
     * @return the payload, or -1 when the value cannot be inlined.
     */
    private static long inlineTuple(final TypeInfo info, final double[] components) {
        final var matrix = info.type() >= T_MATRIX2D && info.type() <= T_MATRIX4D;
        final var dimension = matrix ? (int) Math.round(Math.sqrt(components.length)) : components.length;
        var payload = 0L;
        for (var i = 0; i < dimension; i++) {
            final var component = components[matrix ? i * dimension + i : i];
            if (!isSmallInteger(component)) {
                return -1L;
            }
            payload |= ((long) component & BYTE_MASK) << (i * BYTE_BITS);
        }
        if (matrix) {
            for (var i = 0; i < components.length; i++) {
                if (i / dimension != i % dimension && components[i] != 0.0) {
                    return -1L;
                }
            }
        }
        return payload;
    }

    /**
     * Indicates if a number is an integer that a signed byte holds.
     *
     * @param value number.
     * @return true if it is.
     */
    private static boolean isSmallInteger(final double value) {
        return value >= MIN_BYTE && value <= MAX_BYTE && value == Math.rint(value);
    }

    /**
     * Puts a component of a tuple in the scratch space with the width of its type.
     *
     * @param info      type.
     * @param component value of the component.
     */
    private void putComponent(final TypeInfo info, final double component) {
        if (info.kind() == Kind.DOUBLE) {
            scratch.putDouble(component);
        } else {
            scratch.putFloat((float) component);
        }
    }

    /**
     * Gets the components of a tuple as doubles.
     *
     * @param value {@code float[]} or {@code double[]}.
     * @param type  USD type name, for messages.
     * @return the components.
     * @throws GeometryDataException if a component is not finite.
     */
    private static double[] componentsOf(final Object value, final String type) throws GeometryDataException {
        final double[] result;
        switch (value) {
            case float[] floats -> {
                result = new double[floats.length];
                for (var i = 0; i < floats.length; i++) {
                    result[i] = floats[i];
                }
            }
            case double[] doubles -> result = doubles.clone();
            case null, default -> throw new IllegalArgumentException(BAD_VALUE + type);
        }
        for (final var component : result) {
            checkFinite(component);
        }
        return result;
    }

    /**
     * Gets an integer from a value.
     *
     * @param value {@link Integer} or {@link Long}.
     * @param type  USD type name, for messages.
     * @return the integer.
     */
    private static long integerOf(final Object value, final String type) {
        if (value instanceof Integer || value instanceof Long) {
            return ((Number) value).longValue();
        }
        throw new IllegalArgumentException(BAD_VALUE + type);
    }

    /**
     * Gets a number from a value.
     *
     * @param value {@link Number}.
     * @param type  USD type name, for messages.
     * @return the number.
     */
    private static double numberOf(final Object value, final String type) {
        if (value instanceof Number number) {
            return number.doubleValue();
        }
        throw new IllegalArgumentException(BAD_VALUE + type);
    }

    /**
     * Gets a text from a value.
     *
     * @param value {@link String}.
     * @param type  USD type name, for messages.
     * @return the text.
     */
    private static String textOf(final Object value, final String type) {
        if (value instanceof String text) {
            return text;
        }
        throw new IllegalArgumentException(BAD_VALUE + type);
    }

    /**
     * Makes the representation of a small array: it is compared with the previous ones when it is not large.
     *
     * @param info  type of the elements.
     * @param value {@code int[]}, {@code float[]}, {@code double[]} or {@code String[]}.
     * @param type  USD type name, for messages.
     * @return representation.
     * @throws IOException           if the file cannot be written.
     * @throws GeometryDataException if a number is not finite.
     */
    private long packSmallArray(final TypeInfo info, final Object value, final String type)
            throws IOException, GeometryDataException {
        final var bytes = arrayBytes(info, value, type);
        final var count = bytes.length / elementBytes(info);
        if (count == 0) {
            return rep(info.type(), ARRAY_BIT, 0L);
        }
        if (bytes.length > DEDUP_LIMIT) {
            return rawArray(info.type(), count, bytes.length, () -> putBytes(bytes, 0, bytes.length));
        }
        scratch.clear();
        scratch.putLong(count);
        scratch.put(bytes);
        return outOfLine(info.type(), true);
    }

    /**
     * Gets the number of bytes of an element of an array.
     *
     * @param info type of the elements.
     * @return bytes.
     */
    private static int elementBytes(final TypeInfo info) {
        return switch (info.kind()) {
            case DOUBLE, DOUBLE_SCALAR -> info.tupleSize() * Double.BYTES;
            case FLOAT, FLOAT_SCALAR -> info.tupleSize() * Float.BYTES;
            default -> info.tupleSize() * INT_BYTES;
        };
    }

    /**
     * Encodes the elements of a small array.
     *
     * @param info  type of the elements.
     * @param value {@code int[]}, {@code float[]}, {@code double[]} or {@code String[]}.
     * @param type  USD type name, for messages.
     * @return the little-endian bytes of the elements.
     * @throws GeometryDataException if a number is not finite.
     */
    private byte[] arrayBytes(final TypeInfo info, final Object value, final String type) throws GeometryDataException {
        final var kind = info.kind();
        final ByteBuffer out;
        switch (kind) {
            case INT, UINT, INT_TUPLE -> {
                if (!(value instanceof int[] ints) || ints.length % info.tupleSize() != 0) {
                    throw new IllegalArgumentException(BAD_VALUE + type);
                }
                out = littleEndian(ints.length * INT_BYTES);
                for (final var i : ints) {
                    out.putInt(i);
                }
            }
            case FLOAT_SCALAR, FLOAT, DOUBLE_SCALAR, DOUBLE -> {
                final var components = componentsOf(value, type);
                if (components.length % info.tupleSize() != 0) {
                    throw new IllegalArgumentException(BAD_VALUE + type);
                }
                final var wide = kind == Kind.DOUBLE_SCALAR || kind == Kind.DOUBLE;
                out = littleEndian(components.length * (wide ? Double.BYTES : Float.BYTES));
                for (final var component : components) {
                    if (wide) {
                        out.putDouble(component);
                    } else {
                        out.putFloat((float) component);
                    }
                }
            }
            case STRING, TOKEN, ASSET -> {
                if (!(value instanceof String[] texts)) {
                    throw new IllegalArgumentException(BAD_VALUE + type);
                }
                out = littleEndian(texts.length * INT_BYTES);
                for (final var text : texts) {
                    out.putInt(kind == Kind.TOKEN ? token(text) : string(text));
                }
            }
            default -> throw new IllegalArgumentException("Unsupported array type: " + type);
        }
        return out.array();
    }

    /**
     * Makes a little-endian buffer.
     *
     * @param size number of bytes.
     * @return the buffer.
     */
    private static ByteBuffer littleEndian(final int size) {
        return ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN);
    }

    /**
     * Writes a section and records its position and size.
     *
     * @param start position where the section started.
     */
    private void endSection(final long start) {
        sections.add(new long[]{start, position() - start});
    }

    /**
     * Writes the integers of a section: the compressed size and the compressed integers.
     *
     * @param ints  integers.
     * @param count number of integers.
     * @throws IOException if the file cannot be written.
     */
    private void putCompressedIntegers(final int[] ints, final int count) throws IOException {
        putLong(USDCCompression.compressedIntegersSize(ints, count));
        USDCCompression.compressIntegers(ints, count, sink);
    }

    /**
     * Writes the section of tokens.
     *
     * @throws IOException if the file cannot be written.
     */
    private void writeTokens() throws IOException {
        final var start = position();
        final var text = new ByteArrayOutputStream();
        final var bytes = new byte[UTF8Encoder.MAX_BYTES];
        for (final var token : tokens) {
            var i = 0;
            while (i < token.length()) {
                final var codePoint = token.codePointAt(i);
                i += Character.charCount(codePoint);
                final var n = UTF8Encoder.encode(codePoint < BMP_LIMIT && Character.isSurrogate((char) codePoint)
                        ? REPLACEMENT : codePoint,
                        bytes);
                text.write(bytes, 0, n);
            }
            text.write(0);
        }
        final var data = text.toByteArray();
        putLong(tokens.size());
        putLong(data.length);
        putLong(USDCCompression.compressedSize(data.length));
        USDCCompression.compress(data, 0, data.length, sink);
        endSection(start);
    }

    /**
     * Writes the section of strings.
     *
     * @throws IOException if the file cannot be written.
     */
    private void writeStrings() throws IOException {
        final var start = position();
        putLong(strings.size());
        for (var i = 0; i < strings.size(); i++) {
            putInt(strings.get(i));
        }
        endSection(start);
    }

    /**
     * Writes the section of fields.
     *
     * @throws IOException if the file cannot be written.
     */
    private void writeFields() throws IOException {
        final var start = position();
        putLong(fieldTokens.size());
        putCompressedIntegers(fieldTokens.toArray(), fieldTokens.size());
        final var reps = littleEndian(fieldReps.size() * LONG_BYTES);
        for (final var rep : fieldReps) {
            reps.putLong(rep);
        }
        putLong(USDCCompression.compressedSize(reps.capacity()));
        USDCCompression.compress(reps.array(), 0, reps.capacity(), sink);
        endSection(start);
    }

    /**
     * Writes the section of sets of fields.
     *
     * @throws IOException if the file cannot be written.
     */
    private void writeFieldSets() throws IOException {
        final var start = position();
        putLong(fieldSets.size());
        putCompressedIntegers(fieldSets.toArray(), fieldSets.size());
        endSection(start);
    }

    /**
     * Writes the section of paths: the tree of paths as three arrays of integers (indices, elements and jumps).
     *
     * @throws IOException if the file cannot be written.
     */
    private void writePaths() throws IOException {
        final var start = position();
        final var count = nodeParents.size();
        final var indices = new int[count];
        final var elements = new int[count];
        final var jumps = new int[count];
        final var written = emitNode(ROOT_NODE, 0, indices, elements, jumps);
        if (written != count) {
            throw new IllegalStateException("The tree of paths is not connected");
        }
        putLong(count);
        putLong(count);
        putCompressedIntegers(indices, count);
        putCompressedIntegers(elements, count);
        putCompressedIntegers(jumps, count);
        endSection(start);
    }

    /**
     * Adds a node and its descendants to the arrays of the compressed paths, as OpenUSD does.
     *
     * @param node     node.
     * @param cursor   index of the next entry.
     * @param indices  index of the path of each entry.
     * @param elements element of each entry.
     * @param jumps    jump of each entry: 0 for a sibling only, -1 for a child only, -2 for a leaf, and else the
     *                 number of entries to the sibling.
     * @return index of the next entry after the node and its descendants.
     */
    private int emitNode(final int node, final int cursor, final int[] indices, final int[] elements,
                         final int[] jumps) {
        final var index = cursor;
        var next = cursor + 1;
        indices[index] = node;
        elements[index] = nodeElements.get(node);
        final var firstChild = nodeFirstChildren.get(node);
        for (var child = firstChild; child >= 0; child = nodeSiblings.get(child)) {
            next = emitNode(child, next, indices, elements, jumps);
        }
        final var hasChild = firstChild >= 0;
        final var hasSibling = nodeSiblings.get(node) >= 0;
        if (hasSibling && hasChild) {
            jumps[index] = next - index;
        } else if (hasSibling) {
            jumps[index] = 0;
        } else if (hasChild) {
            jumps[index] = JUMP_ONLY_CHILD;
        } else {
            jumps[index] = JUMP_LEAF;
        }
        return next;
    }

    /**
     * Writes the section of specs.
     *
     * @throws IOException if the file cannot be written.
     */
    private void writeSpecs() throws IOException {
        final var start = position();
        putLong(specPaths.size());
        putCompressedIntegers(specPaths.toArray(), specPaths.size());
        putCompressedIntegers(specFieldSets.toArray(), specFieldSets.size());
        putCompressedIntegers(specTypes.toArray(), specTypes.size());
        endSection(start);
    }

    /**
     * Writes the table of contents.
     *
     * @throws IOException if the file cannot be written.
     */
    private void writeTableOfContents() throws IOException {
        final var names = new String[]{S_TOKENS, S_STRINGS, S_FIELDS, S_FIELDSETS, S_PATHS, S_SPECS};
        putLong(names.length);
        for (var i = 0; i < names.length; i++) {
            final var name = names[i].getBytes(StandardCharsets.US_ASCII);
            putBytes(name, 0, name.length);
            putZeros(SECTION_NAME_BYTES - name.length);
            putLong(sections.get(i)[0]);
            putLong(sections.get(i)[1]);
        }
    }

    /**
     * Writes the header at the start of the file.
     *
     * @param tocOffset position of the table of contents.
     * @throws IOException if the file cannot be written.
     */
    private void writeHeader(final long tocOffset) throws IOException {
        flushBuffer();
        final var header = littleEndian(USDFormat.USDC_HEADER_SIZE);
        header.put(USDFormat.USDC_MAGIC.getBytes(StandardCharsets.US_ASCII));
        header.put((byte) USDFormat.USDC_VERSION_MAJOR);
        header.put((byte) USDFormat.USDC_VERSION_MINOR);
        header.put((byte) USDFormat.USDC_VERSION_PATCH);
        header.position(header.position() + ALIGNMENT - VERSION_BYTES);
        header.putLong(tocOffset);
        header.position(header.position() + RESERVED_BYTES);
        channel.write(header.flip(), 0L);
    }

    /**
     * Makes the types by name.
     *
     * @return the types.
     */
    private static Map<String, TypeInfo> types() {
        final var map = new HashMap<String, TypeInfo>();
        map.put("bool", new TypeInfo(T_BOOL, 1, Kind.BOOL));
        map.put("uchar", new TypeInfo(T_UCHAR, 1, Kind.UCHAR));
        map.put("int", new TypeInfo(T_INT, 1, Kind.INT));
        map.put("uint", new TypeInfo(T_UINT, 1, Kind.UINT));
        map.put("int64", new TypeInfo(T_INT64, 1, Kind.INT64));
        map.put("uint64", new TypeInfo(T_UINT64, 1, Kind.UINT64));
        map.put("float", new TypeInfo(T_FLOAT, 1, Kind.FLOAT_SCALAR));
        map.put("double", new TypeInfo(T_DOUBLE, 1, Kind.DOUBLE_SCALAR));
        map.put("string", new TypeInfo(T_STRING, 1, Kind.STRING));
        map.put("token", new TypeInfo(T_TOKEN, 1, Kind.TOKEN));
        map.put("asset", new TypeInfo(T_ASSET, 1, Kind.ASSET));
        map.put("matrix2d", new TypeInfo(T_MATRIX2D, TUPLE_4, Kind.DOUBLE));
        map.put("matrix3d", new TypeInfo(T_MATRIX3D, MATRIX_3_SIZE, Kind.DOUBLE));
        map.put("matrix4d", new TypeInfo(T_MATRIX4D, MATRIX_4_SIZE, Kind.DOUBLE));
        for (final var name : new String[]{"float2", "texCoord2f"}) {
            map.put(name, new TypeInfo(T_VEC2F, 2, Kind.FLOAT));
        }
        for (final var name : new String[]{"float3", "color3f", "point3f", "normal3f", "vector3f", "texCoord3f"}) {
            map.put(name, new TypeInfo(T_VEC3F, TUPLE_3, Kind.FLOAT));
        }
        for (final var name : new String[]{"float4", "color4f"}) {
            map.put(name, new TypeInfo(T_VEC4F, TUPLE_4, Kind.FLOAT));
        }
        for (final var name : new String[]{"double2", "texCoord2d"}) {
            map.put(name, new TypeInfo(T_VEC2D, 2, Kind.DOUBLE));
        }
        for (final var name : new String[]{"double3", "color3d", "point3d", "normal3d", "vector3d", "texCoord3d"}) {
            map.put(name, new TypeInfo(T_VEC3D, TUPLE_3, Kind.DOUBLE));
        }
        for (final var name : new String[]{"double4", "color4d"}) {
            map.put(name, new TypeInfo(T_VEC4D, TUPLE_4, Kind.DOUBLE));
        }
        map.put("int2", new TypeInfo(T_VEC2I, 2, Kind.INT_TUPLE));
        map.put("int3", new TypeInfo(T_VEC3I, TUPLE_3, Kind.INT_TUPLE));
        map.put("int4", new TypeInfo(T_VEC4I, TUPLE_4, Kind.INT_TUPLE));
        return map;
    }

    /**
     * Kinds of values, which decide how they are converted and written.
     */
    private enum Kind {
        /**
         * Boolean.
         */
        BOOL,
        /**
         * Unsigned byte.
         */
        UCHAR,
        /**
         * Signed 32-bit integer.
         */
        INT,
        /**
         * Unsigned 32-bit integer.
         */
        UINT,
        /**
         * Signed 64-bit integer.
         */
        INT64,
        /**
         * Unsigned 64-bit integer.
         */
        UINT64,
        /**
         * Single float.
         */
        FLOAT_SCALAR,
        /**
         * Single double.
         */
        DOUBLE_SCALAR,
        /**
         * String.
         */
        STRING,
        /**
         * Token.
         */
        TOKEN,
        /**
         * Path of an asset.
         */
        ASSET,
        /**
         * Tuple of floats.
         */
        FLOAT,
        /**
         * Tuple of doubles, or matrix.
         */
        DOUBLE,
        /**
         * Tuple of integers.
         */
        INT_TUPLE
    }

    /**
     * Writes data to the file.
     */
    @FunctionalInterface
    private interface DataWriter {

        /**
         * Writes the data.
         *
         * @throws IOException if the file cannot be written.
         */
        void write() throws IOException;
    }

    /**
     * Description of a type.
     *
     * @param type      code of the type in the crate format.
     * @param tupleSize number of components of a value.
     * @param kind      kind of value.
     */
    private record TypeInfo(int type, int tupleSize, Kind kind) {
    }

    /**
     * A prim that is open.
     *
     * @param node     node of its path.
     * @param typeName name of its type.
     * @param options  its metadata.
     */
    private record OpenPrim(int node, String typeName, PrimOptions options) {
    }

    /**
     * Key of a field.
     *
     * @param token index of the token of its name.
     * @param rep   representation of its value.
     */
    private record FieldKey(int token, long rep) {
    }

    /**
     * Key of a value written out of line.
     *
     * @param type  code of the type.
     * @param array true for an array.
     * @param bytes bytes of the value.
     */
    private record ValueKey(int type, boolean array, byte[] bytes) {

        @Override
        public boolean equals(final Object other) {
            return other instanceof ValueKey key && type == key.type && array == key.array
                    && Arrays.equals(bytes, key.bytes);
        }

        @Override
        public int hashCode() {
            return HASH_MULTIPLIER * (HASH_MULTIPLIER * type + Boolean.hashCode(array)) + Arrays.hashCode(bytes);
        }
    }

    /**
     * Key of a set of fields.
     *
     * @param values indices of the fields.
     */
    private record IntsKey(int[] values) {

        @Override
        public boolean equals(final Object other) {
            return other instanceof IntsKey key && Arrays.equals(values, key.values);
        }

        @Override
        public int hashCode() {
            return Arrays.hashCode(values);
        }
    }

    /**
     * Growable list of integers.
     */
    private static final class IntList {

        /**
         * Initial capacity.
         */
        private static final int INITIAL_CAPACITY = 16;

        /**
         * Elements.
         */
        private int[] items = new int[INITIAL_CAPACITY];

        /**
         * Number of elements.
         */
        private int size;

        /**
         * Adds an element.
         *
         * @param value element.
         */
        void add(final int value) {
            if (size == items.length) {
                items = Arrays.copyOf(items, size * 2);
            }
            items[size++] = value;
        }

        /**
         * Gets an element.
         *
         * @param index position.
         * @return the element.
         */
        int get(final int index) {
            return items[index];
        }

        /**
         * Replaces an element.
         *
         * @param index position.
         * @param value new element.
         */
        void set(final int index, final int value) {
            items[index] = value;
        }

        /**
         * Gets the number of elements.
         *
         * @return number of elements.
         */
        int size() {
            return size;
        }

        /**
         * Copies the elements.
         *
         * @return array of exactly {@link #size()} elements.
         */
        int[] toArray() {
            return Arrays.copyOf(items, size);
        }
    }

    /**
     * Stream that writes to the block of the writer.
     */
    private final class SinkStream extends OutputStream {

        @Override
        public void write(final int value) throws IOException {
            if (!buffer.hasRemaining()) {
                flushBuffer();
            }
            buffer.put((byte) value);
        }

        @Override
        public void write(final byte[] bytes, final int offset, final int length) throws IOException {
            putBytes(bytes, offset, length);
        }
    }
}
