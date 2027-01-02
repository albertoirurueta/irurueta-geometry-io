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
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Decodes the values of a USDC (binary crate) layer into the Java objects that {@link USDAParser} gives for a text
 * layer:
 * <ul>
 * <li>{@code bool} and integers as {@link Long}.</li>
 * <li>{@code half} and {@code float} as the {@link Double} of their shortest decimal form; {@code double} and
 * {@code timecode} as {@link Double}.</li>
 * <li>Tokens, strings, specifiers, permissions and variabilities as {@link String}, asset paths as
 * {@link USDAParser.AssetPath} and paths as {@link USDAParser.PrimPath}.</li>
 * <li>Vectors, quaternions (real part first), matrices (a list of rows), vectors of values and arrays as
 * {@link List}.</li>
 * <li>Dictionaries as {@link LinkedHashMap} and value blocks as {@code null}.</li>
 * <li>List operations of tokens, strings and paths as the list of the operation that text keeps for metadata, see
 * {@link #listOperations(long)}.</li>
 * </ul>
 * Time samples are given as a {@link TimeSamples}, which reads each sample when it is asked for. A value whose type is
 * not decoded is given as {@link Unsupported}, so that the caller decides to skip it or to fail.
 * <p>
 * Lists that are kept in memory have at most {@link USDAParser#MAX_IN_MEMORY_ELEMENTS} elements, values are nested up
 * to {@link USDAParser#MAX_VALUE_DEPTH} and each dictionary has at most {@link #MAX_DICTIONARY_VALUES} values in all,
 * as a layer can share the data of nested values, which then grow exponentially.
 * <p>
 * A reader is not safe for use by several threads.
 */
final class USDCValueReader {

    /**
     * Largest number of values of a dictionary, counting its entries and those of nested dictionaries and the numbers
     * and items of their lists.
     */
    static final int MAX_DICTIONARY_VALUES = 16 * USDAParser.MAX_IN_MEMORY_ELEMENTS;

    /**
     * Mask of the 32 bits of an inlined value.
     */
    private static final long INT_MASK = 0xFFFFFFFFL;

    /**
     * Mask of an unsigned byte.
     */
    private static final int BYTE_MASK = 0xFF;

    /**
     * Number of bytes of an entry of a dictionary, at least: key, offset and value representation.
     */
    private static final int ENTRY_BYTES = Integer.BYTES + 2 * Long.BYTES;

    /**
     * Bit of the header of a list operation that says that it is explicit.
     */
    private static final int EXPLICIT_BIT = 0x01;

    /**
     * Bits of the header of a list operation that are not used.
     */
    private static final int UNKNOWN_LIST_BITS = 0x80;

    /**
     * Name of the uniform variability.
     */
    private static final String UNIFORM = "uniform";

    /**
     * Names of the specifiers, by their value.
     */
    private static final List<String> SPECIFIERS = List.of("def", "over", "class");

    /**
     * Names of the permissions, by their value.
     */
    private static final List<String> PERMISSIONS = List.of("public", "private");

    /**
     * Names of the variabilities, by their value. The third one is a legacy value that is read as uniform.
     */
    private static final List<String> VARIABILITIES = List.of("varying", UNIFORM, UNIFORM);

    /**
     * Beginning of the messages of invalid values.
     */
    private static final String INVALID = "Invalid value of a USDC layer: ";

    /**
     * Layer.
     */
    private final USDCInput input;

    /**
     * Structure of the layer.
     */
    private final USDCStructure structure;

    /**
     * Called before the text of each path is built.
     */
    private final PathCounter paths;

    /**
     * Reader of numeric arrays and elements.
     */
    private final USDCArrayReader arrays;

    /**
     * Number of values that the dictionary that is being read can still have.
     */
    private long dictionaryValues;

    /**
     * Constructor.
     *
     * @param input     layer.
     * @param structure structure of the layer.
     * @param paths     called before the text of each path is built.
     */
    USDCValueReader(final USDCInput input, final USDCStructure structure, final PathCounter paths) {
        this.input = Objects.requireNonNull(input);
        this.structure = Objects.requireNonNull(structure);
        this.paths = Objects.requireNonNull(paths);
        arrays = new USDCArrayReader(input);
    }

    /**
     * Decodes a value.
     *
     * @param rep value representation.
     * @return the value, see the description of the class.
     * @throws IOException           if the file cannot be read.
     * @throws GeometryDataException if the value is not valid or it is over a limit.
     */
    Object read(final long rep) throws IOException, GeometryDataException {
        return decode(rep, 0);
    }

    /**
     * Reads the operations of a list operation of tokens, strings or paths, in the order in which a text layer writes
     * them: delete, add, prepend, append and reorder, or only the explicit one. Text calls the handler once for each
     * operation of a relationship or a connection, and keeps the last one of a metadata.
     *
     * @param rep value representation of a list operation of tokens, strings or paths.
     * @return the operations that the value has.
     * @throws IOException           if the file cannot be read.
     * @throws GeometryDataException if the value is not valid or it is over a limit.
     */
    List<ListOperation> listOperations(final long rep) throws IOException, GeometryDataException {
        final var type = USDCValueRep.type(rep);
        if (type != USDCValueRep.TYPE_TOKEN_LIST_OP && type != USDCValueRep.TYPE_STRING_LIST_OP
                && type != USDCValueRep.TYPE_PATH_LIST_OP || USDCValueRep.isArray(rep)) {
            throw wrongRepresentation(rep);
        }
        return operations(rep, 0);
    }

    /**
     * Reads a vector of tokens that has at most as many elements as the layer has paths, such as the names of the
     * children or of the properties of a prim. It is not limited by {@link USDAParser#MAX_IN_MEMORY_ELEMENTS}.
     *
     * @param rep value representation of a vector of tokens.
     * @return the tokens.
     * @throws IOException           if the file cannot be read.
     * @throws GeometryDataException if the value is not valid.
     */
    List<String> names(final long rep) throws IOException, GeometryDataException {
        if (USDCValueRep.type(rep) != USDCValueRep.TYPE_TOKEN_VECTOR || USDCValueRep.isArray(rep)
                || USDCValueRep.isInlined(rep)) {
            throw wrongRepresentation(rep);
        }
        final var cursor = outOfLine(rep);
        final var count = checkCount(cursor.readLong(), Integer.BYTES, cursor, structure.pathCount());
        final var result = new ArrayList<String>(count);
        for (var i = 0; i < count; i++) {
            result.add(structure.token(Integer.toUnsignedLong(cursor.readInt())));
        }
        return result;
    }

    /**
     * Decodes a value.
     *
     * @param rep   value representation.
     * @param depth number of dictionaries that contain it.
     * @return the value.
     * @throws IOException           if the file cannot be read.
     * @throws GeometryDataException if the value is not valid or it is over a limit.
     */
    private Object decode(final long rep, final int depth) throws IOException, GeometryDataException {
        final var type = USDCValueRep.type(rep);
        if (type < USDCValueRep.TYPE_BOOL || type > USDCValueRep.TYPE_DURATION) {
            throw new GeometryDataException(INVALID + "unknown type " + type);
        }
        if (USDCValueRep.isArrayEdit(rep)) {
            return new Unsupported(type, true);
        }
        if (USDCValueRep.isArray(rep)) {
            return readArray(rep, depth);
        }
        if (USDCValueRep.isCompressed(rep)) {
            throw wrongRepresentation(rep);
        }
        return switch (type) {
            case USDCValueRep.TYPE_BOOL -> (inlined(rep) & BYTE_MASK) == 0 ? 0L : 1L;
            case USDCValueRep.TYPE_UCHAR -> inlined(rep) & BYTE_MASK;
            case USDCValueRep.TYPE_INT -> (long) (int) inlined(rep);
            case USDCValueRep.TYPE_UINT -> inlined(rep);
            case USDCValueRep.TYPE_INT64 -> USDCValueRep.isInlined(rep)
                    ? (long) (int) inlined(rep) : outOfLine(rep).readLong();
            case USDCValueRep.TYPE_UINT64 -> readUnsignedLong(rep);
            case USDCValueRep.TYPE_HALF -> shortest(USDCArrayReader.halfValue((short) inlined(rep)));
            case USDCValueRep.TYPE_FLOAT -> shortest(Float.intBitsToFloat((int) inlined(rep)));
            // an inlined double is a float with exactly the same value
            case USDCValueRep.TYPE_DOUBLE -> USDCValueRep.isInlined(rep)
                    ? (double) Float.intBitsToFloat((int) inlined(rep)) : outOfLine(rep).readDouble();
            case USDCValueRep.TYPE_TIMECODE -> outOfLine(rep).readDouble();
            case USDCValueRep.TYPE_STRING -> structure.string(inlined(rep));
            case USDCValueRep.TYPE_TOKEN -> structure.token(inlined(rep));
            // usdcat writes the index of the string of a path expression outside its representation
            case USDCValueRep.TYPE_PATH_EXPRESSION -> structure.string(USDCValueRep.isInlined(rep)
                    ? inlined(rep) : Integer.toUnsignedLong(outOfLine(rep).readInt()));
            case USDCValueRep.TYPE_ASSET -> new USDAParser.AssetPath(structure.token(inlined(rep)));
            case USDCValueRep.TYPE_SPECIFIER -> name(rep, SPECIFIERS);
            case USDCValueRep.TYPE_PERMISSION -> name(rep, PERMISSIONS);
            case USDCValueRep.TYPE_VARIABILITY -> name(rep, VARIABILITIES);
            case USDCValueRep.TYPE_VALUE_BLOCK -> null;
            case USDCValueRep.TYPE_DICTIONARY -> readDictionary(rep, depth);
            case USDCValueRep.TYPE_TOKEN_LIST_OP, USDCValueRep.TYPE_STRING_LIST_OP,
                 USDCValueRep.TYPE_PATH_LIST_OP -> lastItems(operations(rep, depth));
            case USDCValueRep.TYPE_TOKEN_VECTOR, USDCValueRep.TYPE_STRING_VECTOR, USDCValueRep.TYPE_PATH_VECTOR,
                 USDCValueRep.TYPE_DOUBLE_VECTOR -> readVector(rep, depth);
            case USDCValueRep.TYPE_TIME_SAMPLES -> readTimeSamples(rep);
            default -> USDCArrayReader.isSupported(type) ? readTuple(rep) : new Unsupported(type, false);
        };
    }

    /**
     * Gets the 32 bits of a value that must be inlined.
     *
     * @param rep value representation.
     * @return the bits, as an unsigned integer.
     * @throws GeometryDataException if the value is not inlined.
     */
    private static long inlined(final long rep) throws GeometryDataException {
        if (!USDCValueRep.isInlined(rep)) {
            throw wrongRepresentation(rep);
        }
        return USDCValueRep.payload(rep) & INT_MASK;
    }

    /**
     * Gets a cursor at a value that must not be inlined.
     *
     * @param rep value representation.
     * @return cursor from the position of the value to the end of the layer.
     * @throws GeometryDataException if the value is inlined or its position is not inside the layer.
     */
    private USDCInput.Cursor outOfLine(final long rep) throws GeometryDataException {
        if (USDCValueRep.isInlined(rep)) {
            throw wrongRepresentation(rep);
        }
        return input.cursor(USDCValueRep.payload(rep), input.length());
    }

    /**
     * Reads a {@code uint64}.
     *
     * @param rep value representation.
     * @return the integer.
     * @throws IOException           if the file cannot be read.
     * @throws GeometryDataException if the value is not valid or it does not fit in a {@code long}.
     */
    private Long readUnsignedLong(final long rep) throws IOException, GeometryDataException {
        if (USDCValueRep.isInlined(rep)) {
            return inlined(rep);
        }
        final var result = outOfLine(rep).readLong();
        if (result < 0) {
            throw new GeometryDataException(INVALID + "unsigned integer over the limit "
                    + Long.toUnsignedString(result));
        }
        return result;
    }

    /**
     * Gets the name of a value of an enumeration.
     *
     * @param rep   value representation.
     * @param names names by value.
     * @return the name.
     * @throws GeometryDataException if the value is not valid.
     */
    private static String name(final long rep, final List<String> names) throws GeometryDataException {
        final var value = inlined(rep);
        if (value >= names.size()) {
            throw new GeometryDataException(INVALID + "unknown value " + value + " of an enumeration");
        }
        return names.get((int) value);
    }

    /**
     * Gets the double of the shortest decimal form of a float, which is the one that a text layer has.
     *
     * @param value float.
     * @return the double.
     */
    private static Double shortest(final float value) {
        return Float.isFinite(value) ? Double.parseDouble(Float.toString(value)) : (double) value;
    }

    /**
     * Reads a vector, a quaternion or a matrix that is not in an array.
     *
     * @param rep value representation.
     * @return the list of components, or of rows for a matrix.
     * @throws IOException           if the file cannot be read.
     * @throws GeometryDataException if the value is not valid.
     */
    private List<Object> readTuple(final long rep) throws IOException, GeometryDataException {
        final var type = USDCValueRep.type(rep);
        final var sink = new ListSink();
        if (!USDCValueRep.isInlined(rep)) {
            arrays.readElement(outOfLine(rep), type, sink);
        } else if (type == USDCValueRep.TYPE_VEC2H) {
            final var bits = (int) inlined(rep);
            sink.number(USDCArrayReader.halfValue((short) bits));
            sink.number(USDCArrayReader.halfValue((short) (bits >>> Short.SIZE)));
        } else {
            readInlinedTuple(type, inlined(rep), sink);
        }
        return shape(type, sink.values);
    }

    /**
     * Reads an inlined vector or matrix, whose components (those of the diagonal for a matrix) are signed bytes.
     *
     * @param type code of the type.
     * @param bits inlined bits.
     * @param sink receives the components.
     * @throws GeometryDataException if values of this type are never inlined.
     */
    private static void readInlinedTuple(final int type, final long bits, final ListSink sink)
            throws GeometryDataException {
        if (type == USDCValueRep.TYPE_QUATD || type == USDCValueRep.TYPE_QUATF || type == USDCValueRep.TYPE_QUATH) {
            throw new GeometryDataException(INVALID + "inlined quaternion");
        }
        final var matrix = USDCArrayReader.rows(type) > 1;
        final var size = matrix ? USDCArrayReader.rows(type) : USDCArrayReader.components(type);
        final var integers = type == USDCValueRep.TYPE_VEC2I || type == USDCValueRep.TYPE_VEC3I
                || type == USDCValueRep.TYPE_VEC4I;
        for (var row = 0; row < (matrix ? size : 1); row++) {
            for (var i = 0; i < size; i++) {
                final var component = !matrix || i == row ? (byte) (bits >>> i * Byte.SIZE) : 0;
                if (integers) {
                    sink.integer(component);
                } else {
                    sink.number((double) component);
                }
            }
        }
    }

    /**
     * Gives to the components of a vector, quaternion or matrix the shape that they have in text.
     *
     * @param type   code of the type.
     * @param values components.
     * @return the components, or the rows of a matrix.
     */
    private static List<Object> shape(final int type, final List<Object> values) {
        final var size = USDCArrayReader.rows(type);
        if (size == 1) {
            return values;
        }
        final var rows = new ArrayList<>(size);
        for (var start = 0; start < values.size(); start += size) {
            rows.add(new ArrayList<>(values.subList(start, start + size)));
        }
        return rows;
    }

    /**
     * Reads an array that is kept in memory.
     *
     * @param rep   value representation.
     * @param depth number of dictionaries that contain it.
     * @return the list of elements, or a marker for a type that is not decoded.
     * @throws IOException           if the file cannot be read.
     * @throws GeometryDataException if the array is not valid or it is over a limit.
     */
    private Object readArray(final long rep, final int depth) throws IOException, GeometryDataException {
        final var type = USDCValueRep.type(rep);
        if (USDCArrayReader.isSupported(type)) {
            final var count = arrays.count(rep);
            checkLength(count);
            final var components = USDCArrayReader.components(type);
            charge(count * components, depth);
            final var sink = new ListSink();
            arrays.read(rep, sink);
            if (components == 1) {
                return sink.values;
            }
            final var result = new ArrayList<>((int) count);
            for (var start = 0; start < sink.values.size(); start += components) {
                result.add(shape(type, new ArrayList<>(sink.values.subList(start, start + components))));
            }
            return result;
        }
        final var elementBytes = switch (type) {
            case USDCValueRep.TYPE_BOOL -> Byte.BYTES;
            case USDCValueRep.TYPE_STRING, USDCValueRep.TYPE_TOKEN, USDCValueRep.TYPE_ASSET -> Integer.BYTES;
            default -> 0;
        };
        if (elementBytes == 0) {
            return new Unsupported(type, false);
        }
        if (USDCValueRep.isInlined(rep) || USDCValueRep.isCompressed(rep)) {
            throw wrongRepresentation(rep);
        }
        if (USDCValueRep.payload(rep) == 0) {
            return new ArrayList<>();
        }
        final var cursor = outOfLine(rep);
        final var count = checkCount(cursor.readLong(), elementBytes, cursor, USDAParser.MAX_IN_MEMORY_ELEMENTS);
        charge(count, depth);
        final var result = new ArrayList<>(count);
        for (var i = 0; i < count; i++) {
            final Object element = switch (type) {
                case USDCValueRep.TYPE_BOOL -> cursor.readByte() == 0 ? 0L : 1L;
                case USDCValueRep.TYPE_TOKEN -> structure.token(Integer.toUnsignedLong(cursor.readInt()));
                case USDCValueRep.TYPE_STRING -> structure.string(Integer.toUnsignedLong(cursor.readInt()));
                // unlike an inlined asset path, an element of an array is the index of a string
                default -> new USDAParser.AssetPath(structure.string(Integer.toUnsignedLong(cursor.readInt())));
            };
            result.add(element);
        }
        return result;
    }

    /**
     * Reads a vector of tokens, strings, paths or doubles.
     *
     * @param rep   value representation.
     * @param depth number of dictionaries that contain it.
     * @return the list of elements.
     * @throws IOException           if the file cannot be read.
     * @throws GeometryDataException if the vector is not valid or it is over a limit.
     */
    private List<Object> readVector(final long rep, final int depth) throws IOException, GeometryDataException {
        final var type = USDCValueRep.type(rep);
        final var cursor = outOfLine(rep);
        final var elementBytes = type == USDCValueRep.TYPE_DOUBLE_VECTOR ? Double.BYTES : Integer.BYTES;
        final var count = checkCount(cursor.readLong(), elementBytes, cursor, USDAParser.MAX_IN_MEMORY_ELEMENTS);
        charge(count, depth);
        final var result = new ArrayList<>(count);
        for (var i = 0; i < count; i++) {
            final Object element = switch (type) {
                case USDCValueRep.TYPE_DOUBLE_VECTOR -> cursor.readDouble();
                case USDCValueRep.TYPE_TOKEN_VECTOR -> structure.token(Integer.toUnsignedLong(cursor.readInt()));
                case USDCValueRep.TYPE_STRING_VECTOR -> structure.string(Integer.toUnsignedLong(cursor.readInt()));
                default -> primPath(cursor);
            };
            result.add(element);
        }
        return result;
    }

    /**
     * Reads the index of a path and gets the path.
     *
     * @param cursor cursor at the index.
     * @return the path.
     * @throws IOException           if the file cannot be read.
     * @throws GeometryDataException if there is no such path or the counter of paths rejects it.
     */
    private USDAParser.PrimPath primPath(final USDCInput.Cursor cursor) throws IOException, GeometryDataException {
        final var path = Integer.toUnsignedLong(cursor.readInt());
        // the text is built again for each reference to the path, so it is counted before it takes memory
        paths.count(structure.pathLength(path));
        return new USDAParser.PrimPath(structure.path(path));
    }

    /**
     * Reads the operations of a list operation.
     *
     * @param rep   value representation of a list operation of tokens, strings or paths.
     * @param depth number of dictionaries that contain it.
     * @return the operations, in the order of text.
     * @throws IOException           if the file cannot be read.
     * @throws GeometryDataException if the value is not valid or it is over a limit.
     */
    private List<ListOperation> operations(final long rep, final int depth)
            throws IOException, GeometryDataException {
        final var type = USDCValueRep.type(rep);
        final var cursor = outOfLine(rep);
        final var header = cursor.readByte() & BYTE_MASK;
        if ((header & UNKNOWN_LIST_BITS) != 0) {
            throw new GeometryDataException(INVALID + "unknown header of a list operation " + header);
        }
        final var byKind = new LinkedHashMap<ListOperationKind, List<Object>>();
        // the lists are stored in another order than the one of text
        for (final var kind : ListOperationKind.STORED_ORDER) {
            if ((header & kind.bit) == 0) {
                continue;
            }
            final var count = checkCount(cursor.readLong(), Integer.BYTES, cursor,
                    USDAParser.MAX_IN_MEMORY_ELEMENTS);
            charge(count, depth);
            final var items = new ArrayList<>(count);
            for (var i = 0; i < count; i++) {
                final Object item = switch (type) {
                    case USDCValueRep.TYPE_TOKEN_LIST_OP ->
                            structure.token(Integer.toUnsignedLong(cursor.readInt()));
                    case USDCValueRep.TYPE_STRING_LIST_OP ->
                            structure.string(Integer.toUnsignedLong(cursor.readInt()));
                    default -> primPath(cursor);
                };
                items.add(item);
            }
            byKind.put(kind, items);
        }
        // an explicit list without items has no other bit
        if ((header & EXPLICIT_BIT) != 0) {
            byKind.putIfAbsent(ListOperationKind.EXPLICIT, new ArrayList<>());
        }
        final var result = new ArrayList<ListOperation>(byKind.size());
        for (final var kind : ListOperationKind.values()) {
            final var items = byKind.get(kind);
            if (items != null) {
                result.add(new ListOperation(kind, items));
            }
        }
        return result;
    }

    /**
     * Gets the items that text keeps for a metadata with list operations: those of the last one. An explicit empty
     * list is written as {@code None}.
     *
     * @param operations operations, in the order of text.
     * @return the items; {@code null} for an explicit empty list, and an empty list if there is no operation.
     */
    private static List<Object> lastItems(final List<ListOperation> operations) {
        if (operations.isEmpty()) {
            return new ArrayList<>();
        }
        final var last = operations.get(operations.size() - 1);
        return last.kind() == ListOperationKind.EXPLICIT && last.items().isEmpty() ? null : last.items();
    }

    /**
     * Reads a dictionary. Each entry has the index of the string of its key, the offset of the representation of its
     * value, relative to the position of the offset, and that representation, after which the next entry is.
     *
     * @param rep   value representation.
     * @param depth number of dictionaries that contain it.
     * @return the dictionary.
     * @throws IOException           if the file cannot be read.
     * @throws GeometryDataException if the dictionary is not valid or it is over a limit.
     */
    private Map<String, Object> readDictionary(final long rep, final int depth)
            throws IOException, GeometryDataException {
        if (depth >= USDAParser.MAX_VALUE_DEPTH) {
            throw new GeometryDataException("Values nested over the limit of " + USDAParser.MAX_VALUE_DEPTH);
        }
        if (depth == 0) {
            dictionaryValues = MAX_DICTIONARY_VALUES;
        }
        final var result = new LinkedHashMap<String, Object>();
        if (USDCValueRep.isInlined(rep)) {
            if (inlined(rep) != 0) {
                throw wrongRepresentation(rep);
            }
            return result;
        }
        final var cursor = outOfLine(rep);
        final var count = checkCount(cursor.readLong(), ENTRY_BYTES, cursor, USDAParser.MAX_IN_MEMORY_ELEMENTS);
        for (var i = 0; i < count; i++) {
            final var key = structure.string(Integer.toUnsignedLong(cursor.readInt()));
            seekRelative(cursor);
            final var valueRep = cursor.readLong();
            charge(1, depth + 1);
            result.put(key, decode(valueRep, depth + 1));
        }
        return result;
    }

    /**
     * Reads an offset and moves the cursor to the position that it says, relative to the position of the offset. The
     * target is always after the offset, so that reading never goes back.
     *
     * @param cursor cursor at the offset.
     * @throws IOException           if the file cannot be read.
     * @throws GeometryDataException if the offset is not valid.
     */
    private static void seekRelative(final USDCInput.Cursor cursor) throws IOException, GeometryDataException {
        final var offset = cursor.readLong();
        if (offset < Long.BYTES) {
            throw new GeometryDataException(INVALID + "wrong relative offset " + offset);
        }
        cursor.skip(offset - Long.BYTES);
    }

    /**
     * Reads time samples: an offset that jumps to the representation of the vector of times, and an offset that jumps
     * to the count and the representations of the values. All the times are checked.
     *
     * @param rep value representation.
     * @return the time samples.
     * @throws IOException           if the file cannot be read.
     * @throws GeometryDataException if the time samples are not valid.
     */
    private TimeSamples readTimeSamples(final long rep) throws IOException, GeometryDataException {
        final var cursor = outOfLine(rep);
        seekRelative(cursor);
        final var timesRep = cursor.readLong();
        if (USDCValueRep.type(timesRep) != USDCValueRep.TYPE_DOUBLE_VECTOR || USDCValueRep.isArray(timesRep)) {
            throw wrongRepresentation(timesRep);
        }
        seekRelative(cursor);
        final var valueCount = cursor.readLong();
        final var valuesPosition = cursor.position();

        final var times = outOfLine(timesRep);
        final var count = times.readLong();
        if (count != valueCount || count < 0 || count > times.remaining() / Double.BYTES
                || count > cursor.remaining() / Long.BYTES) {
            throw new GeometryDataException(INVALID + "wrong number of time samples: "
                    + Long.toUnsignedString(count) + " times and " + Long.toUnsignedString(valueCount) + " values");
        }
        final var timesPosition = times.position();
        for (var i = 0L; i < count; i++) {
            if (!Double.isFinite(times.readDouble())) {
                throw new GeometryDataException(INVALID + "the time of a sample is not a finite number");
            }
        }
        return new TimeSamples(count, input.cursor(timesPosition, timesPosition + count * Double.BYTES),
                input.cursor(valuesPosition, valuesPosition + count * Long.BYTES));
    }

    /**
     * Checks the count of elements of a list that is kept in memory, before it is allocated.
     *
     * @param count        number of elements.
     * @param elementBytes number of bytes of each element, at least.
     * @param cursor       cursor at the first element.
     * @param limit        largest number of elements.
     * @return the number of elements.
     * @throws GeometryDataException if the count is over the limit or the layer cannot hold it.
     */
    private static int checkCount(final long count, final int elementBytes, final USDCInput.Cursor cursor,
                                  final int limit) throws GeometryDataException {
        if (count < 0 || count > cursor.remaining() / elementBytes) {
            throw new GeometryDataException(INVALID + "wrong number of elements " + Long.toUnsignedString(count));
        }
        if (count > limit) {
            throw overLimit(limit);
        }
        return (int) count;
    }

    /**
     * Checks the length of an array that is kept in memory.
     *
     * @param count number of elements.
     * @throws GeometryDataException if it is over the limit.
     */
    private static void checkLength(final long count) throws GeometryDataException {
        if (count > USDAParser.MAX_IN_MEMORY_ELEMENTS) {
            throw overLimit(USDAParser.MAX_IN_MEMORY_ELEMENTS);
        }
    }

    /**
     * Subtracts values from those that the dictionary that is being read can still have.
     *
     * @param values number of values.
     * @param depth  number of dictionaries that contain them; when it is zero they are not counted.
     * @throws GeometryDataException if the dictionary has too many values.
     */
    private void charge(final long values, final int depth) throws GeometryDataException {
        if (depth > 0) {
            dictionaryValues -= values;
            if (dictionaryValues < 0) {
                throw new GeometryDataException("Dictionary of a USDC layer over the limit of "
                        + MAX_DICTIONARY_VALUES + " elements");
            }
        }
    }

    /**
     * Creates the exception of a list that is over a limit.
     *
     * @param limit largest number of elements.
     * @return the exception.
     */
    private static GeometryDataException overLimit(final int limit) {
        return new GeometryDataException("Array over the limit of " + limit + " elements kept in memory");
    }

    /**
     * Creates the exception of a value representation that cannot be of a value of its type.
     *
     * @param rep value representation.
     * @return the exception.
     */
    private static GeometryDataException wrongRepresentation(final long rep) {
        return new GeometryDataException(INVALID + "wrong value representation 0x" + Long.toHexString(rep));
    }

    /**
     * Receives the length of each path that is going to be kept in memory.
     */
    @FunctionalInterface
    interface PathCounter {

        /**
         * Called before the text of a path is built.
         *
         * @param characters number of characters of the text.
         * @throws GeometryDataException if there is no room for it.
         */
        void count(long characters) throws GeometryDataException;
    }

    /**
     * Kinds of list operations, declared in the order in which a text layer writes them.
     */
    enum ListOperationKind {

        /**
         * The list replaces any other one.
         */
        EXPLICIT(0x02),

        /**
         * Items that are removed.
         */
        DELETED(0x08),

        /**
         * Items that are added.
         */
        ADDED(0x04),

        /**
         * Items that are added at the beginning.
         */
        PREPENDED(0x20),

        /**
         * Items that are added at the end.
         */
        APPENDED(0x40),

        /**
         * Order of the items.
         */
        ORDERED(0x10);

        /**
         * Kinds in the order in which a crate layer stores their lists.
         */
        private static final List<ListOperationKind> STORED_ORDER =
                List.of(EXPLICIT, ADDED, PREPENDED, APPENDED, DELETED, ORDERED);

        /**
         * Bit of the header that says that the list is stored.
         */
        private final int bit;

        /**
         * Constructor.
         *
         * @param bit bit of the header that says that the list is stored.
         */
        ListOperationKind(final int bit) {
            this.bit = bit;
        }
    }

    /**
     * An operation of a list operation.
     *
     * @param kind  what is done with the items.
     * @param items items: {@link String} or {@link USDAParser.PrimPath}.
     */
    record ListOperation(ListOperationKind kind, List<Object> items) {
    }

    /**
     * Value whose type is not decoded.
     *
     * @param type      code of the type, see {@link USDCValueRep}.
     * @param arrayEdit true if the value is an array edit.
     */
    record Unsupported(int type, boolean arrayEdit) {
    }

    /**
     * Time samples of an attribute. Neither the times nor the values are kept in the heap: they are read from the
     * layer when they are asked for, through two cursors, which is efficient when samples are read in order.
     */
    static final class TimeSamples {

        /**
         * Number of samples.
         */
        private final long size;

        /**
         * Cursor over the times.
         */
        private final USDCInput.Cursor times;

        /**
         * Cursor over the representations of the values.
         */
        private final USDCInput.Cursor values;

        /**
         * Position of the first time.
         */
        private final long timesPosition;

        /**
         * Position of the first representation.
         */
        private final long valuesPosition;

        /**
         * Constructor.
         *
         * @param size   number of samples.
         * @param times  cursor at the first time.
         * @param values cursor at the first representation of a value.
         */
        private TimeSamples(final long size, final USDCInput.Cursor times, final USDCInput.Cursor values) {
            this.size = size;
            this.times = times;
            this.values = values;
            timesPosition = times.position();
            valuesPosition = values.position();
        }

        /**
         * Gets the number of samples.
         *
         * @return number of samples.
         */
        long size() {
            return size;
        }

        /**
         * Gets the time of a sample.
         *
         * @param index index of the sample.
         * @return the time, a finite number.
         * @throws IOException               if the file cannot be read.
         * @throws GeometryDataException     if the file has shrunk.
         * @throws IndexOutOfBoundsException if there is no such sample.
         */
        double time(final long index) throws IOException, GeometryDataException {
            Objects.checkIndex(index, size);
            times.seek(timesPosition + index * Double.BYTES);
            return times.readDouble();
        }

        /**
         * Gets the representation of the value of a sample, which can be a value block.
         *
         * @param index index of the sample.
         * @return value representation.
         * @throws IOException               if the file cannot be read.
         * @throws GeometryDataException     if the file has shrunk.
         * @throws IndexOutOfBoundsException if there is no such sample.
         */
        long valueRep(final long index) throws IOException, GeometryDataException {
            Objects.checkIndex(index, size);
            values.seek(valuesPosition + index * Long.BYTES);
            return values.readLong();
        }
    }

    /**
     * Sink that keeps the numbers of a value in a list, as {@link USDAParser} has them.
     */
    private static final class ListSink implements USDAParser.ArraySink {

        /**
         * Numbers.
         */
        private final List<Object> values = new ArrayList<>();

        @Override
        public void integer(final long value) {
            values.add(value);
        }

        @Override
        public void number(final double value) {
            values.add(value);
        }

        @Override
        public void end(final Map<String, Object> metadata) {
            // the end of the numbers is not notified
        }
    }
}
