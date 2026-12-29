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
import com.irurueta.geometry.io.internal.core.XmlReaders;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mockito;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link COLLADAXml}.
 */
class COLLADAXmlTest {

    /**
     * Name of the root element of the documents.
     */
    private static final String ROOT = "root";

    /**
     * Number of values of a long list of numbers, which does not fit in the text buffer.
     */
    private static final int MANY_NUMBERS = 10_000;

    /**
     * Number of values of a short list of numbers.
     */
    private static final int THREE = 3;

    /**
     * Default value of an attribute.
     */
    private static final int DEFAULT_VALUE = 7;

    /**
     * Verifies that children are visited, skipping what they contain.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void nextChild_whenElementHasChildren_visitsEach() throws Exception {
        final var xml = reader("<root><a><b/><c>text</c></a><d/></root>");
        final var parser = new COLLADAXml(xml);

        assertTrue(parser.nextChild());
        assertEquals("a", xml.getLocalName());
        parser.skip();
        assertTrue(parser.nextChild());
        assertEquals("d", xml.getLocalName());
        parser.skip();
        assertFalse(parser.nextChild());
    }

    /**
     * Verifies that there is no child once the document has ended.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void nextChild_whenDocumentHasEnded_returnsFalse() throws Exception {
        final var parser = new COLLADAXml(reader("<root/>"));
        parser.skip();

        assertFalse(parser.nextChild());
    }

    /**
     * Verifies which events have text.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void isText_whenEventIsTextual_returnsTrue() throws Exception {
        assertTrue(COLLADAXml.isText(XMLStreamConstants.CHARACTERS));
        assertTrue(COLLADAXml.isText(XMLStreamConstants.CDATA));
        assertTrue(COLLADAXml.isText(XMLStreamConstants.SPACE));
        assertFalse(COLLADAXml.isText(XMLStreamConstants.COMMENT));
    }

    /**
     * Verifies that the text of an element is read without that of its children.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void readString_whenElementHasChildren_skipsThem() throws Exception {
        final var parser = new COLLADAXml(reader("<root>ab<c>x</c><![CDATA[cd]]></root>"));

        assertEquals("abcd", parser.readString());
    }

    /**
     * Verifies that a text that is too long is rejected.
     *
     * @throws Exception if the document cannot be opened.
     */
    @Test
    void readString_whenTextIsTooLong_throwsGeometryDataException() throws Exception {
        final var parser = new COLLADAXml(reader("<root>" + "a".repeat(COLLADAXml.MAX_STRING_LENGTH + 1)
                + "</root>"));

        assertThrows(GeometryDataException.class, parser::readString);
    }

    /**
     * Verifies that a long text of numbers is given to the tokenizer, skipping children.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void readText_whenTextIsLong_givesAllNumbers() throws Exception {
        final var parser = new COLLADAXml(reader("<root><a>9</a>" + "1 ".repeat(MANY_NUMBERS) + "</root>"));
        final var sink = Mockito.mock(NumberTokenizer.Sink.class);

        parser.readText(new NumberTokenizer(sink, false));

        Mockito.verify(sink, Mockito.times(MANY_NUMBERS)).onLong(1L);
        Mockito.verifyNoMoreInteractions(sink);
    }

    /**
     * Verifies that integers and decimals are read.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void readNumbers_whenCountIsInRange_returnsValues() throws Exception {
        final var parser = new COLLADAXml(reader("<root>1 2.5 3</root>"));

        assertArrayEquals(new double[]{1.0, 2.5, 3.0}, parser.readNumbers(1, THREE + 1), 0.0);
    }

    /**
     * Verifies that too few, too many or malformed numbers are rejected.
     *
     * @param text content of the element.
     * @throws Exception if the document cannot be opened.
     */
    @ParameterizedTest
    @ValueSource(strings = {"1 2", "1 2 3 4", "1 x 3"})
    void readNumbers_whenNumbersAreWrong_throwsGeometryDataException(final String text) throws Exception {
        final var parser = new COLLADAXml(reader("<root>" + text + "</root>"));

        assertThrows(GeometryDataException.class, () -> parser.readNumbers(THREE, THREE));
    }

    /**
     * Verifies that an integer attribute is read, with a default value if it is absent.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void intAttribute_whenAttributeIsPresentOrAbsent_returnsValueOrDefault() throws Exception {
        final var parser = new COLLADAXml(reader("<root a=\" 3 \"/>"));

        assertEquals(THREE, parser.intAttribute("a", DEFAULT_VALUE));
        assertEquals(DEFAULT_VALUE, parser.intAttribute("b", DEFAULT_VALUE));
    }

    /**
     * Verifies that an attribute that is not a non-negative integer is rejected.
     *
     * @param value value of the attribute.
     * @throws Exception if the document cannot be opened.
     */
    @ParameterizedTest
    @ValueSource(strings = {"-1", "x", "1.5"})
    void intAttribute_whenValueIsWrong_throwsGeometryDataException(final String value) throws Exception {
        final var parser = new COLLADAXml(reader("<root a=\"" + value + "\"/>"));

        assertThrows(GeometryDataException.class, () -> parser.intAttribute("a", DEFAULT_VALUE));
    }

    /**
     * Verifies that the identifier of a reference has no hash.
     *
     * @throws Exception if the reference is wrong.
     */
    @Test
    void reference_whenUrlIsFragment_returnsIdentifier() throws Exception {
        assertEquals("id", COLLADAXml.reference(" #id "));
    }

    /**
     * Verifies that there is no reference without a URL.
     *
     * @param url URL.
     * @throws Exception if the reference is wrong.
     */
    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", " "})
    void reference_whenThereIsNoUrl_returnsNull(final String url) throws Exception {
        assertNull(COLLADAXml.reference(url));
    }

    /**
     * Verifies that a reference to another document is rejected.
     */
    @Test
    void reference_whenUrlIsExternal_throwsGeometryDataException() {
        assertThrows(GeometryDataException.class, () -> COLLADAXml.reference("other.dae#id"));
    }

    /**
     * Verifies that finite numbers are parsed.
     *
     * @param text     text.
     * @param expected value.
     * @throws Exception if the text is wrong.
     */
    @ParameterizedTest
    @CsvSource({"' 1.5 ', 1.5", "-2e1, -20"})
    void parseDouble_whenTextIsFinite_returnsValue(final String text, final double expected) throws Exception {
        assertEquals(expected, COLLADAXml.parseDouble(text), 0.0);
    }

    /**
     * Verifies that a text that is not a finite number is rejected.
     *
     * @param text text.
     */
    @ParameterizedTest
    @ValueSource(strings = {"x", "NaN", "Infinity"})
    void parseDouble_whenTextIsNotFinite_throwsGeometryDataException(final String text) {
        assertThrows(GeometryDataException.class, () -> COLLADAXml.parseDouble(text));
    }

    /**
     * Creates a reader positioned at the start of the root element of a document.
     *
     * @param document document whose root is {@code root}.
     * @return reader.
     * @throws IOException           if the document cannot be opened.
     * @throws XMLStreamException    if the XML is not valid.
     * @throws GeometryDataException if the document is rejected.
     */
    private static XMLStreamReader reader(final String document)
            throws IOException, XMLStreamException, GeometryDataException {
        final var xml = XmlReaders.newReader(new ByteArrayInputStream(document.getBytes(StandardCharsets.UTF_8)));
        while (xml.next() != XMLStreamConstants.START_ELEMENT || !ROOT.equals(xml.getLocalName())) {
            // move to the root
        }
        return xml;
    }
}
