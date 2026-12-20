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

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link ThreeMFPackage}.
 */
class ThreeMFPackageTest {

    /**
     * Content of the model parts written by the tests.
     */
    private static final String MODEL_CONTENT = "<model/>";

    /**
     * Name of the file written by the tests.
     */
    private static final String FILE_NAME = "test.3mf";

    /**
     * Name of an alternative model part.
     */
    private static final String OTHER_MODEL = "3D/other model.model";

    /**
     * Number of bytes kept of a truncated file.
     */
    private static final int TRUNCATED_LENGTH = 30;

    /**
     * Temporary folder.
     */
    @TempDir
    private File tempDir;

    /**
     * Checks that the default name of the model part is found.
     *
     * @throws IOException if the package cannot be written or closed.
     * @throws LoaderException if the package cannot be read.
     */
    @Test
    void getModelEntryName_whenDefaultName_returnsEntry() throws IOException, LoaderException {
        final var file = write(rels("/3D/3dmodel.model"), ThreeMFFormat.ENTRY_MODEL, MODEL_CONTENT);

        try (var pkg = new ThreeMFPackage(file)) {
            assertEquals(ThreeMFFormat.ENTRY_MODEL, pkg.getModelEntryName());
            assertEquals(ThreeMFFormat.ENTRY_MODEL, pkg.getModelEntryName());
            assertEquals(MODEL_CONTENT.length(), pkg.getSize(ThreeMFFormat.ENTRY_MODEL));
            try (var in = pkg.open(ThreeMFFormat.ENTRY_MODEL)) {
                assertEquals(MODEL_CONTENT, new String(in.readAllBytes(), StandardCharsets.UTF_8));
            }
        }
    }

    /**
     * Checks that another name, with a different case and a percent escape, is found.
     *
     * @throws IOException if the package cannot be written or closed.
     * @throws LoaderException if the package cannot be read.
     */
    @Test
    void getModelEntryName_whenOtherNameIgnoringCaseAndEscaped_returnsEntry() throws IOException, LoaderException {
        final var file = write(rels("/3d/OTHER%20Model.model"), OTHER_MODEL, MODEL_CONTENT);

        try (var pkg = new ThreeMFPackage(file)) {
            assertEquals(OTHER_MODEL, pkg.getModelEntryName());
        }
    }

    /**
     * Checks that a relative target is resolved against the root.
     *
     * @throws IOException if the package cannot be written or closed.
     * @throws LoaderException if the package cannot be read.
     */
    @Test
    void getModelEntryName_whenTargetIsRelative_returnsEntry() throws IOException, LoaderException {
        final var file = write(rels("3D/./x/../3dmodel.model"), ThreeMFFormat.ENTRY_MODEL, MODEL_CONTENT);

        try (var pkg = new ThreeMFPackage(file)) {
            assertEquals(ThreeMFFormat.ENTRY_MODEL, pkg.getModelEntryName());
        }
    }

    /**
     * Checks that missing relationships are an error.
     *
     * @throws IOException if the package cannot be written or closed.
     * @throws LoaderException if the package cannot be read.
     */
    @Test
    void getModelEntryName_whenNoRelationshipsPart_throwsLoaderException() throws IOException, LoaderException {
        final var file = write(null, ThreeMFFormat.ENTRY_MODEL, MODEL_CONTENT);

        try (var pkg = new ThreeMFPackage(file)) {
            assertThrows(LoaderException.class, pkg::getModelEntryName);
        }
    }

    /**
     * Checks that relationships without a model are an error.
     *
     * @throws IOException if the package cannot be written or closed.
     * @throws LoaderException if the package cannot be read.
     */
    @Test
    void getModelEntryName_whenNoModelRelationship_throwsLoaderException() throws IOException, LoaderException {
        final var file = write(relsOfType("http://example.com/other", "/a.xml"), ThreeMFFormat.ENTRY_MODEL,
                MODEL_CONTENT);

        try (var pkg = new ThreeMFPackage(file)) {
            assertThrows(LoaderException.class, pkg::getModelEntryName);
        }
    }

    /**
     * Checks that a relationship without target is skipped and ends in an error.
     *
     * @throws IOException if the package cannot be written or closed.
     * @throws LoaderException if the package cannot be read.
     */
    @Test
    void getModelEntryName_whenRelationshipHasNoTarget_throwsLoaderException() throws IOException, LoaderException {
        final var xml = "<Relationships xmlns=\"" + ThreeMFFormat.NS_RELATIONSHIPS + "\"><Relationship Type=\""
                + ThreeMFFormat.REL_TYPE_MODEL + "\" Id=\"rel0\"/></Relationships>";
        final var file = write(xml, ThreeMFFormat.ENTRY_MODEL, MODEL_CONTENT);

        try (var pkg = new ThreeMFPackage(file)) {
            assertThrows(LoaderException.class, pkg::getModelEntryName);
        }
    }

    /**
     * Checks that a relationship to a missing model is an error.
     *
     * @throws IOException if the package cannot be written or closed.
     * @throws LoaderException if the package cannot be read.
     */
    @Test
    void getModelEntryName_whenModelPartIsMissing_throwsLoaderException() throws IOException, LoaderException {
        final var file = write(rels("/3D/missing.model"), ThreeMFFormat.ENTRY_MODEL, MODEL_CONTENT);

        try (var pkg = new ThreeMFPackage(file)) {
            assertThrows(LoaderException.class, pkg::getModelEntryName);
        }
    }

    /**
     * Checks that malformed relationships are an error.
     *
     * @throws IOException if the package cannot be written or closed.
     * @throws LoaderException if the package cannot be read.
     */
    @Test
    void getModelEntryName_whenRelationshipsAreMalformed_throwsLoaderException() throws IOException, LoaderException {
        final var file = write("<Relationships><Relationship", ThreeMFFormat.ENTRY_MODEL, MODEL_CONTENT);

        try (var pkg = new ThreeMFPackage(file)) {
            assertThrows(LoaderException.class, pkg::getModelEntryName);
        }
    }

    /**
     * Checks that relationships with a DTD are an error.
     *
     * @throws IOException if the package cannot be written or closed.
     * @throws LoaderException if the package cannot be read.
     */
    @Test
    void getModelEntryName_whenRelationshipsHaveDtd_throwsLoaderException() throws IOException, LoaderException {
        final var file = write("<!DOCTYPE a [<!ENTITY e \"x\">]>" + rels("/3D/3dmodel.model"),
                ThreeMFFormat.ENTRY_MODEL, MODEL_CONTENT);

        try (var pkg = new ThreeMFPackage(file)) {
            assertThrows(LoaderException.class, pkg::getModelEntryName);
        }
    }

    /**
     * Checks that a missing part is reported by every accessor.
     *
     * @throws IOException if the package cannot be written or closed.
     * @throws LoaderException if the package cannot be read.
     */
    @Test
    void open_whenPartIsMissing_throwsLoaderException() throws IOException, LoaderException {
        final var file = write(rels("/3D/3dmodel.model"), ThreeMFFormat.ENTRY_MODEL, MODEL_CONTENT);

        try (var pkg = new ThreeMFPackage(file)) {
            assertFalse(pkg.hasPart("nothing"));
            assertTrue(pkg.hasPart("3D/3DMODEL.MODEL"));
            assertThrows(LoaderException.class, () -> pkg.open("nothing"));
            assertThrows(LoaderException.class, () -> pkg.getSize("nothing"));
        }
    }

    /**
     * Checks that relative targets are resolved against the folder of the referring part.
     *
     * @throws IOException if the package cannot be written or closed.
     * @throws LoaderException if the package cannot be read.
     */
    @Test
    void resolve_whenTargetsAreRelativeOrAbsolute_returnsEntryNames() throws IOException, LoaderException {
        final var file = write(rels("/3D/3dmodel.model"), ThreeMFFormat.ENTRY_MODEL, MODEL_CONTENT);

        try (var pkg = new ThreeMFPackage(file)) {
            assertEquals("3D/Textures/a b.png", pkg.resolve("3D/3dmodel.model", "Textures/a%20b.png"));
            assertEquals("Textures/a.png", pkg.resolve("3D/3dmodel.model", "../Textures/a.png"));
            assertEquals("Textures/a.png", pkg.resolve("3D/3dmodel.model", "/Textures/a.png"));
            assertEquals("a.png", pkg.resolve("model.model", "a.png"));
            assertEquals("a.png", pkg.resolve("3D/m.model", "../../a.png"));
            assertEquals("a.png", pkg.resolve(null, "/a.png"));
            assertEquals("a b.png", pkg.resolve(null, "a b.png"));
        }
    }

    /**
     * Checks that a name with percent escapes or a hash is found as it is stored, which is how packages store it.
     *
     * @throws IOException     if the package cannot be written or read.
     * @throws LoaderException if the package is rejected.
     */
    @Test
    void resolve_whenEntryIsStoredAsWritten_returnsEntryWithoutDecoding() throws IOException, LoaderException {
        final var file = write(Map.of("3D/Textures/a%20b.png", MODEL_CONTENT, "3D/Textures/a#b.png", MODEL_CONTENT));

        try (var pkg = new ThreeMFPackage(file)) {
            assertEquals("3D/Textures/a%20b.png", pkg.resolve("3D/3dmodel.model", "/3D/Textures/a%20b.png"));
            assertEquals("3D/Textures/a%20b.png", pkg.resolve("3D/3dmodel.model", "Textures/a%20b.png"));
            assertEquals("3D/Textures/a#b.png", pkg.resolve(null, "/3D/Textures/a#b.png"));
        }
    }

    /**
     * Checks that a truncated file is a loader error.
     *
     * @throws IOException if the package cannot be written.
     */
    @Test
    void constructor_whenFileIsTruncated_throwsLoaderException() throws IOException {
        final var file = truncated(write(rels("/3D/3dmodel.model"), ThreeMFFormat.ENTRY_MODEL, MODEL_CONTENT));

        assertThrows(LoaderException.class, () -> new ThreeMFPackage(file));
    }

    /**
     * Checks that a missing file is a loader error.
     */
    @Test
    void constructor_whenFileIsMissing_throwsLoaderException() {
        final var file = new File(tempDir, "missing.3mf");

        assertThrows(LoaderException.class, () -> new ThreeMFPackage(file));
    }

    /**
     * Checks that a valid package is recognised.
     *
     * @throws IOException if the package cannot be written.
     */
    @Test
    void isThreeMF_whenPackageIsValid_returnsTrue() throws IOException {
        assertTrue(ThreeMFPackage.isThreeMF(write(rels("/3D/3dmodel.model"), ThreeMFFormat.ENTRY_MODEL,
                MODEL_CONTENT)));
    }

    /**
     * Checks that a plain ZIP file is not a 3MF package.
     *
     * @throws IOException if the file cannot be written.
     */
    @Test
    void isThreeMF_whenPlainZip_returnsFalse() throws IOException {
        assertFalse(ThreeMFPackage.isThreeMF(write(null, "a.txt", "text")));
    }

    /**
     * Checks that a ZIP file without entries is not a 3MF package.
     *
     * @throws IOException if the file cannot be written.
     */
    @Test
    void isThreeMF_whenEmptyZip_returnsFalse() throws IOException {
        final var file = new File(tempDir, FILE_NAME);
        try (var out = new ZipOutputStream(Files.newOutputStream(file.toPath()))) {
            out.flush();
        } catch (final IOException e) {
            // the JDK refuses to finish a ZIP without entries: write the end of central directory by hand
            Files.write(file.toPath(), new byte[]{
                    'P', 'K', 5, 6, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0});
        }

        assertFalse(ThreeMFPackage.isThreeMF(file));
    }

    /**
     * Checks that a truncated package is not a 3MF package and does not throw.
     *
     * @throws IOException if the package cannot be written.
     */
    @Test
    void isThreeMF_whenTruncated_returnsFalse() throws IOException {
        assertFalse(ThreeMFPackage.isThreeMF(truncated(write(rels("/3D/3dmodel.model"), ThreeMFFormat.ENTRY_MODEL,
                MODEL_CONTENT))));
    }

    /**
     * Checks that a file that is not a ZIP file is not a 3MF package.
     *
     * @throws IOException if the file cannot be written.
     */
    @Test
    void isThreeMF_whenNotZip_returnsFalse() throws IOException {
        final var file = new File(tempDir, "text.txt");
        Files.writeString(file.toPath(), "not a zip file");

        assertFalse(ThreeMFPackage.isThreeMF(file));
    }

    /**
     * Checks that a short file, a missing file and null are not 3MF packages.
     *
     * @throws IOException if the file cannot be written.
     */
    @Test
    void isThreeMF_whenShortMissingOrNull_returnsFalse() throws IOException {
        final var shortFile = new File(tempDir, "short.bin");
        Files.write(shortFile.toPath(), new byte[]{'P', 'K'});

        assertFalse(ThreeMFPackage.isThreeMF(shortFile));
        assertFalse(ThreeMFPackage.isThreeMF(new File(tempDir, "missing.3mf")));
        assertFalse(ThreeMFPackage.isThreeMF(null));
    }

    /**
     * Checks that XML data is read.
     *
     * @throws XMLStreamException if the XML is not read.
     */
    @Test
    void newXmlReader_whenXmlIsPlain_readsElements() throws XMLStreamException {
        final var reader = ThreeMFPackage.newXmlReader(stream("<?xml version=\"1.0\"?><a><b/></a>"));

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
    void newXmlReader_whenDtd_nextThrowsXMLStreamException() throws XMLStreamException {
        final var reader = ThreeMFPackage.newXmlReader(stream("<!DOCTYPE a [<!ENTITY e \"x\">]><a>&e;</a>"));

        assertThrows(XMLStreamException.class, reader::next);
    }

    /**
     * Checks that a DTD is an error when skipping to the next tag.
     *
     * @throws XMLStreamException if the reader cannot be created.
     */
    @Test
    void newXmlReader_whenDtd_nextTagThrowsXMLStreamException() throws XMLStreamException {
        final var reader = ThreeMFPackage.newXmlReader(stream("<!DOCTYPE a [<!ENTITY e \"x\">]><a>&e;</a>"));

        assertThrows(XMLStreamException.class, reader::nextTag);
    }

    /**
     * Checks that an external entity is never resolved.
     *
     * @throws XMLStreamException if the reader cannot be created.
     * @throws IOException        if the secret file cannot be written.
     */
    @Test
    void newXmlReader_whenExternalEntity_throwsXMLStreamException() throws XMLStreamException, IOException {
        final var secret = new File(tempDir, "secret.txt");
        Files.writeString(secret.toPath(), "secret");
        final var xml = "<!DOCTYPE a [<!ENTITY e SYSTEM \"" + secret.toURI() + "\">]><a>&e;</a>";
        final var reader = ThreeMFPackage.newXmlReader(stream(xml));

        assertThrows(XMLStreamException.class, () -> {
            while (reader.hasNext()) {
                reader.next();
            }
        });
    }

    /**
     * Writes a package.
     *
     * @param relsXml    content of the root relationships, or null to omit them.
     * @param entryName  name of the other entry.
     * @param content    content of the other entry.
     * @return written file.
     * @throws IOException if the file cannot be written.
     */
    private File write(final String relsXml, final String entryName, final String content) throws IOException {
        final var entries = new LinkedHashMap<String, String>();
        if (relsXml != null) {
            entries.put(ThreeMFFormat.ENTRY_ROOT_RELS, relsXml);
        }
        entries.put(entryName, content);
        return write(entries);
    }

    /**
     * Writes a ZIP file.
     *
     * @param entries contents by entry name.
     * @return written file.
     * @throws IOException if the file cannot be written.
     */
    private File write(final Map<String, String> entries) throws IOException {
        final var file = new File(tempDir, FILE_NAME);
        try (var out = new ZipOutputStream(Files.newOutputStream(file.toPath()))) {
            for (final var entry : entries.entrySet()) {
                out.putNextEntry(new ZipEntry(entry.getKey()));
                out.write(entry.getValue().getBytes(StandardCharsets.UTF_8));
                out.closeEntry();
            }
        }
        return file;
    }

    /**
     * Cuts a file, removing its central directory.
     *
     * @param file file to cut.
     * @return the same file.
     * @throws IOException if the file cannot be rewritten.
     */
    private static File truncated(final File file) throws IOException {
        final var data = Files.readAllBytes(file.toPath());
        Files.write(file.toPath(), java.util.Arrays.copyOf(data, TRUNCATED_LENGTH));
        return file;
    }

    /**
     * Gets relationships with a model.
     *
     * @param target target of the model.
     * @return XML.
     */
    private static String rels(final String target) {
        return relsOfType(ThreeMFFormat.REL_TYPE_MODEL, target);
    }

    /**
     * Gets relationships with one relationship.
     *
     * @param type   type of the relationship.
     * @param target target of the relationship.
     * @return XML.
     */
    private static String relsOfType(final String type, final String target) {
        return "<?xml version=\"1.0\" encoding=\"UTF-8\"?><Relationships xmlns=\"" + ThreeMFFormat.NS_RELATIONSHIPS
                + "\"><Relationship Target=\"" + target + "\" Id=\"rel0\" Type=\"" + type + "\"/></Relationships>";
    }

    /**
     * Gets a stream of a string.
     *
     * @param text text.
     * @return stream.
     */
    private static ByteArrayInputStream stream(final String text) {
        return new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8));
    }
}
