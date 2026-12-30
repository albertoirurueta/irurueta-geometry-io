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
package com.irurueta.geometry.io.internal.collada;

import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.internal.core.ChunkStaging;
import com.irurueta.geometry.io.internal.core.NumberTokenizer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

/**
 * Reads the sources and inputs of a COLLADA document with StAX.
 * <p>
 * The {@code float_array} of a source is staged in a temporary file as it is read, so that no text of numbers is held,
 * and its accessor is applied when the values are copied. {@code Name_array} and {@code IDREF_array} are read as a
 * stream of names. A declared {@code count} never reserves memory: accessors are checked against what has been read.
 * <p>
 * The methods that read expect the reader of the document at the start tag of the element. Instances of this class are
 * not thread safe.
 */
final class COLLADASources {

    /**
     * Maximum offset of an input in the indices of a primitive.
     */
    static final int MAX_INPUT_OFFSET = 255;

    /**
     * Maximum stride of an accessor.
     */
    static final int MAX_STRIDE = 65_536;

    /**
     * Number of floats read at once from a staged source.
     */
    private static final int WINDOW_FLOATS = 16_384;

    /**
     * Initial number of values of a source read into memory.
     */
    private static final int INITIAL_CAPACITY = 16;

    /**
     * Maximum length of an array.
     */
    private static final int MAX_ARRAY_LENGTH = Integer.MAX_VALUE - 8;

    /**
     * Name of the attribute with the identifier.
     */
    private static final String ID = "id";

    /**
     * Name of the attribute with the offset.
     */
    private static final String OFFSET = "offset";

    /**
     * Start of the messages about a source.
     */
    private static final String THE_SOURCE = "The source ";

    /**
     * Reader of the document.
     */
    private final XMLStreamReader xml;

    /**
     * Helpers to read elements.
     */
    private final COLLADAXml parser;

    /**
     * Constructor.
     *
     * @param xml    reader of the document.
     * @param parser helpers that use the same reader.
     */
    COLLADASources(final XMLStreamReader xml, final COLLADAXml parser) {
        this.xml = xml;
        this.parser = parser;
    }

    /**
     * Copies the elements of a source.
     *
     * @param source     source.
     * @param components number of components that are used from each element.
     * @param sink       receiver of the elements.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the source has no {@code float_array} or the accessor does not fit in it.
     */
    static void copy(final SourceData source, final int components, final ElementSink sink)
            throws IOException, GeometryDataException {
        checkNumbers(source, components);
        final var perWindow = Math.max(1, WINDOW_FLOATS / source.stride);
        source.staging.openFileAccess();
        try {
            var done = 0;
            while (done < source.count) {
                final var n = Math.min(perWindow, source.count - done);
                final var length = (n - 1) * source.stride + components;
                final var values = source.staging.readFloats(
                        ((long) source.offset + (long) done * source.stride) * Float.BYTES, length);
                for (var i = 0; i < n; i++) {
                    sink.accept(values, i * source.stride);
                }
                done += n;
            }
        } finally {
            source.staging.closeFileAccess();
        }
    }

    /**
     * Checks whether a source has numbers and its accessor fits in them, without failing.
     *
     * @param source     source.
     * @param components number of components that are used from each element.
     * @return true if {@link #copy(SourceData, int, ElementSink)} can read it.
     */
    static boolean hasNumbers(final SourceData source, final int components) {
        return source.staging != null && fits(source, components, source.floatCount);
    }

    /**
     * Checks that a source has numbers and that its accessor fits in them.
     *
     * @param source     source.
     * @param components number of values that are used from each element.
     * @throws GeometryDataException if the source has no {@code float_array} or the accessor does not fit in it.
     */
    static void checkNumbers(final SourceData source, final int components) throws GeometryDataException {
        if (source.staging == null) {
            throw new GeometryDataException(THE_SOURCE + source.id + " has no float_array");
        }
        check(source, components, source.floatCount);
    }

    /**
     * Reads the values of a small source into memory. The array grows with what is read.
     *
     * @param source     source.
     * @param components number of values of each element, for example 16 for matrices.
     * @return the values, {@code components} for each element of the accessor.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the source has no {@code float_array}, the accessor does not fit in it or there
     *                               are too many values.
     */
    static double[] readDoubles(final SourceData source, final int components)
            throws IOException, GeometryDataException {
        if ((long) source.count * components > MAX_ARRAY_LENGTH) {
            throw new GeometryDataException(THE_SOURCE + source.id + " has too many values");
        }
        final var values = new DoubleValues(components);
        copy(source, components, values);
        return Arrays.copyOf(values.values, values.size);
    }

    /**
     * Gets the names that the accessor of a source reads, one for each element.
     *
     * @param source source read with {@link #readControllerSource(SourceData)}.
     * @return the names.
     * @throws GeometryDataException if the source has no array of names or the accessor does not fit in it.
     */
    static List<String> names(final SourceData source) throws GeometryDataException {
        if (source.names == null) {
            throw new GeometryDataException(THE_SOURCE + source.id + " has no Name_array or IDREF_array");
        }
        check(source, 1, source.names.size());
        final var result = new ArrayList<String>();
        for (var i = 0; i < source.count; i++) {
            result.add(source.names.get(source.offset + i * source.stride));
        }
        return result;
    }

    /**
     * Reads the attributes of an {@code input}. The reader stays at its start.
     *
     * @return input.
     * @throws GeometryDataException if it is not valid.
     */
    Input readInput() throws GeometryDataException {
        final var semantic = xml.getAttributeValue(null, "semantic");
        final var source = COLLADAXml.reference(xml.getAttributeValue(null, "source"));
        if (semantic == null || source == null) {
            throw new GeometryDataException("An input needs semantic and source");
        }
        final var offset = parser.intAttribute(OFFSET, 0);
        if (offset > MAX_INPUT_OFFSET) {
            throw new GeometryDataException("Input offset " + offset + " is greater than " + MAX_INPUT_OFFSET);
        }
        return new Input(semantic, source, offset, parser.intAttribute("set", 0));
    }

    /**
     * Reads a source of numbers, staging its {@code float_array}. Arrays of names are skipped.
     *
     * @param data source to fill, which the caller must close even if reading fails.
     * @throws XMLStreamException    if the XML is not valid.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the source cannot be interpreted.
     */
    void readSource(final SourceData data) throws XMLStreamException, IOException, GeometryDataException {
        readChildren(data, false);
    }

    /**
     * Reads a source of a controller, which can have numbers or names: its {@code float_array} is staged and the names
     * of its {@code Name_array} or {@code IDREF_array} are kept.
     *
     * @param data source to fill, which the caller must close even if reading fails.
     * @throws XMLStreamException    if the XML is not valid.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the source cannot be interpreted.
     */
    void readControllerSource(final SourceData data)
            throws XMLStreamException, IOException, GeometryDataException {
        readChildren(data, true);
    }

    /**
     * Reads the names of the current {@code Name_array} or {@code IDREF_array}, up to its end, without holding its
     * whole text. Child elements are skipped.
     *
     * @param sink receiver of the names, in order.
     * @throws XMLStreamException    if the XML is not valid.
     * @throws GeometryDataException if a name is longer than {@link COLLADAAnimationParser#MAX_NAME_LENGTH} characters,
     *                               or the sink fails.
     */
    void readNames(final NameSink sink) throws XMLStreamException, GeometryDataException {
        final var token = new StringBuilder();
        while (xml.hasNext()) {
            final var event = xml.next();
            if (event == XMLStreamConstants.END_ELEMENT) {
                break;
            }
            if (event == XMLStreamConstants.START_ELEMENT) {
                parser.skip();
            } else if (COLLADAXml.isText(event)) {
                splitNames(token, sink);
            }
        }
        addName(token, sink);
    }

    /**
     * Checks that an accessor fits in its array.
     *
     * @param source     source.
     * @param components number of values that are used from each element.
     * @param length     length of the array.
     * @throws GeometryDataException if it does not fit.
     */
    private static void check(final SourceData source, final int components, final long length)
            throws GeometryDataException {
        if (!fits(source, components, length)) {
            throw new GeometryDataException("The accessor of " + source.id + " exceeds its array");
        }
    }

    /**
     * Checks whether the accessor of a source fits in its array.
     *
     * @param source     source.
     * @param components number of components that are used from each element.
     * @param length     number of values of the array.
     * @return true if every element is inside the array.
     */
    private static boolean fits(final SourceData source, final int components, final long length) {
        return source.count <= 0 || source.offset + (long) (source.count - 1) * source.stride + components <= length;
    }

    /**
     * Reads the arrays and the accessor of a source.
     *
     * @param data      source to fill.
     * @param withNames true to keep the arrays of names.
     * @throws XMLStreamException    if the XML is not valid.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the source cannot be interpreted.
     */
    private void readChildren(final SourceData data, final boolean withNames)
            throws XMLStreamException, IOException, GeometryDataException {
        while (parser.nextChild()) {
            switch (xml.getLocalName()) {
                case "float_array" -> readFloatArray(data);
                case "Name_array" -> readNameArray(data, withNames, false);
                case "IDREF_array" -> readNameArray(data, withNames, true);
                case "technique_common" -> readAccessor(data);
                default -> parser.skip();
            }
        }
    }

    /**
     * Stages a {@code float_array}.
     *
     * @param data source.
     * @throws XMLStreamException    if the XML is not valid.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if a number is malformed.
     */
    private void readFloatArray(final SourceData data)
            throws XMLStreamException, IOException, GeometryDataException {
        data.close();
        data.arrayId = xml.getAttributeValue(null, ID);
        data.staging = new ChunkStaging();
        data.staging.begin();
        final var sink = new FloatSink(data.staging);
        parser.readText(new NumberTokenizer(sink, false));
        data.staging.end();
        data.floatCount = sink.count;
    }

    /**
     * Reads or skips an array of names.
     *
     * @param data   source.
     * @param keep   true to keep the names, false to skip the array.
     * @param idRefs true if the names are identifiers of elements.
     * @throws XMLStreamException    if the XML is not valid.
     * @throws GeometryDataException if a name is too long.
     */
    private void readNameArray(final SourceData data, final boolean keep, final boolean idRefs)
            throws XMLStreamException, GeometryDataException {
        if (keep) {
            final var names = new ArrayList<String>();
            readNames(names::add);
            data.names = names;
            data.idReferences = idRefs;
        } else {
            parser.skip();
        }
    }

    /**
     * Reads the accessor of a source.
     *
     * @param data source.
     * @throws XMLStreamException    if the XML is not valid.
     * @throws GeometryDataException if the accessor is not valid.
     */
    private void readAccessor(final SourceData data) throws XMLStreamException, GeometryDataException {
        while (parser.nextChild()) {
            if ("accessor".equals(xml.getLocalName())) {
                data.count = parser.intAttribute("count", 0);
                data.offset = parser.intAttribute(OFFSET, 0);
                data.stride = parser.intAttribute("stride", 1);
                if (data.stride < 1 || data.stride > MAX_STRIDE) {
                    throw new GeometryDataException("Invalid stride: " + data.stride);
                }
                var params = 0;
                while (parser.nextChild()) {
                    if ("param".equals(xml.getLocalName())) {
                        params++;
                    }
                    parser.skip();
                }
                data.components = params > 0 ? params : data.stride;
            } else {
                parser.skip();
            }
        }
    }

    /**
     * Splits the text of the current event into names. A name can continue in the next event.
     *
     * @param token characters of the name being read.
     * @param sink  receiver of the names.
     * @throws GeometryDataException if a name is too long, or the sink fails.
     */
    private void splitNames(final StringBuilder token, final NameSink sink) throws GeometryDataException {
        final var chars = xml.getTextCharacters();
        final var start = xml.getTextStart();
        final var end = start + xml.getTextLength();
        for (var i = start; i < end; i++) {
            if (chars[i] <= ' ') {
                addName(token, sink);
            } else {
                if (token.length() == COLLADAAnimationParser.MAX_NAME_LENGTH) {
                    throw new GeometryDataException(
                            "A name is longer than " + COLLADAAnimationParser.MAX_NAME_LENGTH + " characters");
                }
                token.append(chars[i]);
            }
        }
    }

    /**
     * Gives the name being read, if any.
     *
     * @param token characters of the name, which are removed.
     * @param sink  receiver of the names.
     * @throws GeometryDataException if the sink fails.
     */
    private static void addName(final StringBuilder token, final NameSink sink) throws GeometryDataException {
        if (!token.isEmpty()) {
            sink.accept(token.toString());
            token.setLength(0);
        }
    }

    /**
     * Receives the elements of a source.
     */
    @FunctionalInterface
    interface ElementSink {

        /**
         * Receives an element.
         *
         * @param values values.
         * @param base   index of the first component of the element.
         * @throws IOException if an I/O error occurs.
         */
        void accept(float[] values, int base) throws IOException;
    }

    /**
     * Receives the names of an array.
     */
    @FunctionalInterface
    interface NameSink {

        /**
         * Receives a name.
         *
         * @param name name.
         * @throws GeometryDataException if it is not valid.
         */
        void accept(String name) throws GeometryDataException;
    }

    /**
     * Receives an index.
     */
    @FunctionalInterface
    interface IntReceiver {

        /**
         * Receives an index.
         *
         * @param value index.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if it is not valid.
         */
        void accept(int value) throws IOException, GeometryDataException;
    }

    /**
     * Input of a primitive, of {@code vertices} or of a controller.
     *
     * @param semantic semantic.
     * @param source   identifier of the source.
     * @param offset   offset in the indices of a vertex.
     * @param set      set, 0 if not given.
     */
    record Input(String semantic, String source, int offset, int set) {
    }

    /**
     * Source: an array staged in a file or a list of names, and its accessor. Closing it deletes the file.
     */
    static final class SourceData implements AutoCloseable {

        /**
         * Identifier of the source, or null.
         */
        private final String id;

        /**
         * Identifier of the {@code float_array}, or null.
         */
        private String arrayId;

        /**
         * Staged floats, or null if the source has no {@code float_array}.
         */
        private ChunkStaging staging;

        /**
         * Number of floats.
         */
        private long floatCount;

        /**
         * Names of the array of names, or null.
         */
        private List<String> names;

        /**
         * True if the names are identifiers of elements ({@code IDREF_array}).
         */
        private boolean idReferences;

        /**
         * Number of elements of the accessor.
         */
        private int count;

        /**
         * Offset of the accessor, in values of the array.
         */
        private int offset;

        /**
         * Stride of the accessor, in values of the array.
         */
        private int stride = 1;

        /**
         * Number of components of an element.
         */
        private int components;

        /**
         * Constructor.
         *
         * @param id identifier of the source, or null.
         */
        SourceData(final String id) {
            this.id = id;
        }

        @Override
        public void close() {
            if (staging != null) {
                staging.close();
            }
        }

        /**
         * Gets the identifier of the source.
         *
         * @return identifier, or null.
         */
        String id() {
            return id;
        }

        /**
         * Gets the identifier of the {@code float_array}.
         *
         * @return identifier, or null.
         */
        String arrayId() {
            return arrayId;
        }

        /**
         * Gets the staged numbers.
         *
         * @return staging, or null if the source has no {@code float_array}.
         */
        ChunkStaging staging() {
            return staging;
        }

        /**
         * Checks whether the names are identifiers of elements.
         *
         * @return true if they come from an {@code IDREF_array}.
         */
        boolean idReferences() {
            return idReferences;
        }

        /**
         * Gets the number of elements of the accessor, which has not been checked against the array.
         *
         * @return count.
         */
        int count() {
            return count;
        }

        /**
         * Gets the offset of the accessor.
         *
         * @return offset, in values of the array.
         */
        int offset() {
            return offset;
        }

        /**
         * Gets the stride of the accessor.
         *
         * @return stride, in values of the array.
         */
        int stride() {
            return stride;
        }

        /**
         * Gets the number of components of an element: the number of params of the accessor, or its stride without
         * params.
         *
         * @return number of components.
         */
        int components() {
            return components;
        }
    }

    /**
     * Receives the indices of a list of integers, which cannot be negative.
     */
    static final class IndexSink implements NumberTokenizer.Sink {

        /**
         * Receiver of the indices.
         */
        private final IntReceiver receiver;

        /**
         * Constructor.
         *
         * @param receiver receiver of the indices.
         */
        IndexSink(final IntReceiver receiver) {
            this.receiver = receiver;
        }

        @Override
        public void onLong(final long value) throws GeometryDataException {
            if (value < 0 || value > Integer.MAX_VALUE) {
                throw new GeometryDataException("Index out of range: " + value);
            }
            try {
                receiver.accept((int) value);
            } catch (final IOException e) {
                throw new UncheckedIOException(e);
            }
        }

        @Override
        public void onDouble(final double value) throws GeometryDataException {
            throw new GeometryDataException("An index is not an integer: " + value);
        }
    }

    /**
     * Stages the numbers of a text in a file, as floats.
     */
    private static final class FloatSink implements NumberTokenizer.Sink {

        /**
         * Staging.
         */
        private final ChunkStaging staging;

        /**
         * Number of floats written.
         */
        private long count;

        /**
         * Constructor.
         *
         * @param staging staging, started.
         */
        FloatSink(final ChunkStaging staging) {
            this.staging = staging;
        }

        @Override
        public void onLong(final long value) {
            put((float) value);
        }

        @Override
        public void onDouble(final double value) {
            put((float) value);
        }

        /**
         * Writes a float.
         *
         * @param value value.
         */
        private void put(final float value) {
            try {
                staging.putFloat(value);
                count++;
            } catch (final IOException e) {
                throw new UncheckedIOException(e);
            }
        }
    }

    /**
     * Collects the values of a source in an array that grows with them.
     */
    private static final class DoubleValues implements ElementSink {

        /**
         * Number of values of each element.
         */
        private final int components;

        /**
         * Values.
         */
        private double[] values = new double[INITIAL_CAPACITY];

        /**
         * Number of values received.
         */
        private int size;

        /**
         * Constructor.
         *
         * @param components number of values of each element.
         */
        DoubleValues(final int components) {
            this.components = components;
        }

        @Override
        public void accept(final float[] source, final int base) {
            final var needed = size + components;
            if (needed > values.length) {
                values = Arrays.copyOf(values,
                        (int) Math.min(MAX_ARRAY_LENGTH, Math.max(needed, 2L * values.length)));
            }
            for (var i = 0; i < components; i++) {
                values[size++] = source[base + i];
            }
        }
    }
}
