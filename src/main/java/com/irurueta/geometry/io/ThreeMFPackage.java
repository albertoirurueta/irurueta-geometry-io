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
package com.irurueta.geometry.io;

import java.io.Closeable;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import javax.xml.stream.util.StreamReaderDelegate;

/**
 * Open 3MF package (an OPC container, which is a ZIP file).
 * It is backed by a {@link ZipFile}, so entries are never loaded into memory: they are streamed on demand, which
 * allows very large packages. Parts are found by name, either absolute (starting with "/") or relative to the part
 * that refers to them, ignoring case and decoding percent escapes.
 */
final class ThreeMFPackage implements Closeable {

    /**
     * Signature of ZIP files with entries.
     */
    private static final byte[] SIGNATURE_LOCAL = {'P', 'K', 3, 4};

    /**
     * Signature of empty ZIP files.
     */
    private static final byte[] SIGNATURE_EMPTY = {'P', 'K', 5, 6};

    /**
     * Length of the ZIP signature.
     */
    private static final int SIGNATURE_LENGTH = 4;

    /**
     * Separator of the segments of a part name.
     */
    private static final char SEPARATOR = '/';

    /**
     * Separator of the segments of a part name, as text.
     */
    private static final String SEPARATOR_TEXT = "/";

    /**
     * Segment that refers to the current folder.
     */
    private static final String CURRENT = ".";

    /**
     * Segment that refers to the parent folder.
     */
    private static final String PARENT = "..";

    /**
     * Name of the XML stream property that disables external entities in the JDK.
     */
    private static final String ACCESS_EXTERNAL_DTD = "javax.xml.accessExternalDTD";

    /**
     * Name of the XML stream property that disables external schemas in the JDK.
     */
    private static final String ACCESS_EXTERNAL_SCHEMA = "javax.xml.accessExternalSchema";

    /**
     * Underlying ZIP file.
     */
    private final ZipFile zip;

    /**
     * Name of the file, used in messages.
     */
    private final String fileName;

    /**
     * Name of the ZIP entry of the model, once found.
     */
    private String modelEntryName;

    /**
     * Entries by their name in lower case, or null until a name is not found as it is written. It avoids going through
     * all the entries for each reference to a part.
     */
    private Map<String, ZipEntry> entriesIgnoringCase;

    /**
     * Constructor.
     *
     * @param file file of the package.
     * @throws LoaderException if the file is missing, is not a ZIP file or is corrupted.
     */
    ThreeMFPackage(final File file) throws LoaderException {
        fileName = file.getName();
        try {
            zip = new ZipFile(file);
        } catch (final IOException e) {
            throw new LoaderException("Cannot open the 3MF package " + fileName, e);
        }
    }

    /**
     * Gets the name of the ZIP entry of the 3D model, found through the root relationships.
     *
     * @return name of the ZIP entry of the model.
     * @throws LoaderException if the relationships are missing or have no model, or if the model is missing.
     */
    String getModelEntryName() throws LoaderException {
        if (modelEntryName == null) {
            modelEntryName = findModelEntryName();
        }
        return modelEntryName;
    }

    /**
     * Indicates whether a part exists.
     *
     * @param entryName name of the ZIP entry, as returned by {@link #resolve(String, String)}.
     * @return true if the part exists, false otherwise.
     */
    boolean hasPart(final String entryName) {
        return find(entryName) != null;
    }

    /**
     * Resolves the name of the ZIP entry of a part referred to by another one.
     * A target starting with "/" is absolute and any other one is relative to the folder of the referring part.
     * Segments "." and ".." are normalised. Packages store the names of the entries with their percent escapes, so the
     * name is first searched as it is written, and only decoded if there is no such entry.
     *
     * @param referringEntryName name of the ZIP entry of the part that refers to the target, or null if the
     *                           target is absolute.
     * @param target             target as written in the file.
     * @return name of the ZIP entry, without leading "/".
     */
    String resolve(final String referringEntryName, final String target) {
        final var written = normalize(referringEntryName, target);
        return hasPart(written) ? written : normalize(referringEntryName, decode(target));
    }

    /**
     * Gets the uncompressed size of a part.
     *
     * @param entryName name of the ZIP entry.
     * @return size in bytes, or -1 if it is unknown.
     * @throws LoaderException if the part is missing.
     */
    long getSize(final String entryName) throws LoaderException {
        return require(entryName).getSize();
    }

    /**
     * Opens a part. The caller must close the returned stream.
     *
     * @param entryName name of the ZIP entry.
     * @return stream of the uncompressed data of the part.
     * @throws LoaderException if the part is missing or cannot be read.
     */
    InputStream open(final String entryName) throws LoaderException {
        final var entry = require(entryName);
        try {
            return zip.getInputStream(entry);
        } catch (final IOException e) {
            throw new LoaderException("Cannot read the part " + entryName + " of " + fileName, e);
        }
    }

    /**
     * Closes the package.
     *
     * @throws IOException if the file cannot be closed.
     */
    @Override
    public void close() throws IOException {
        zip.close();
    }

    /**
     * Creates an XML reader that rejects DTDs and never resolves external entities.
     *
     * @param in stream with the XML data.
     * @return XML reader, positioned before the first event.
     * @throws XMLStreamException if the reader cannot be created. Reading a DTD later throws it too.
     */
    static XMLStreamReader newXmlReader(final InputStream in) throws XMLStreamException {
        final var factory = XMLInputFactory.newFactory();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, true);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        factory.setProperty(XMLInputFactory.IS_REPLACING_ENTITY_REFERENCES, false);
        setIfSupported(factory, ACCESS_EXTERNAL_DTD);
        setIfSupported(factory, ACCESS_EXTERNAL_SCHEMA);
        return new NoDtdReader(factory.createXMLStreamReader(in));
    }

    /**
     * Indicates whether a file is a 3MF package: a ZIP file whose root relationships have a 3D model.
     * It never throws: any other kind of file just returns false.
     *
     * @param file file to check.
     * @return true if the file looks like a 3MF package, false otherwise.
     */
    static boolean isThreeMF(final File file) {
        if (file == null || !hasZipSignature(file)) {
            return false;
        }
        try (var pkg = new ThreeMFPackage(file)) {
            pkg.getModelEntryName();
            return true;
        } catch (final IOException | LoaderException | RuntimeException e) {
            return false;
        }
    }

    /**
     * Finds the name of the ZIP entry of the model.
     *
     * @return name of the entry.
     * @throws LoaderException if it cannot be found.
     */
    private String findModelEntryName() throws LoaderException {
        final var rels = require(ThreeMFFormat.ENTRY_ROOT_RELS);
        try (var in = zip.getInputStream(rels)) {
            final var reader = newXmlReader(in);
            try {
                while (reader.hasNext()) {
                    if (reader.next() == XMLStreamConstants.START_ELEMENT
                            && ThreeMFFormat.ELEMENT_RELATIONSHIP.equals(reader.getLocalName())
                            && ThreeMFFormat.REL_TYPE_MODEL.equals(
                            reader.getAttributeValue(null, ThreeMFFormat.ATTR_TYPE_RELS))) {
                        final var target = reader.getAttributeValue(null, ThreeMFFormat.ATTR_TARGET);
                        if (target != null) {
                            final var name = resolve(null, target);
                            final var entry = find(name);
                            if (entry == null) {
                                throw new LoaderException("The model part " + name + " is missing in " + fileName);
                            }
                            return entry.getName();
                        }
                    }
                }
            } finally {
                reader.close();
            }
        } catch (final IOException | XMLStreamException e) {
            throw new LoaderException("Cannot read the relationships of " + fileName, e);
        }
        throw new LoaderException("No 3D model relationship found in " + fileName);
    }

    /**
     * Gets a part or fails if it is missing.
     *
     * @param entryName name of the ZIP entry.
     * @return entry.
     * @throws LoaderException if the part is missing.
     */
    private ZipEntry require(final String entryName) throws LoaderException {
        final var entry = find(entryName);
        if (entry == null) {
            throw new LoaderException("Missing part " + entryName + " in " + fileName);
        }
        return entry;
    }

    /**
     * Finds an entry by name, ignoring case. The exact name is tried first and the entries are only scanned
     * when it is not found.
     *
     * @param entryName name of the ZIP entry.
     * @return entry or null if there is none.
     */
    private ZipEntry find(final String entryName) {
        final var exact = zip.getEntry(entryName);
        if (exact != null) {
            return exact;
        }
        if (entriesIgnoringCase == null) {
            entriesIgnoringCase = new HashMap<>();
            final var entries = zip.entries();
            while (entries.hasMoreElements()) {
                final var entry = entries.nextElement();
                entriesIgnoringCase.putIfAbsent(entry.getName().toLowerCase(Locale.ROOT), entry);
            }
        }
        return entriesIgnoringCase.get(entryName.toLowerCase(Locale.ROOT));
    }

    /**
     * Joins a target with the folder of the part that refers to it, and normalises its segments.
     *
     * @param referringEntryName name of the ZIP entry of the part that refers to the target, or null if the
     *                           target is absolute.
     * @param target             target, already decoded if needed.
     * @return name of the ZIP entry, without leading "/".
     */
    private static String normalize(final String referringEntryName, final String target) {
        final String joined;
        if (target.startsWith(SEPARATOR_TEXT) || referringEntryName == null) {
            joined = target;
        } else {
            final var slash = referringEntryName.lastIndexOf(SEPARATOR);
            joined = referringEntryName.substring(0, slash + 1) + target;
        }

        final var segments = new ArrayDeque<String>();
        for (final var segment : joined.split(SEPARATOR_TEXT)) {
            if (segment.isEmpty() || CURRENT.equals(segment)) {
                continue;
            }
            if (PARENT.equals(segment)) {
                if (!segments.isEmpty()) {
                    segments.removeLast();
                }
            } else {
                segments.addLast(segment);
            }
        }
        return String.join(SEPARATOR_TEXT, segments);
    }

    /**
     * Decodes the percent escapes of a target. A malformed target is returned as is.
     *
     * @param target target as written in the file.
     * @return decoded target.
     */
    private static String decode(final String target) {
        try {
            final var path = new URI(target).getPath();
            return path != null ? path : target;
        } catch (final URISyntaxException e) {
            return target;
        }
    }

    /**
     * Checks the ZIP signature at the start of a file.
     *
     * @param file file to check.
     * @return true if the signature is a ZIP one.
     */
    private static boolean hasZipSignature(final File file) {
        try (var in = new FileInputStream(file)) {
            final var header = in.readNBytes(SIGNATURE_LENGTH);
            return Arrays.equals(header, SIGNATURE_LOCAL) || Arrays.equals(header, SIGNATURE_EMPTY);
        } catch (final IOException e) {
            return false;
        }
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
                throw new XMLStreamException("DTDs are not allowed in 3MF files");
            }
            return event;
        }
    }
}
