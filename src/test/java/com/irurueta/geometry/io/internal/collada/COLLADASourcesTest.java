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
import com.irurueta.geometry.io.internal.core.XmlReaders;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link COLLADASources}.
 */
class COLLADASourcesTest {

    /**
     * Identifier of the sources of the tests.
     */
    private static final String ID = "src";

    /**
     * Number of values of a long array, larger than a window and than the initial capacity.
     */
    private static final int MANY_VALUES = 40_000;

    /**
     * A count of an accessor far larger than any array of the tests.
     */
    private static final int FALSE_COUNT = 2_000_000_000;

    /**
     * Number of components of the elements of the accessors of 2 values.
     */
    private static final int TWO = 2;

    /**
     * Stride of the elements of the accessor with offset.
     */
    private static final int THREE = 3;

    /**
     * A value that is not an integer.
     */
    private static final double DECIMAL = 1.5;

    /**
     * Tolerance of the values.
     */
    private static final double TOLERANCE = 0.0;

    /**
     * An accessor with offset and stride reads the values of each element.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void readDoubles_whenOffsetAndStride_returnsElements() throws Exception {
        try (final var source = controllerSource("<float_array id=\"array\">9 1 2 9 3 4 9</float_array>"
                + accessor(TWO, 1, THREE, TWO))) {
            assertArrayEquals(new double[]{1, 2, 3, 4}, COLLADASources.readDoubles(source, TWO), TOLERANCE);
            assertEquals(ID, source.id());
            assertEquals("array", source.arrayId());
            assertNotNull(source.staging());
            assertEquals(2, source.count());
            assertEquals(1, source.offset());
            assertEquals(THREE, source.stride());
            assertEquals(TWO, source.components());
        }
    }

    /**
     * Values that do not fit in a window nor in the initial array are all read, and closing deletes the file.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void readDoubles_whenManyValues_readsAllAndCloseDeletesFile() throws Exception {
        final var text = new StringBuilder("<float_array>");
        for (var i = 0; i < MANY_VALUES; i++) {
            text.append(i).append(' ');
        }
        final var source = controllerSource(text + "</float_array>" + accessor(MANY_VALUES, 0, 1, 1));
        final var path = source.staging().getPath();

        final var values = COLLADASources.readDoubles(source, 1);
        source.close();

        assertEquals(MANY_VALUES, values.length);
        assertEquals(MANY_VALUES - 1, values[MANY_VALUES - 1], TOLERANCE);
        assertFalse(Files.exists(path));
    }

    /**
     * An accessor that reads past the end of its array is rejected, whatever its count says.
     *
     * @param count count of the accessor.
     * @throws Exception if the test fails.
     */
    @ParameterizedTest
    @ValueSource(ints = {THREE, FALSE_COUNT})
    void readDoubles_whenAccessorExceedsArray_throwsGeometryDataException(final int count) throws Exception {
        try (final var source = controllerSource("<float_array>1 2 3 4</float_array>"
                + accessor(count, 0, TWO, TWO))) {
            assertThrows(GeometryDataException.class, () -> COLLADASources.readDoubles(source, TWO));
        }
    }

    /**
     * A count whose values do not fit in an array is rejected without reading.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void readDoubles_whenTooManyValues_throwsGeometryDataException() throws Exception {
        try (final var source = controllerSource("<float_array>1</float_array>" + accessor(FALSE_COUNT, 0, 1, 1))) {
            assertThrows(GeometryDataException.class, () -> COLLADASources.readDoubles(source, TWO));
        }
    }

    /**
     * A source of names has no numbers.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void readDoubles_whenArrayOfNames_throwsGeometryDataException() throws Exception {
        try (final var source = controllerSource("<Name_array>a b</Name_array>" + accessor(2, 0, 1, 1))) {
            assertThrows(GeometryDataException.class, () -> COLLADASources.readDoubles(source, 1));
        }
    }

    /**
     * The accessor of a source of names applies its offset and stride.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void names_whenOffsetAndStride_returnsElements() throws Exception {
        try (final var source = controllerSource("<Name_array>x a x b</Name_array>" + accessor(2, 1, TWO, 1))) {
            assertEquals(List.of("a", "b"), COLLADASources.names(source));
            assertFalse(source.idReferences());
            assertNull(source.staging());
        }
    }

    /**
     * The names of an {@code IDREF_array} are identifiers.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void names_whenArrayOfIdentifiers_marksThemAsReferences() throws Exception {
        try (final var source = controllerSource("<IDREF_array>a b</IDREF_array>" + accessor(2, 0, 1, 1))) {
            assertEquals(List.of("a", "b"), COLLADASources.names(source));
            assertTrue(source.idReferences());
        }
    }

    /**
     * An accessor that reads past the end of the names is rejected, whatever its count says.
     *
     * @param count count of the accessor.
     * @throws Exception if the test fails.
     */
    @ParameterizedTest
    @ValueSource(ints = {THREE, FALSE_COUNT})
    void names_whenAccessorExceedsArray_throwsGeometryDataException(final int count) throws Exception {
        try (final var source = controllerSource("<Name_array count=\"" + count + "\">a b</Name_array>"
                + accessor(count, 0, 1, 1))) {
            assertThrows(GeometryDataException.class, () -> COLLADASources.names(source));
        }
    }

    /**
     * A source of numbers has no names.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void names_whenArrayOfNumbers_throwsGeometryDataException() throws Exception {
        try (final var source = controllerSource("<float_array>1 2</float_array>" + accessor(2, 0, 1, 1))) {
            assertThrows(GeometryDataException.class, () -> COLLADASources.names(source));
        }
    }

    /**
     * A source of a mesh skips its arrays of names.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void readSource_whenArrayOfNames_skipsIt() throws Exception {
        final var xml = open("<source><Name_array>a b</Name_array><IDREF_array>c</IDREF_array></source>");
        try (final var source = new COLLADASources.SourceData(null)) {
            sources(xml).readSource(source);

            assertThrows(GeometryDataException.class, () -> COLLADASources.names(source));
            assertNull(source.id());
        }
    }

    /**
     * An accessor with a stride of zero is rejected.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void readSource_whenStrideIsZero_throwsGeometryDataException() throws Exception {
        final var xml = open("<source>" + accessor(1, 0, 0, 1) + "</source>");
        final var sources = sources(xml);
        try (final var source = new COLLADASources.SourceData(ID)) {
            assertThrows(GeometryDataException.class, () -> sources.readSource(source));
        }
    }

    /**
     * Names split between text events, by a comment, a CDATA section or a child element, are joined or kept apart.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void readNames_whenNamesAreSplitBetweenTextEvents_joinsThem() throws Exception {
        final var xml = open("<Name_array> fir<!-- c -->st sec<![CDATA[ond th]]>ird<extra>x</extra>\n </Name_array>");
        final var result = new ArrayList<String>();

        sources(xml).readNames(result::add);

        assertEquals(List.of("first", "second", "third"), result);
    }

    /**
     * A name longer than the limit is rejected.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void readNames_whenNameIsTooLong_throwsGeometryDataException() throws Exception {
        final var xml = open("<Name_array>" + "a".repeat(COLLADAAnimationParser.MAX_NAME_LENGTH + 1)
                + "</Name_array>");
        final var sources = sources(xml);
        final var result = new ArrayList<String>();

        assertThrows(GeometryDataException.class, () -> sources.readNames(result::add));
    }

    /**
     * The attributes of an input are read.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void readInput_whenComplete_returnsInput() throws Exception {
        final var xml = open("<input semantic=\"JOINT\" source=\"#src\" offset=\"1\" set=\"2\"/>");

        assertEquals(new COLLADASources.Input("JOINT", ID, 1, 2), sources(xml).readInput());
    }

    /**
     * An input without semantic or source, or with too large an offset, is rejected.
     *
     * @param attributes attributes of the input.
     * @throws Exception if the test fails.
     */
    @ParameterizedTest
    @ValueSource(strings = {"source=\"#src\"", "semantic=\"JOINT\"",
            "semantic=\"JOINT\" source=\"#src\" offset=\"256\""})
    void readInput_whenNotValid_throwsGeometryDataException(final String attributes) throws Exception {
        final var sources = sources(open("<input " + attributes + "/>"));

        assertThrows(GeometryDataException.class, sources::readInput);
    }

    /**
     * An index sink passes non negative integers to its receiver.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void indexSink_whenValueIsValid_passesIt() throws Exception {
        final var result = new ArrayList<Integer>();
        final var sink = new COLLADASources.IndexSink(result::add);

        sink.onLong(Integer.MAX_VALUE);

        assertEquals(List.of(Integer.MAX_VALUE), result);
        assertThrows(GeometryDataException.class, () -> sink.onLong(-1));
        assertThrows(GeometryDataException.class, () -> sink.onDouble(DECIMAL));
    }

    /**
     * Writes a common technique with an accessor.
     *
     * @param count  count.
     * @param offset offset.
     * @param stride stride.
     * @param params number of params.
     * @return XML of the technique.
     */
    private static String accessor(final int count, final int offset, final int stride, final int params) {
        return "<technique_common><accessor count=\"" + count + "\" offset=\"" + offset + "\" stride=\"" + stride
                + "\">" + "<param type=\"float\"/>".repeat(params) + "</accessor></technique_common>";
    }

    /**
     * Opens a document at the start of its root element.
     *
     * @param document document.
     * @return reader.
     * @throws XMLStreamException if the document is not valid.
     */
    private static XMLStreamReader open(final String document) throws XMLStreamException {
        final var xml = XmlReaders.newReader(new ByteArrayInputStream(document.getBytes(StandardCharsets.UTF_8)));
        xml.nextTag();
        return xml;
    }

    /**
     * Creates the instance to test.
     *
     * @param xml reader.
     * @return instance.
     */
    private static COLLADASources sources(final XMLStreamReader xml) {
        return new COLLADASources(xml, new COLLADAXml(xml));
    }

    /**
     * Reads a source of a controller.
     *
     * @param content content of the source.
     * @return source, which the caller must close.
     * @throws XMLStreamException    if the XML is not valid.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the source is not valid.
     */
    private static COLLADASources.SourceData controllerSource(final String content)
            throws XMLStreamException, IOException, GeometryDataException {
        final var xml = open("<source id=\"" + ID + "\">" + content + "</source>");
        final var source = new COLLADASources.SourceData(ID);
        sources(xml).readControllerSource(source);
        return source;
    }
}
