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

import java.io.InputStream;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import javax.xml.stream.util.StreamReaderDelegate;

/**
 * Factory of hardened XML readers, shared by the formats that hold XML (3MF and E57).
 * The readers reject DTDs and never resolve external entities.
 */
public final class XmlReaders {

    /**
     * Name of the XML stream property that disables external entities in the JDK.
     */
    private static final String ACCESS_EXTERNAL_DTD = "javax.xml.accessExternalDTD";

    /**
     * Name of the XML stream property that disables external schemas in the JDK.
     */
    private static final String ACCESS_EXTERNAL_SCHEMA = "javax.xml.accessExternalSchema";

    /**
     * Constructor.
     */
    private XmlReaders() {
    }

    /**
     * Creates an XML reader that rejects DTDs and never resolves external entities.
     *
     * @param in stream with the XML data.
     * @return XML reader, positioned before the first event.
     * @throws XMLStreamException if the reader cannot be created. Reading a DTD later throws it too.
     */
    public static XMLStreamReader newReader(final InputStream in) throws XMLStreamException {
        final var factory = XMLInputFactory.newFactory();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, true);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        factory.setProperty(XMLInputFactory.IS_REPLACING_ENTITY_REFERENCES, false);
        setIfSupported(factory, ACCESS_EXTERNAL_DTD);
        setIfSupported(factory, ACCESS_EXTERNAL_SCHEMA);
        return new NoDtdReader(factory.createXMLStreamReader(in));
    }

    /**
     * Sets a property of the factory when the implementation supports it.
     *
     * @param factory factory to configure.
     * @param name    name of the property, set to an empty string (no access).
     */
    private static void setIfSupported(final XMLInputFactory factory, final String name) {
        if (factory.isPropertySupported(name)) {
            factory.setProperty(name, "");
        }
    }

    /**
     * XML reader that fails when it finds a DTD.
     */
    private static final class NoDtdReader extends StreamReaderDelegate {

        /**
         * Constructor.
         *
         * @param reader reader to wrap.
         */
        NoDtdReader(final XMLStreamReader reader) {
            super(reader);
        }

        /**
         * Gets the next event.
         *
         * @return next event.
         * @throws XMLStreamException if there is a DTD or the data is malformed.
         */
        @Override
        public int next() throws XMLStreamException {
            return check(super.next());
        }

        /**
         * Gets the next start or end element, skipping whitespace, comments and instructions.
         *
         * @return next event.
         * @throws XMLStreamException if there is a DTD or the data is malformed.
         */
        @Override
        public int nextTag() throws XMLStreamException {
            return check(super.nextTag());
        }

        /**
         * Fails if the event is a DTD.
         *
         * @param event event.
         * @return the event.
         * @throws XMLStreamException if the event is a DTD.
         */
        private static int check(final int event) throws XMLStreamException {
            if (event == DTD) {
                throw new XMLStreamException("DTDs are not allowed in XML files");
            }
            return event;
        }
    }
}
