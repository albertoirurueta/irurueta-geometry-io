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
package com.irurueta.geometry.io.internal.core;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Tests {@link XmlReaders}.
 */
class XmlReadersTest {

    /**
     * Temporary directory.
     */
    @TempDir
    File tempDir;

    /**
     * Checks that XML data is read.
     *
     * @throws XMLStreamException if the XML is not read.
     */
    @Test
    void newReader_whenXmlIsPlain_readsElements() throws XMLStreamException {
        final var reader = XmlReaders.newReader(stream("<?xml version=\"1.0\"?><a><b/></a>"));

        assertEquals(XMLStreamConstants.START_ELEMENT, reader.nextTag());
        assertEquals("a", reader.getLocalName());
        assertEquals(XMLStreamConstants.START_ELEMENT, reader.next());
        assertEquals("b", reader.getLocalName());
        reader.close();
    }

    /**
     * Checks that a DTD is an error when reading events.
     *
     * @throws XMLStreamException if the reader cannot be created.
     */
    @Test
    void newReader_whenDtd_nextThrowsXMLStreamException() throws XMLStreamException {
        final var reader = XmlReaders.newReader(stream("<!DOCTYPE a [<!ENTITY e \"x\">]><a>&e;</a>"));

        assertThrows(XMLStreamException.class, reader::next);
    }

    /**
     * Checks that a DTD is an error when skipping to the next tag.
     *
     * @throws XMLStreamException if the reader cannot be created.
     */
    @Test
    void newReader_whenDtd_nextTagThrowsXMLStreamException() throws XMLStreamException {
        final var reader = XmlReaders.newReader(stream("<!DOCTYPE a [<!ENTITY e \"x\">]><a>&e;</a>"));

        assertThrows(XMLStreamException.class, reader::nextTag);
    }

    /**
     * Checks that an external entity is never resolved.
     *
     * @throws XMLStreamException if the reader cannot be created.
     * @throws IOException        if the secret file cannot be written.
     */
    @Test
    void newReader_whenExternalEntity_throwsXMLStreamException() throws XMLStreamException, IOException {
        final var secret = new File(tempDir, "secret.txt");
        Files.writeString(secret.toPath(), "secret");
        final var xml = "<!DOCTYPE a [<!ENTITY e SYSTEM \"" + secret.toURI() + "\">]><a>&e;</a>";
        final var reader = XmlReaders.newReader(stream(xml));

        assertThrows(XMLStreamException.class, () -> {
            while (reader.hasNext()) {
                reader.next();
            }
        });
    }

    /**
     * Creates a stream with the UTF-8 bytes of a text.
     *
     * @param text text.
     * @return stream.
     */
    private static ByteArrayInputStream stream(final String text) {
        return new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8));
    }
}
