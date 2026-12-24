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
package com.irurueta.geometry.io.internal.threemf;

import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.internal.core.XmlReaders;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashSet;
import java.util.Set;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

/**
 * Cursor over one XML part of a 3MF package, used by {@link ThreeMFModelReader}. It walks the children of an element,
 * skips what is not understood and reads typed attributes. Every error is a {@link GeometryDataException} that names
 * the line and the part, including malformed XML.
 */
final class ThreeMFXml implements AutoCloseable {

    /**
     * Separator of the values of a list.
     */
    private static final String SPACES = "\\s+";

    /**
     * Message of a part that ends too soon.
     */
    private static final String UNEXPECTED_END = "Unexpected end of the part";

    /**
     * Separator of a message and its cause.
     */
    private static final String COLON = ": ";

    /**
     * Part of a message.
     */
    private static final String AT_LINE = " at line ";

    /**
     * Part of a message.
     */
    private static final String OF_PART = " of part ";

    /**
     * Part of a message.
     */
    private static final String ATTRIBUTE = "attribute '";

    /**
     * Reader of the XML.
     */
    private final XMLStreamReader xml;

    /**
     * Stream of the part.
     */
    private final InputStream input;

    /**
     * Name of the entry of the package.
     */
    private final String entryName;

    /**
     * Key of the part in the object keys.
     */
    private final String partKey;

    /**
     * Identifiers of the objects and resources found, which must be unique in a part.
     */
    private final Set<Integer> ids = new HashSet<>();

    /**
     * Constructor.
     *
     * @param xml       reader of the XML.
     * @param input     stream of the part, closed by {@link #close()}.
     * @param entryName name of the entry of the package.
     * @param partKey   key of the part in the object keys.
     */
    private ThreeMFXml(final XMLStreamReader xml, final InputStream input, final String entryName,
                       final String partKey) {
        this.xml = xml;
        this.input = input;
        this.entryName = entryName;
        this.partKey = partKey;
    }

    /**
     * Closes the reader and the stream of the part.
     */
    @Override
    public void close() {
        try {
            xml.close();
        } catch (final XMLStreamException ignored) {
            // best effort: the stream is closed afterwards anyway
        }
        closeQuietly(input);
    }

    /**
     * Opens a part.
     *
     * @param pkg       package.
     * @param entryName name of the entry of the part.
     * @param partKey   key of the part in the object keys.
     * @return cursor, before the root element.
     * @throws GeometryDataException if the part is missing or its XML is malformed (also a DTD).
     */
    static ThreeMFXml open(final ThreeMFPackage pkg, final String entryName, final String partKey)
            throws GeometryDataException {
        final var input = pkg.open(entryName);
        try {
            return new ThreeMFXml(XmlReaders.newReader(input), input, entryName, partKey);
        } catch (final XMLStreamException | RuntimeException e) {
            closeQuietly(input);
            throw new GeometryDataException("Malformed XML in part " + entryName + COLON + e.getMessage(), e);
        }
    }

    /**
     * Gets the name of the entry of the part.
     *
     * @return name of the entry of the package.
     */
    String getEntryName() {
        return entryName;
    }

    /**
     * Gets the key of the part in the object keys.
     *
     * @return key of the part.
     */
    String getPartKey() {
        return partKey;
    }

    /**
     * Moves to the root element.
     *
     * @throws GeometryDataException if the XML is malformed or has no element.
     */
    void nextRoot() throws GeometryDataException {
        while (true) {
            final var event = next();
            if (event == XMLStreamConstants.START_ELEMENT) {
                return;
            }
            if (event == XMLStreamConstants.END_DOCUMENT) {
                throw fail("The part has no elements");
            }
        }
    }

    /**
     * Moves to the next child of the current element, whose end is consumed when there are no more children. A child
     * must be consumed ({@link #skip()} or reading all its children) before calling again.
     *
     * @return true if the cursor is at the start of a child, false if the element ended.
     * @throws GeometryDataException if the XML is malformed.
     */
    boolean nextChild() throws GeometryDataException {
        while (true) {
            final var event = next();
            if (event == XMLStreamConstants.START_ELEMENT) {
                return true;
            }
            if (event == XMLStreamConstants.END_ELEMENT) {
                return false;
            }
            if (event == XMLStreamConstants.END_DOCUMENT) {
                throw fail(UNEXPECTED_END);
            }
        }
    }

    /**
     * Skips the current element with all its content.
     *
     * @throws GeometryDataException if the XML is malformed.
     */
    void skip() throws GeometryDataException {
        var depth = 1;
        while (depth > 0) {
            final var event = next();
            if (event == XMLStreamConstants.START_ELEMENT) {
                depth++;
            } else if (event == XMLStreamConstants.END_ELEMENT) {
                depth--;
            } else if (event == XMLStreamConstants.END_DOCUMENT) {
                throw fail(UNEXPECTED_END);
            }
        }
    }

    /**
     * Checks the name of the current element.
     *
     * @param namespace namespace URI.
     * @param name      local name.
     * @return true if the element has this namespace and name, whatever its prefix.
     */
    boolean is(final String namespace, final String name) {
        return name.equals(xml.getLocalName()) && namespace.equals(xml.getNamespaceURI());
    }

    /**
     * Gets the namespace bound to a prefix in the current element.
     *
     * @param prefix prefix.
     * @return namespace URI, or null if the prefix is not declared.
     */
    String namespaceOf(final String prefix) {
        return xml.getNamespaceURI(prefix);
    }

    /**
     * Registers an identifier of an object or resource.
     *
     * @param id identifier.
     * @throws GeometryDataException if the identifier was already used in the part.
     */
    void registerId(final int id) throws GeometryDataException {
        if (!ids.add(id)) {
            throw fail("Repeated identifier " + id);
        }
    }

    /**
     * Gets an attribute without namespace.
     *
     * @param name name of the attribute.
     * @return value, or null if it is missing.
     */
    String attribute(final String name) {
        return xml.getAttributeValue(null, name);
    }

    /**
     * Gets an attribute of a namespace.
     *
     * @param namespace namespace URI.
     * @param name      name of the attribute.
     * @return value, or null if it is missing.
     */
    String attribute(final String namespace, final String name) {
        return xml.getAttributeValue(namespace, name);
    }

    /**
     * Gets a mandatory attribute.
     *
     * @param name name of the attribute.
     * @return value.
     * @throws GeometryDataException if it is missing.
     */
    String required(final String name) throws GeometryDataException {
        final var value = attribute(name);
        if (value == null) {
            throw fail("Missing " + ATTRIBUTE + name + "' in element '" + xml.getLocalName() + "'");
        }
        return value;
    }

    /**
     * Gets a mandatory identifier, which is not negative.
     *
     * @param name name of the attribute.
     * @return value.
     * @throws GeometryDataException if it is missing, is not an integer or is negative.
     */
    int requiredId(final String name) throws GeometryDataException {
        final var value = parseInt(name, required(name));
        if (value < 0) {
            throw fail(ATTRIBUTE + name + "' must not be negative: " + value);
        }
        return value;
    }

    /**
     * Gets an optional integer.
     *
     * @param name         name of the attribute.
     * @param defaultValue value if it is missing.
     * @return value.
     * @throws GeometryDataException if it is not an integer.
     */
    int optionalInt(final String name, final int defaultValue) throws GeometryDataException {
        final var value = attribute(name);
        return value == null ? defaultValue : parseInt(name, value);
    }

    /**
     * Gets a mandatory list of integers separated by spaces.
     *
     * @param name name of the attribute.
     * @return values.
     * @throws GeometryDataException if it is missing or any value is not an integer.
     */
    int[] intList(final String name) throws GeometryDataException {
        final var text = required(name).strip();
        final var tokens = text.isEmpty() ? new String[0] : text.split(SPACES);
        final var result = new int[tokens.length];
        for (var i = 0; i < tokens.length; i++) {
            result[i] = parseInt(name, tokens[i]);
        }
        return result;
    }

    /**
     * Gets a mandatory finite number as a float.
     *
     * @param name name of the attribute.
     * @return value.
     * @throws GeometryDataException if it is missing, is not a number or is not finite as a float.
     */
    float requiredFloat(final String name) throws GeometryDataException {
        final var text = required(name).strip();
        final double value;
        try {
            value = Double.parseDouble(text);
        } catch (final NumberFormatException e) {
            throw fail(ATTRIBUTE + name + "' is not a number: " + text, e);
        }
        final var result = (float) value;
        if (!Double.isFinite(value) || !Float.isFinite(result)) {
            throw fail(ATTRIBUTE + name + "' is not finite: " + text);
        }
        return result;
    }

    /**
     * Gets the line of the cursor.
     *
     * @return line number, starting at 1.
     */
    int getLine() {
        return xml.getLocation().getLineNumber();
    }

    /**
     * Creates an exception with the line and the part.
     *
     * @param message description of the problem.
     * @return exception to be thrown.
     */
    GeometryDataException fail(final String message) {
        return new GeometryDataException(message + AT_LINE + getLine() + OF_PART + entryName);
    }

    /**
     * Creates an exception with the line and the part.
     *
     * @param message description of the problem.
     * @param cause   cause.
     * @return exception to be thrown.
     */
    GeometryDataException fail(final String message, final Throwable cause) {
        return new GeometryDataException(message + AT_LINE + getLine() + OF_PART + entryName, cause);
    }

    /**
     * Reads the next event.
     *
     * @return event.
     * @throws GeometryDataException if the XML is malformed.
     */
    private int next() throws GeometryDataException {
        try {
            return xml.next();
        } catch (final XMLStreamException e) {
            final var location = e.getLocation();
            final var line = location != null ? location.getLineNumber() : getLine();
            throw new GeometryDataException("Malformed XML" + AT_LINE + line + OF_PART + entryName + COLON
                    + e.getMessage(),
                    e);
        }
    }

    /**
     * Parses an integer.
     *
     * @param name  name of the attribute, for the message.
     * @param value text.
     * @return value.
     * @throws GeometryDataException if it is not an integer.
     */
    private int parseInt(final String name, final String value) throws GeometryDataException {
        try {
            return Integer.parseInt(value.strip());
        } catch (final NumberFormatException e) {
            throw fail(ATTRIBUTE + name + "' is not an integer: " + value, e);
        }
    }

    /**
     * Closes a stream ignoring errors.
     *
     * @param stream stream to be closed.
     */
    private static void closeQuietly(final InputStream stream) {
        try {
            stream.close();
        } catch (final IOException ignored) {
            // best effort: nothing else can be done with it
        }
    }
}
