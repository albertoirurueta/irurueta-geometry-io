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
import java.io.IOException;
import java.io.OutputStream;

/**
 * Writes a USD layer as text (USDA, UTF-8) to an output stream, through a byte buffer: no {@code String} is built for
 * each number, so arrays with millions of values are streamed with bounded memory (an array is written on one line).
 * <p>
 * Floating point numbers are written with the shortest text that reads back equal (what
 * {@link StringBuilder#append(float)} gives, reusing one builder), without the trailing {@code .0}; negative zero
 * keeps its sign, as in the crate encoding. Values that are not finite are a {@link GeometryDataException}. The output
 * stream is never closed: the caller owns it. This class is not thread safe.
 * <p>
 * A local implementation of the number code is used instead of the one of {@code ThreeMFChunkWriter}, which builds a
 * {@code String} for each number and is private to it; this class writes into a reusable builder instead. The UTF-8
 * encoding of code points is shared with {@code ThreeMFChunkWriter} through {@code UTF8Encoder}.
 */
public class USDALayerWriter extends USDLayerWriter {

    /**
     * Default size of the buffer of bytes.
     */
    static final int DEFAULT_BUFFER_SIZE = 65536;

    /**
     * Smallest size of the buffer of bytes (it must hold a code point).
     */
    private static final int MIN_BUFFER_SIZE = 8;

    /**
     * Number of spaces of each level of indentation.
     */
    private static final int INDENT = 4;

    /**
     * Number of values of a matrix.
     */
    private static final int MATRIX_SIZE = 16;

    /**
     * Number of values of a row of a matrix, and of a quaternion.
     */
    private static final int ROW_SIZE = 4;

    /**
     * Initial capacity of the builder of numbers.
     */
    private static final int NUMBER_CAPACITY = 32;

    /**
     * Suffix of a number that has no fractional part.
     */
    private static final String ZERO_FRACTION = ".0";

    /**
     * Suffix of the type of an array.
     */
    private static final String ARRAY_SUFFIX = "[]";

    /**
     * Separator between a name and the start of an array.
     */
    private static final String EQUALS_BRACKET = " = [";

    /**
     * Space.
     */
    private static final String SPACE = " ";

    /**
     * Line break.
     */
    private static final String NEWLINE = "\n";

    /**
     * Separator between a name and its value.
     */
    private static final String EQUALS = " = ";

    /**
     * Separator between values.
     */
    private static final String COMMA = ", ";

    /**
     * Code point that replaces the one that cannot be encoded.
     */
    private static final int REPLACEMENT = 0xFFFD;

    /**
     * First code point that needs four bytes in UTF-8.
     */
    private static final int THREE_BYTES_LIMIT = 0x10000;

    /**
     * Closing of an array, with the line break.
     */
    private static final String CLOSE_ARRAY = "]\n";

    /**
     * Message of an invalid count.
     */
    private static final String INVALID_COUNT = "Invalid count";

    /**
     * Message of a value that is not an array.
     */
    private static final String NOT_ARRAY = "The value is not a supported array";

    /**
     * Output where the text is written.
     */
    private final OutputStream out;

    /**
     * Buffer of bytes.
     */
    private final byte[] buffer;

    /**
     * Bytes of the UTF-8 encoding of the last code point.
     */
    private final byte[] utf8Bytes = new byte[UTF8Encoder.MAX_BYTES];

    /**
     * Builder used to format numbers.
     */
    private final StringBuilder digits = new StringBuilder(NUMBER_CAPACITY);

    /**
     * Number of bytes used of the buffer.
     */
    private int used;

    /**
     * Number of bytes already written to the output.
     */
    private long flushed;

    /**
     * Current level of indentation.
     */
    private int indent;

    /**
     * Indicates if the layer was started.
     */
    private boolean begun;

    /**
     * Indicates if the layer was ended.
     */
    private boolean ended;

    /**
     * Constructor.
     *
     * @param out output where the text is written; it is never closed.
     */
    public USDALayerWriter(final OutputStream out) {
        this(out, DEFAULT_BUFFER_SIZE);
    }

    /**
     * Constructor.
     *
     * @param out        output where the text is written; it is never closed.
     * @param bufferSize size of the buffer of bytes (at least 8).
     * @throws IllegalArgumentException if the buffer is too small.
     */
    USDALayerWriter(final OutputStream out, final int bufferSize) {
        if (bufferSize < MIN_BUFFER_SIZE) {
            throw new IllegalArgumentException("The buffer is too small");
        }
        this.out = out;
        this.buffer = new byte[bufferSize];
    }

    /**
     * Flushes the buffer to the output, which is not closed.
     *
     * @throws IOException if the data cannot be written.
     */
    @Override
    public void close() throws IOException {
        flush();
    }

    /**
     * Starts the layer, writing the header and its metadata.
     *
     * @param defaultPrim   name of the default prim.
     * @param metersPerUnit number of meters of a unit of the scene; positive and finite.
     * @param upAxis        up axis of the scene.
     * @throws IOException              if the data cannot be written.
     * @throws GeometryDataException    if {@code metersPerUnit} is not finite.
     * @throws IllegalArgumentException if the default prim is not an identifier or {@code metersPerUnit} is not
     *                                  positive.
     * @throws IllegalStateException    if the layer was already started.
     */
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
        text(USDFormat.USDA_HEADER);
        text("\n(\n");
        indent = 1;
        line();
        text(USDFormat.META_DEFAULT_PRIM + EQUALS + USDNames.quote(defaultPrim) + NEWLINE);
        line();
        text(USDFormat.META_METERS_PER_UNIT + EQUALS);
        number(metersPerUnit);
        put('\n');
        line();
        text(USDFormat.META_UP_AXIS + EQUALS + USDNames.quote(upAxis.getToken()) + NEWLINE);
        indent = 0;
        text(")\n");
    }

    /**
     * Starts a prim ({@code def}), nested in the one that is open (if any).
     *
     * @param typeName name of the type of the prim (e.g. {@code Mesh}).
     * @param name     name of the prim.
     * @param options  metadata of the prim.
     * @throws IOException              if the data cannot be written.
     * @throws IllegalArgumentException if a name is not valid.
     * @throws IllegalStateException    if the layer is not open.
     */
    @Override
    public void beginPrim(final String typeName, final String name, final PrimOptions options) throws IOException {
        checkOpen();
        requireIdentifier(typeName, false);
        pushPrim(name);
        put('\n');
        line();
        text(USDFormat.SPECIFIER_DEF + SPACE + typeName + SPACE + USDNames.quote(name));
        if (options != null && !options.isEmpty()) {
            text(" (\n");
            indent++;
            if (options.kind() != null) {
                line();
                text(USDFormat.META_KIND + EQUALS + USDNames.quote(options.kind()) + NEWLINE);
            }
            if (options.displayName() != null) {
                line();
                text(USDFormat.META_DISPLAY_NAME + EQUALS + USDNames.quote(options.displayName()) + NEWLINE);
            }
            if (!options.apiSchemas().isEmpty()) {
                line();
                text("prepend " + USDFormat.META_API_SCHEMAS + EQUALS_BRACKET);
                var first = true;
                for (final var schema : options.apiSchemas()) {
                    requireIdentifier(schema, false);
                    if (!first) {
                        text(COMMA);
                    }
                    first = false;
                    text(USDNames.quote(schema));
                }
                text(CLOSE_ARRAY);
            }
            indent--;
            line();
            put(')');
        }
        put('\n');
        line();
        text("{\n");
        indent++;
    }

    /**
     * Ends the innermost prim.
     *
     * @throws IOException           if the data cannot be written.
     * @throws IllegalStateException if no prim is open.
     */
    @Override
    public void endPrim() throws IOException {
        checkOpen();
        popPrim();
        indent--;
        line();
        text("}\n");
    }

    /**
     * Writes an attribute with a value that is kept in memory.
     *
     * @param type    USD type name (e.g. {@code float3}, {@code token[]}).
     * @param name    name of the attribute.
     * @param uniform true for a uniform attribute.
     * @param value   value, of the Java type that the description of the class gives for {@code type}.
     * @throws IOException              if the data cannot be written, or a number is not finite
     *                                  ({@link GeometryDataException}).
     * @throws IllegalArgumentException if a name is not valid or the value does not fit the type.
     * @throws IllegalStateException    if the layer is not open.
     */
    @Override
    public void attribute(final String type, final String name, final boolean uniform, final Object value)
            throws IOException, GeometryDataException {
        checkOpen();
        requireIdentifier(type, true);
        requireIdentifier(name, true);
        line();
        if (uniform) {
            text("uniform ");
        }
        text(type + SPACE + name + EQUALS);
        final var isArray = type.endsWith(ARRAY_SUFFIX);
        final var base = isArray ? type.substring(0, type.length() - ARRAY_SUFFIX.length()) : type;
        final var tupleSize = tupleSizeOf(base);
        if (isArray) {
            put('[');
            writeElements(base, value, tupleSize, lengthOf(value));
            put(']');
        } else if (value instanceof float[] || value instanceof double[]) {
            writeTuple(value, 0, tupleSize);
        } else {
            writeScalar(base, value);
        }
        put('\n');
    }

    /**
     * Writes an array of floats on one line.
     *
     * @param type          USD type name of an array (e.g. {@code point3f[]}).
     * @param name          name of the attribute.
     * @param tupleSize     number of floats of each element of the array.
     * @param values        values; only the first {@code count} are used.
     * @param count         number of floats to write, a multiple of {@code tupleSize}.
     * @param interpolation interpolation of a primvar, or {@code null} for none.
     * @throws IOException              if the data cannot be written, or a value is not finite
     *                                  ({@link GeometryDataException}).
     * @throws IllegalArgumentException if a name is not valid or the count does not fit.
     * @throws IllegalStateException    if the layer is not open.
     */
    @Override
    public void floatArray(final String type, final String name, final int tupleSize, final float[] values,
                    final int count, final String interpolation) throws IOException, GeometryDataException {
        checkOpen();
        requireIdentifier(type, true);
        requireIdentifier(name, true);
        if (tupleSize < 1 || count < 0 || count > values.length || count % tupleSize != 0) {
            throw new IllegalArgumentException("Invalid count or tuple size");
        }
        line();
        text(type + SPACE + name + EQUALS_BRACKET);
        writeElements("", values, tupleSize, count);
        put(']');
        if (interpolation != null) {
            text(" (interpolation = " + USDNames.quote(interpolation) + ")");
        }
        put('\n');
    }

    /**
     * Writes an array of {@code int} on one line.
     *
     * @param name   name of the attribute.
     * @param values values; only the first {@code count} are used.
     * @param count  number of values to write.
     * @throws IOException              if the data cannot be written.
     * @throws GeometryDataException    never in practice for integers; part of the common contract.
     * @throws IllegalArgumentException if the name is not valid or the count does not fit.
     * @throws IllegalStateException    if the layer is not open.
     */
    @Override
    public void intArray(final String name, final int[] values, final int count)
            throws IOException, GeometryDataException {
        checkOpen();
        requireIdentifier(name, true);
        if (count < 0 || count > values.length) {
            throw new IllegalArgumentException(INVALID_COUNT);
        }
        line();
        text(USDFormat.TYPE_INT_ARRAY + SPACE + name + EQUALS_BRACKET);
        writeElements("", values, 1, count);
        text(CLOSE_ARRAY);
    }

    /**
     * Writes an array of {@code int} whose values are all equal, on one line.
     *
     * @param name  name of the attribute.
     * @param value value of every element.
     * @param count number of elements.
     * @throws IOException              if the data cannot be written.
     * @throws IllegalArgumentException if the name is not valid or the count is negative.
     * @throws IllegalStateException    if the layer is not open.
     */
    @Override
    public void constantIntArray(final String name, final int value, final long count) throws IOException {
        checkOpen();
        requireIdentifier(name, true);
        if (count < 0) {
            throw new IllegalArgumentException(INVALID_COUNT);
        }
        line();
        text(USDFormat.TYPE_INT_ARRAY + SPACE + name + EQUALS_BRACKET);
        for (var i = 0L; i < count; i++) {
            if (i > 0) {
                text(COMMA);
            }
            number(value);
        }
        text(CLOSE_ARRAY);
    }

    /**
     * Writes a relationship with one target.
     *
     * @param name       name of the relationship.
     * @param targetPath path of the target prim.
     * @throws IOException              if the data cannot be written.
     * @throws IllegalArgumentException if the name or the path is not valid.
     * @throws IllegalStateException    if the layer is not open.
     */
    @Override
    public void relationship(final String name, final String targetPath) throws IOException {
        checkOpen();
        requireIdentifier(name, true);
        line();
        text("rel " + name + EQUALS + pathText(targetPath) + NEWLINE);
    }

    /**
     * Ends the layer and flushes the buffer, without closing the output.
     *
     * @throws IOException           if the data cannot be written.
     * @throws IllegalStateException if the layer is not open or a prim is still open.
     */
    @Override
    public void end() throws IOException {
        checkOpen();
        if (getDepth() != 0) {
            throw new IllegalStateException("A prim is still open");
        }
        ended = true;
        flush();
    }

    /**
     * Writes an attribute connected to another one.
     *
     * @param type       USD type name of the attribute.
     * @param name       name of the attribute.
     * @param targetPath path of the attribute that it reads.
     * @throws IOException              if the data cannot be written.
     * @throws IllegalArgumentException if a name or the path is not valid.
     * @throws IllegalStateException    if the layer is not open.
     */
    @Override
    void connection(final String type, final String name, final String targetPath) throws IOException {
        checkOpen();
        requireIdentifier(type, true);
        requireIdentifier(name, true);
        line();
        text(type + SPACE + name + ".connect = " + pathText(targetPath) + NEWLINE);
    }

    /**
     * Declares an attribute that has no value.
     *
     * @param type USD type name of the attribute.
     * @param name name of the attribute.
     * @throws IOException              if the data cannot be written.
     * @throws IllegalArgumentException if the type or the name is not valid.
     * @throws IllegalStateException    if the layer is not open.
     */
    @Override
    void declaration(final String type, final String name) throws IOException {
        checkOpen();
        requireIdentifier(type, true);
        requireIdentifier(name, true);
        line();
        text(type + SPACE + name + NEWLINE);
    }

    /**
     * Gets the number of bytes written so far, including those still buffered.
     *
     * @return number of bytes of the layer.
     */
    @Override
    long getLength() {
        return flushed + used;
    }

    /**
     * Checks that the layer is started and not ended.
     */
    private void checkOpen() {
        if (!begun || ended) {
            throw new IllegalStateException("The layer is not open");
        }
    }

    /**
     * Checks that a number is finite.
     *
     * @param value value to check.
     * @throws GeometryDataException if it is not finite.
     */
    private static void checkFinite(final double value) throws GeometryDataException {
        if (!Double.isFinite(value)) {
            throw new GeometryDataException("A USD layer cannot hold a value that is not finite");
        }
    }

    /**
     * Gets the text of a path between angle brackets.
     *
     * @param path path to write.
     * @return text of the path.
     * @throws IllegalArgumentException if the path is empty or has characters that cannot be written.
     */
    private static String pathText(final String path) {
        if (path == null || path.isEmpty()) {
            throw new IllegalArgumentException("The path is empty");
        }
        for (var i = 0; i < path.length(); i++) {
            final var c = path.charAt(i);
            if (c == '<' || c == '>' || c <= ' ') {
                throw new IllegalArgumentException("Invalid path: " + path);
            }
        }
        return "<" + path + ">";
    }

    /**
     * Gets the number of components of the tuple of a type.
     *
     * @param base USD type name without {@code []}.
     * @return number of components (given by the first digit of the name), 1 if it is not a tuple.
     */
    private static int tupleSizeOf(final String base) {
        if (base.startsWith("matrix")) {
            return MATRIX_SIZE;
        }
        if (base.startsWith("quat")) {
            return ROW_SIZE;
        }
        for (var i = 0; i < base.length(); i++) {
            final var c = base.charAt(i);
            if (c >= '0' && c <= '9') {
                return c >= '2' && c <= '4' ? c - '0' : 1;
            }
        }
        return 1;
    }

    /**
     * Gets the length of an array value.
     *
     * @param value array.
     * @return its length.
     * @throws IllegalArgumentException if the value is not an array of a supported type.
     */
    private static int lengthOf(final Object value) {
        return switch (value) {
            case int[] a -> a.length;
            case float[] a -> a.length;
            case double[] a -> a.length;
            case String[] a -> a.length;
            case null, default -> throw new IllegalArgumentException(NOT_ARRAY);
        };
    }

    /**
     * Writes the elements of an array, grouping the tuples between parentheses.
     *
     * @param base      USD type name of an element without {@code []}; {@code "asset"} writes asset paths.
     * @param array     array with the components.
     * @param tupleSize number of components of each element.
     * @param count     number of components to write.
     * @throws IOException if the data cannot be written.
     * @throws GeometryDataException if a number is not finite.
     */
    private void writeElements(final String base, final Object array, final int tupleSize, final int count)
            throws IOException, GeometryDataException {
        if (count % tupleSize != 0) {
            throw new IllegalArgumentException("The number of components does not fit the tuples");
        }
        final var asset = USDFormat.TYPE_ASSET.equals(base);
        for (var i = 0; i < count; i += tupleSize) {
            if (i > 0) {
                text(COMMA);
            }
            if (tupleSize == 1) {
                writeComponent(array, i, asset);
            } else {
                writeTuple(array, i, tupleSize);
            }
        }
    }

    /**
     * Writes a tuple of numbers between parentheses; a matrix is written as four rows.
     *
     * @param array number array with the components.
     * @param start index of the first component.
     * @param size  number of components.
     * @throws IOException              if the data cannot be written.
     * @throws IllegalArgumentException if the array is too short.
     * @throws GeometryDataException if a number is not finite.
     */
    private void writeTuple(final Object array, final int start, final int size)
            throws IOException, GeometryDataException {
        if (start + size > lengthOf(array)) {
            throw new IllegalArgumentException("The tuple does not fit the array");
        }
        final var rows = size == MATRIX_SIZE;
        put('(');
        for (var i = 0; i < size; i++) {
            if (rows && i % ROW_SIZE == 0) {
                if (i > 0) {
                    text("), ");
                }
                put('(');
            } else if (i > 0) {
                text(COMMA);
            }
            writeComponent(array, start + i, false);
        }
        if (rows) {
            put(')');
        }
        put(')');
    }

    /**
     * Writes one component of an array.
     *
     * @param array array of a supported type.
     * @param index index of the component.
     * @param asset true to write the strings as asset paths.
     * @throws IOException if the data cannot be written.
     * @throws GeometryDataException if a number is not finite.
     */
    private void writeComponent(final Object array, final int index, final boolean asset)
            throws IOException, GeometryDataException {
        switch (array) {
            case int[] a -> number(a[index]);
            case float[] a -> number(a[index]);
            case double[] a -> number(a[index]);
            case String[] a -> text(asset ? USDNames.assetPath(a[index]) : USDNames.quote(a[index]));
            case null, default -> throw new IllegalArgumentException(NOT_ARRAY);
        }
    }

    /**
     * Writes a scalar value.
     *
     * @param base  USD type name.
     * @param value value to write.
     * @throws IOException              if the data cannot be written.
     * @throws IllegalArgumentException if the value is of an unsupported type.
     * @throws GeometryDataException if a number is not finite.
     */
    private void writeScalar(final String base, final Object value) throws IOException, GeometryDataException {
        switch (value) {
            case Boolean b -> put(b ? '1' : '0');
            case Integer i -> number(i);
            case Long l -> number(l);
            case Float f -> number(f);
            case Double d -> number(d);
            case String s -> text(USDFormat.TYPE_ASSET.equals(base) ? USDNames.assetPath(s) : USDNames.quote(s));
            case null, default -> throw new IllegalArgumentException("Unsupported value for type " + base);
        }
    }

    /**
     * Writes the indentation of the current level.
     *
     * @throws IOException if the data cannot be written.
     */
    private void line() throws IOException {
        for (var i = indent * INDENT; i > 0; i--) {
            put(' ');
        }
    }

    /**
     * Writes an {@code int} in decimal.
     *
     * @param value value to write.
     * @throws IOException if the data cannot be written.
     */
    private void number(final long value) throws IOException {
        digits.setLength(0);
        digits.append(value);
        putDigits();
    }

    /**
     * Writes a {@code float} with the shortest text that reads back equal.
     *
     * @param value value to write.
     * @throws IOException if the data cannot be written or the value is not finite ({@link GeometryDataException}).
     */
    private void number(final float value) throws IOException, GeometryDataException {
        checkFinite(value);
        digits.setLength(0);
        digits.append(value);
        trimFraction();
        putDigits();
    }

    /**
     * Writes a {@code double} with the shortest text that reads back equal.
     *
     * @param value value to write.
     * @throws IOException if the data cannot be written or the value is not finite ({@link GeometryDataException}).
     */
    private void number(final double value) throws IOException, GeometryDataException {
        checkFinite(value);
        digits.setLength(0);
        digits.append(value);
        trimFraction();
        putDigits();
    }

    /**
     * Removes a fractional part that is zero from the builder of numbers.
     */
    private void trimFraction() {
        final var length = digits.length();
        if (length > ZERO_FRACTION.length() && digits.charAt(length - 1) == '0'
                && digits.charAt(length - 2) == '.') {
            digits.setLength(length - ZERO_FRACTION.length());
        }
    }

    /**
     * Writes the content of the builder of numbers, which is ASCII.
     *
     * @throws IOException if the data cannot be written.
     */
    private void putDigits() throws IOException {
        for (var i = 0; i < digits.length(); i++) {
            put(digits.charAt(i));
        }
    }

    /**
     * Writes text as UTF-8. Unpaired surrogates are replaced by U+FFFD.
     *
     * @param text text to write.
     * @throws IOException if the data cannot be written.
     */
    private void text(final String text) throws IOException {
        var i = 0;
        while (i < text.length()) {
            final var codePoint = text.codePointAt(i);
            i += Character.charCount(codePoint);
            utf8(Character.isSurrogate((char) codePoint) && codePoint < THREE_BYTES_LIMIT ? REPLACEMENT : codePoint);
        }
    }

    /**
     * Writes a code point as UTF-8.
     *
     * @param codePoint code point that is not a surrogate.
     * @throws IOException if the data cannot be written.
     */
    private void utf8(final int codePoint) throws IOException {
        final var encoded = UTF8Encoder.encode(codePoint, utf8Bytes);
        for (var i = 0; i < encoded; i++) {
            put(utf8Bytes[i]);
        }
    }

    /**
     * Writes one byte, flushing the buffer when it is full.
     *
     * @param value byte to write.
     * @throws IOException if the data cannot be written.
     */
    private void put(final int value) throws IOException {
        if (used == buffer.length) {
            flush();
        }
        buffer[used++] = (byte) value;
    }

    /**
     * Writes the buffer to the output.
     *
     * @throws IOException if the data cannot be written.
     */
    private void flush() throws IOException {
        if (used > 0) {
            out.write(buffer, 0, used);
            flushed += used;
            used = 0;
        }
    }
}
