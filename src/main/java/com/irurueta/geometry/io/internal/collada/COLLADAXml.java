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
import com.irurueta.geometry.io.internal.core.NumberTokenizer;
import java.util.Arrays;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

/**
 * Helpers to read the elements of a COLLADA document with StAX.
 * <p>
 * The methods that read the current element expect the reader at its start tag, or within it, and leave it at its end
 * tag. Instances of this class are not thread safe.
 */
final class COLLADAXml {

    /**
     * Maximum length of a text that is held in memory, such as a name or an identifier.
     */
    static final int MAX_STRING_LENGTH = 1_048_576;

    /**
     * Size of the buffer of text.
     */
    private static final int TEXT_BUFFER_LENGTH = 8192;

    /**
     * Buffer of text.
     */
    private final char[] textBuffer = new char[TEXT_BUFFER_LENGTH];

    /**
     * Reader of the document.
     */
    private final XMLStreamReader xml;

    /**
     * Constructor.
     *
     * @param xml reader of the document.
     */
    COLLADAXml(final XMLStreamReader xml) {
        this.xml = xml;
    }

    /**
     * Checks whether an event has text.
     *
     * @param event event.
     * @return true if it is characters, CDATA or white space.
     */
    static boolean isText(final int event) {
        return event == XMLStreamConstants.CHARACTERS || event == XMLStreamConstants.CDATA
                || event == XMLStreamConstants.SPACE;
    }

    /**
     * Gets the identifier of a reference to an element of the document.
     *
     * @param url value such as {@code #id}, or null.
     * @return identifier without {@code #}, or null if there is no reference.
     * @throws GeometryDataException if the reference is to another document.
     */
    static String reference(final String url) throws GeometryDataException {
        if (url == null || url.isBlank()) {
            return null;
        }
        final var trimmed = url.trim();
        if (trimmed.charAt(0) != '#') {
            throw new GeometryDataException("References to other documents are not supported: " + trimmed);
        }
        return trimmed.substring(1);
    }

    /**
     * Parses a number.
     *
     * @param text text.
     * @return value.
     * @throws GeometryDataException if it is not a finite number.
     */
    static double parseDouble(final String text) throws GeometryDataException {
        try {
            final var value = Double.parseDouble(text.trim());
            if (Double.isFinite(value)) {
                return value;
            }
        } catch (final NumberFormatException ignored) {
            // reported below
        }
        throw new GeometryDataException("Invalid number: " + text);
    }

    /**
     * Moves to the next child element of the current element.
     *
     * @return true if the reader is at the start of a child, false if it is at the end of the current element.
     * @throws XMLStreamException if the XML is not valid.
     */
    boolean nextChild() throws XMLStreamException {
        while (xml.hasNext()) {
            final var event = xml.next();
            if (event == XMLStreamConstants.START_ELEMENT) {
                return true;
            }
            if (event == XMLStreamConstants.END_ELEMENT) {
                return false;
            }
        }
        return false;
    }

    /**
     * Skips the current element, up to its end.
     *
     * @throws XMLStreamException if the XML is not valid.
     */
    void skip() throws XMLStreamException {
        var depth = 1;
        while (depth > 0 && xml.hasNext()) {
            final var event = xml.next();
            if (event == XMLStreamConstants.START_ELEMENT) {
                depth++;
            } else if (event == XMLStreamConstants.END_ELEMENT) {
                depth--;
            }
        }
    }

    /**
     * Feeds the text of the current element to a tokenizer, up to its end. Child elements are skipped.
     *
     * @param tokenizer tokenizer.
     * @throws XMLStreamException    if the XML is not valid.
     * @throws GeometryDataException if a number is malformed.
     */
    void readText(final NumberTokenizer tokenizer) throws XMLStreamException, GeometryDataException {
        while (xml.hasNext()) {
            final var event = xml.next();
            if (event == XMLStreamConstants.END_ELEMENT) {
                break;
            }
            if (event == XMLStreamConstants.START_ELEMENT) {
                skip();
            } else if (isText(event)) {
                final var length = xml.getTextLength();
                var start = 0;
                while (start < length) {
                    final var n = xml.getTextCharacters(start, textBuffer, 0, Math.min(TEXT_BUFFER_LENGTH,
                            length - start));
                    tokenizer.accept(textBuffer, 0, n);
                    start += n;
                }
            }
        }
        tokenizer.end();
    }

    /**
     * Appends the text of the current event to a builder.
     *
     * @param builder builder.
     * @throws GeometryDataException if the text becomes too long.
     */
    void appendText(final StringBuilder builder) throws GeometryDataException {
        if (builder.length() + xml.getTextLength() > MAX_STRING_LENGTH) {
            throw new GeometryDataException("A text is longer than " + MAX_STRING_LENGTH + " characters");
        }
        builder.append(xml.getText());
    }

    /**
     * Reads the text of the current element, up to its end. Child elements are skipped.
     *
     * @return text.
     * @throws XMLStreamException    if the XML is not valid.
     * @throws GeometryDataException if the text is too long.
     */
    String readString() throws XMLStreamException, GeometryDataException {
        final var result = new StringBuilder();
        while (xml.hasNext()) {
            final var event = xml.next();
            if (event == XMLStreamConstants.END_ELEMENT) {
                break;
            }
            if (event == XMLStreamConstants.START_ELEMENT) {
                skip();
            } else if (isText(event)) {
                appendText(result);
            }
        }
        return result.toString();
    }

    /**
     * Reads the numbers of the current element, up to its end.
     *
     * @param min minimum number of values.
     * @param max maximum number of values.
     * @return the values.
     * @throws XMLStreamException    if the XML is not valid.
     * @throws GeometryDataException if there are too few or too many values, or they are malformed.
     */
    double[] readNumbers(final int min, final int max) throws XMLStreamException, GeometryDataException {
        final var sink = new NumbersSink(max);
        readText(new NumberTokenizer(sink, false));
        if (sink.count < min) {
            throw new GeometryDataException("Expected " + min + " numbers in <" + xml.getLocalName() + "> but found "
                    + sink.count);
        }
        return Arrays.copyOf(sink.values, sink.count);
    }

    /**
     * Reads an integer attribute of the current element.
     *
     * @param name         name of the attribute.
     * @param defaultValue value if there is no attribute.
     * @return value.
     * @throws GeometryDataException if the value is not a non-negative integer.
     */
    int intAttribute(final String name, final int defaultValue) throws GeometryDataException {
        final var value = xml.getAttributeValue(null, name);
        if (value == null) {
            return defaultValue;
        }
        try {
            final var result = Integer.parseInt(value.trim());
            if (result >= 0) {
                return result;
            }
        } catch (final NumberFormatException ignored) {
            // reported below
        }
        throw new GeometryDataException("Invalid " + name + ": " + value);
    }

    /**
     * Collects the numbers of a small element.
     */
    static final class NumbersSink implements NumberTokenizer.Sink {

        /**
         * Values.
         */
        private final double[] values;

        /**
         * Number of values received.
         */
        private int count;

        /**
         * Constructor.
         *
         * @param capacity maximum number of values.
         */
        NumbersSink(final int capacity) {
            values = new double[capacity];
        }

        @Override
        public void onLong(final long value) throws GeometryDataException {
            add(value);
        }

        @Override
        public void onDouble(final double value) throws GeometryDataException {
            add(value);
        }

        /**
         * Adds a value.
         *
         * @param value value.
         * @throws GeometryDataException if there are too many values.
         */
        private void add(final double value) throws GeometryDataException {
            if (count == values.length) {
                throw new GeometryDataException("Too many numbers: at most " + values.length + " are expected");
            }
            values[count++] = value;
        }
    }
}
