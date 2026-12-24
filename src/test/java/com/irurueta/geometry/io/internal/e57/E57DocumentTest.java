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
package com.irurueta.geometry.io.internal.e57;

import com.irurueta.geometry.io.GeometryDataException;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;


import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests {@link E57Document}.
 */
class E57DocumentTest {

    /**
     * Number of fields of the first scan.
     */
    private static final int FIELD_COUNT = 5;

    /**
     * Bits of a single precision float.
     */
    private static final int BITS_SINGLE = 32;

    /**
     * Bits of a double precision float and of an integer without limits.
     */
    private static final int BITS_64 = 64;

    /**
     * Maximum of the integer field.
     */
    private static final long INTEGER_MAX = 2048L;

    /**
     * Bits needed by the integer field.
     */
    private static final int BITS_INTEGER = 12;

    /**
     * Bits needed by the byte field.
     */
    private static final int BITS_BYTE = 8;

    /**
     * Index of the integer field.
     */
    private static final int INDEX_INTEGER = 2;

    /**
     * Index of the byte field.
     */
    private static final int INDEX_BYTE = 3;

    /**
     * Index of the scaled integer field.
     */
    private static final int INDEX_SCALED = 4;

    /**
     * Bits of the scaled integer field.
     */
    private static final int BITS_SCALED = 20;

    /**
     * Physical offset of the points of the first scan.
     */
    private static final long OFFSET = 48L;

    /**
     * Number of points of the first scan.
     */
    private static final long COUNT = 1234L;

    /**
     * Physical offset of the points of the second scan.
     */
    private static final long OFFSET_2 = 4096L;

    /**
     * Number of points of the second scan.
     */
    private static final long COUNT_2 = 7L;

    /**
     * Pose element with a rotation and a translation.
     */
    private static final String IMAGE_POSE = "<pose type=\"Structure\"><rotation type=\"Structure\">"
            + "<w type=\"Float\">0.5</w><x type=\"Float\">0.5</x><y type=\"Float\">0.5</y>"
            + "<z type=\"Float\">0.5</z></rotation><translation type=\"Structure\">"
            + "<x type=\"Float\">1.0</x><y type=\"Float\">2.0</y><z type=\"Float\">3.0</z></translation></pose>";

    /**
     * Width of the pinhole image.
     */
    private static final int IMAGE_WIDTH = 640;

    /**
     * Height of the pinhole image.
     */
    private static final int IMAGE_HEIGHT = 480;

    /**
     * Focal length of the pinhole image.
     */
    private static final double FOCAL_LENGTH = 0.01;

    /**
     * Width of a pixel of the pinhole image.
     */
    private static final double PIXEL_WIDTH = 1e-5;

    /**
     * Height of a pixel of the pinhole image.
     */
    private static final double PIXEL_HEIGHT = 2e-5;

    /**
     * Horizontal principal point of the pinhole image.
     */
    private static final double PRINCIPAL_X = 320.5;

    /**
     * Vertical principal point of the pinhole image.
     */
    private static final double PRINCIPAL_Y = 240.5;

    /**
     * Number of numeric values of the pinhole representation.
     */
    private static final int PINHOLE_VALUES = 7;

    /**
     * Width of the spherical image.
     */
    private static final int SPHERICAL_WIDTH = 100;

    /**
     * Height of a pixel of the spherical image.
     */
    private static final double SPHERICAL_PIXEL_HEIGHT = 0.02;

    /**
     * Radius of the cylindrical image.
     */
    private static final double RADIUS = 4.5;

    /**
     * Vertical principal point of the cylindrical image.
     */
    private static final double CYLINDER_PRINCIPAL_Y = 30.0;

    /**
     * Tolerance of the comparisons of numbers.
     */
    private static final double IMAGE_TOLERANCE = 1e-12;

    /**
     * Name of the first scan.
     */
    private static final String NAME = "scan one";

    /**
     * Guid of the first scan.
     */
    private static final String GUID = "{11111111-2222-3333-4444-555555555555}";

    /**
     * Scale of the scaled integers.
     */
    private static final double SCALE = 0.001;

    /**
     * Offset of the scaled integers.
     */
    private static final double SCALED_OFFSET = 4500000.0;

    /**
     * Maximum of the scaled integers.
     */
    private static final long SCALED_MAX = 1000000L;

    /**
     * Maximum of the colours.
     */
    private static final long COLOR_MAX = 255L;

    /**
     * Value of the translation in x.
     */
    private static final double TRANSLATION_X = 2.5;

    /**
     * Value of the translation in y.
     */
    private static final double TRANSLATION_Y = -3.5;

    /**
     * Value of the translation in z.
     */
    private static final double TRANSLATION_Z = 10.0;

    /**
     * Delta of comparisons of doubles.
     */
    private static final double DELTA = 0.0;

    /**
     * Namespace of the normals.
     */
    private static final String NS_NORMALS = "http://www.libe57.org/E57_NOR_surface_normals.xsd";

    /**
     * Temporary directory.
     */
    @TempDir
    File tempDir;

    /**
     * Checks a scan with a pose, limits, bounds and every kind of field.
     *
     * @throws GeometryDataException if the XML is not read.
     */
    @Test
    void read_whenOneScan_readsEverything() throws GeometryDataException {
        final var xml = root("<data3D type=\"Vector\"><vectorChild type=\"Structure\">"
                + "<name type=\"String\">" + NAME + "</name><guid type=\"String\">" + GUID + "</guid>"
                + "<pose type=\"Structure\"><rotation type=\"Structure\">"
                + "<w type=\"Float\">0.5</w><x type=\"Float\">0.5</x><y type=\"Float\">0.5</y>"
                + "<z type=\"Float\">0.5</z></rotation><translation type=\"Structure\">"
                + "<x type=\"Float\">" + TRANSLATION_X + "</x><y type=\"Float\">" + TRANSLATION_Y + "</y>"
                + "<z type=\"Float\">" + TRANSLATION_Z + "</z></translation></pose>"
                + "<cartesianBounds type=\"Structure\"><xMinimum type=\"Float\">-1</xMinimum>"
                + "<xMaximum type=\"Float\">1</xMaximum><yMinimum type=\"Float\">-2</yMinimum>"
                + "<yMaximum type=\"Float\">2</yMaximum><zMinimum type=\"Float\">-3</zMinimum>"
                + "<zMaximum type=\"Float\">3</zMaximum></cartesianBounds>"
                + "<colorLimits type=\"Structure\"><colorRedMinimum type=\"Integer\">0</colorRedMinimum>"
                + "<colorRedMaximum type=\"Integer\">255</colorRedMaximum>"
                + "<colorGreenMinimum type=\"Integer\">1</colorGreenMinimum>"
                + "<colorGreenMaximum type=\"Integer\">254</colorGreenMaximum>"
                + "<colorBlueMinimum type=\"Integer\">2</colorBlueMinimum>"
                + "<colorBlueMaximum type=\"Integer\">253</colorBlueMaximum></colorLimits>"
                + "<intensityLimits type=\"Structure\"><intensityMinimum type=\"Float\">0</intensityMinimum>"
                + "<intensityMaximum type=\"Float\">2048</intensityMaximum></intensityLimits>"
                + points(OFFSET, COUNT, "<cartesianX type=\"Float\" precision=\"single\"/>"
                + "<cartesianY type=\"Float\"/>"
                + "<intensity type=\"Integer\" minimum=\"0\" maximum=\"2048\"/>"
                + "<colorRed type=\"Integer\" minimum=\"0\" maximum=\"255\"/>"
                + "<cartesianZ type=\"ScaledInteger\" minimum=\"0\" maximum=\"" + SCALED_MAX + "\" scale=\"" + SCALE
                + "\" offset=\"" + SCALED_OFFSET + "\"/>")
                + "</vectorChild></data3D>");

        final var document = read(xml);

        assertEquals(1, document.getScans().size());
        final var scan = document.getScans().get(0);
        assertEquals(NAME, scan.name());
        assertEquals(GUID, scan.guid());
        assertArrayEquals(new double[]{0.5, 0.5, 0.5, 0.5}, scan.rotation(), DELTA);
        assertArrayEquals(new double[]{TRANSLATION_X, TRANSLATION_Y, TRANSLATION_Z}, scan.translation(), DELTA);
        assertArrayEquals(new double[]{-1, 1, -2, 2, -3, 3}, scan.bounds(), DELTA);
        assertArrayEquals(new double[]{0, 255, 1, 254, 2, 253}, scan.colorLimits(), DELTA);
        assertArrayEquals(new double[]{0, 2048}, scan.intensityLimits(), DELTA);
        assertEquals(OFFSET, scan.fileOffset());
        assertEquals(COUNT, scan.recordCount());
        final var fields = scan.fields();
        assertEquals(FIELD_COUNT, fields.size());
        assertEquals("cartesianX", fields.get(0).name());
        assertEquals(E57Field.Kind.FLOAT, fields.get(0).kind());
        assertFalse(fields.get(0).doublePrecision());
        assertEquals(BITS_SINGLE, fields.get(0).bits());
        assertTrue(fields.get(1).doublePrecision());
        assertEquals(BITS_64, fields.get(1).bits());
        assertEquals(E57Field.Kind.INTEGER, fields.get(INDEX_INTEGER).kind());
        assertEquals(0L, fields.get(INDEX_INTEGER).minimum());
        assertEquals(INTEGER_MAX, fields.get(INDEX_INTEGER).maximum());
        assertEquals(BITS_INTEGER, fields.get(INDEX_INTEGER).bits());
        assertEquals(BITS_BYTE, fields.get(INDEX_BYTE).bits());
        assertEquals(E57Field.Kind.SCALED_INTEGER, fields.get(INDEX_SCALED).kind());
        assertEquals(SCALE, fields.get(INDEX_SCALED).scale(), DELTA);
        assertEquals(SCALED_OFFSET, fields.get(INDEX_SCALED).offset(), DELTA);
        assertEquals(BITS_SCALED, fields.get(INDEX_SCALED).bits());
    }

    /**
     * Checks that an empty number element is the default value 0, as libE57Format writes it.
     *
     * @throws GeometryDataException if the XML is not read.
     */
    @Test
    void read_whenNumberElementIsEmpty_readsZero() throws GeometryDataException {
        final var xml = scan("<colorLimits type=\"Structure\">"
                + "<colorRedMaximum type=\"Integer\">" + COLOR_MAX + "</colorRedMaximum>"
                + "<colorRedMinimum type=\"Integer\"/></colorLimits>"
                + points(OFFSET, COUNT, "<cartesianX type=\"Float\"/>"));

        final var scan = read(xml).getScans().get(0);

        assertEquals(0.0, scan.colorLimits()[0], DELTA);
        assertEquals(COLOR_MAX, scan.colorLimits()[1], DELTA);
    }

    /**
     * Checks several scans, one without pose.
     *
     * @throws GeometryDataException if the XML is not read.
     */
    @Test
    void read_whenSeveralScansAndNoPose_readsAllOfThem() throws GeometryDataException {
        final var xml = root("<data3D type=\"Vector\">"
                + "<vectorChild type=\"Structure\">" + points(OFFSET, COUNT, "<cartesianX type=\"Float\"/>")
                + "</vectorChild>"
                + "<vectorChild type=\"Structure\"><pose type=\"Structure\"><translation type=\"Structure\">"
                + "<x type=\"Float\">1</x></translation></pose>"
                + points(OFFSET_2, COUNT_2, "<sphericalRange type=\"Float\"/><sphericalAzimuth type=\"Float\"/>"
                + "<sphericalElevation type=\"Float\"/>") + "</vectorChild></data3D>");

        final var document = read(xml);

        assertEquals(2, document.getScans().size());
        final var first = document.getScans().get(0);
        assertNull(first.rotation());
        assertNull(first.translation());
        assertNull(first.name());
        assertNull(first.bounds());
        assertNull(first.colorLimits());
        assertNull(first.intensityLimits());
        final var second = document.getScans().get(1);
        assertEquals(OFFSET_2, second.fileOffset());
        assertEquals(COUNT_2, second.recordCount());
        assertArrayEquals(new double[]{1, 0, 0, 0}, second.rotation(), DELTA);
        assertArrayEquals(new double[]{1, 0, 0}, second.translation(), DELTA);
        assertEquals("sphericalAzimuth", second.fields().get(1).name());
    }

    /**
     * Checks that the defaults of the integers are the 64-bit range.
     *
     * @throws GeometryDataException if the XML is not read.
     */
    @Test
    void read_whenIntegerHasNoLimits_uses64Bits() throws GeometryDataException {
        final var document = read(scan(points(OFFSET, COUNT, "<a type=\"Integer\"/><b type=\"Integer\" "
                + "minimum=\"5\" maximum=\"5\"/>")));

        final var fields = document.getScans().get(0).fields();
        assertEquals(BITS_64, fields.get(0).bits());
        assertEquals(0, fields.get(1).bits());
    }

    /**
     * Checks that unknown elements, extensions and images are skipped.
     *
     * @throws GeometryDataException if the XML is not read.
     */
    @Test
    void read_whenUnknownElementsAndExtensions_skipsThem() throws GeometryDataException {
        final var xml = "<?xml version=\"1.0\"?><e57Root type=\"Structure\" "
                + "xmlns=\"http://www.astm.org/COMMIT/E57/2010-e57-v1.0\""
                + " xmlns:nor=\"" + NS_NORMALS + "\" xmlns:ext=\"urn:ext\">"
                + "<formatName type=\"String\">x</formatName><images2D type=\"Vector\"><vectorChild "
                + "type=\"Structure\"><pose><a/></pose></vectorChild></images2D><ext:other><b><c/></b></ext:other>"
                + "<data3D type=\"Vector\"><vectorChild type=\"Structure\"><sensorModel type=\"String\">m"
                + "</sensorModel><pose type=\"Structure\"><other/></pose>"
                + "<cartesianBounds type=\"Structure\"><other/></cartesianBounds>"
                + "<points type=\"CompressedVector\" fileOffset=\"" + OFFSET + "\" recordCount=\"" + COUNT + "\">"
                + "<codecs type=\"Vector\"/><prototype type=\"Structure\"><nor:normalX type=\"Float\"/>"
                + "</prototype></points></vectorChild></data3D></e57Root>";

        final var document = read(xml);

        final var scan = document.getScans().get(0);
        assertEquals("nor:normalX", scan.fields().get(0).name());
        assertEquals(OFFSET, scan.fileOffset());
        assertArrayEquals(new double[]{1, 0, 0, 0}, scan.rotation(), DELTA);
    }

    /**
     * Checks a document without scans.
     *
     * @throws GeometryDataException if the XML is not read.
     */
    @Test
    void read_whenNoData3D_returnsNoScans() throws GeometryDataException {
        assertTrue(read(root("<images2D type=\"Vector\"/>")).getScans().isEmpty());
    }

    /**
     * Checks that malformed XML is an error.
     */
    @Test
    void read_whenMalformedXml_throwsGeometryDataException() {
        assertThrows(GeometryDataException.class, () -> read("<e57Root><data3D></e57Root>"));
        assertThrows(GeometryDataException.class, () -> read(""));
    }

    /**
     * Checks that a points element without file offset is an error.
     */
    @Test
    void read_whenNoFileOffset_throwsGeometryDataException() {
        final var xml = scan("<points type=\"CompressedVector\" recordCount=\"1\"><prototype type=\"Structure\"/>"
                + "</points>");

        assertThrows(GeometryDataException.class, () -> read(xml));
    }

    /**
     * Checks that a points element without record count is an error.
     */
    @Test
    void read_whenNoRecordCount_throwsGeometryDataException() {
        final var xml = scan("<points type=\"CompressedVector\" fileOffset=\"1\"><prototype type=\"Structure\"/>"
                + "</points>");

        assertThrows(GeometryDataException.class, () -> read(xml));
    }

    /**
     * Checks that a points element without prototype is an error.
     */
    @Test
    void read_whenNoPrototype_throwsGeometryDataException() {
        final var xml = scan("<points type=\"CompressedVector\" fileOffset=\"1\" recordCount=\"1\">"
                + "<codecs type=\"Vector\"/></points>");

        assertThrows(GeometryDataException.class, () -> read(xml));
    }

    /**
     * Checks that a scan without points is an error.
     */
    @Test
    void read_whenNoPoints_throwsGeometryDataException() {
        assertThrows(GeometryDataException.class, () -> read(scan("<name type=\"String\">x</name>")));
    }

    /**
     * Checks that numbers that are not numbers are an error.
     */
    @Test
    void read_whenNumbersAreInvalid_throwsGeometryDataException() {
        assertThrows(GeometryDataException.class, () -> read(scan("<points type=\"CompressedVector\" fileOffset=\"x\" "
                + "recordCount=\"1\"><prototype type=\"Structure\"/></points>")));
        assertThrows(GeometryDataException.class, () -> read(scan(
                "<pose type=\"Structure\"><translation type=\"Structure\"><x type=\"Float\">abc</x>"
                        + "</translation></pose>" + points(OFFSET, COUNT, ""))));
        assertThrows(GeometryDataException.class, () -> read(scan(points(OFFSET, COUNT,
                "<a type=\"Integer\" minimum=\"abc\"/>"))));
        assertThrows(GeometryDataException.class, () -> read(scan(points(OFFSET, COUNT,
                "<a type=\"ScaledInteger\" minimum=\"0\" maximum=\"1\" scale=\"abc\"/>"))));
    }

    /**
     * Checks that an integer of more than 64 bits is an error.
     */
    @Test
    void read_whenIntegerHasMoreThan64Bits_throwsGeometryDataException() {
        final var xml = scan(points(OFFSET, COUNT, "<a type=\"Integer\" minimum=\"0\" "
                + "maximum=\"18446744073709551616\"/>"));

        assertThrows(GeometryDataException.class, () -> read(xml));
    }

    /**
     * Checks that a maximum below the minimum is an error.
     */
    @Test
    void read_whenMaximumBelowMinimum_throwsGeometryDataException() {
        final var xml = scan(points(OFFSET, COUNT, "<a type=\"Integer\" minimum=\"3\" maximum=\"2\"/>"));

        assertThrows(GeometryDataException.class, () -> read(xml));
    }

    /**
     * Checks that a string field is an error.
     */
    @Test
    void read_whenFieldIsString_throwsGeometryDataException() {
        final var xml = scan(points(OFFSET, COUNT, "<a type=\"String\"/>"));

        assertThrows(GeometryDataException.class, () -> read(xml));
    }

    /**
     * Checks that external entities and DTDs are rejected.
     *
     * @throws IOException if the secret file cannot be written.
     */
    @Test
    void read_whenExternalEntity_throwsGeometryDataException() throws IOException {
        final var secret = new File(tempDir, "secret.txt");
        Files.writeString(secret.toPath(), "secret");
        final var xml = "<!DOCTYPE e57Root [<!ENTITY e SYSTEM \"" + secret.toURI() + "\">]><e57Root>&e;</e57Root>";

        assertThrows(GeometryDataException.class, () -> read(xml));
    }

    /**
     * Checks that a document is read back after being written, with the namespace of the normals.
     *
     * @throws GeometryDataException if the XML cannot be written or read.
     */
    @Test
    void write_whenNormalsAndLimits_readBackGivesTheSameScan() throws GeometryDataException {
        final var fields = List.of(
                new E57Field("cartesianX", E57Field.Kind.FLOAT, true, 0, 0, 1.0, 0.0),
                new E57Field("cartesianY", E57Field.Kind.FLOAT, false, 0, 0, 1.0, 0.0),
                new E57Field("colorRed", E57Field.Kind.INTEGER, false, 0, COLOR_MAX, 1.0, 0.0),
                new E57Field("cartesianZ", E57Field.Kind.SCALED_INTEGER, false, 0, SCALED_MAX, SCALE,
                        SCALED_OFFSET),
                new E57Field("nor:normalX", E57Field.Kind.FLOAT, false, 0, 0, 1.0, 0.0));
        final var scan = new E57Scan(NAME, GUID, new double[]{1, 0, 0, 0},
                new double[]{TRANSLATION_X, TRANSLATION_Y, TRANSLATION_Z}, new double[]{-1, 1, -2, 2, -3, 3},
                new double[]{0, 255, 0, 255, 0, 255}, new double[]{0, 100}, OFFSET, COUNT, fields);
        final var out = new ByteArrayOutputStream();

        new E57Document(List.of(scan)).write(out);

        final var text = out.toString(StandardCharsets.UTF_8);
        assertTrue(text.contains("xmlns:nor=\"" + NS_NORMALS + "\""));
        assertTrue(text.contains("<images2D"));
        final var read = E57Document.read(new ByteArrayInputStream(out.toByteArray())).getScans().get(0);
        assertEquals(NAME, read.name());
        assertEquals(GUID, read.guid());
        assertArrayEquals(scan.rotation(), read.rotation(), DELTA);
        assertArrayEquals(scan.translation(), read.translation(), DELTA);
        assertArrayEquals(scan.bounds(), read.bounds(), DELTA);
        assertArrayEquals(scan.colorLimits(), read.colorLimits(), DELTA);
        assertArrayEquals(scan.intensityLimits(), read.intensityLimits(), DELTA);
        assertEquals(OFFSET, read.fileOffset());
        assertEquals(COUNT, read.recordCount());
        assertEquals(fields, read.fields());
    }

    /**
     * Checks that a scan without pose, name, guid or limits is written without them, and without the namespace
     * of the normals.
     *
     * @throws GeometryDataException if the XML cannot be written or read.
     */
    @Test
    void write_whenScanHasOnlyPoints_readBackHasNoOptionalValues() throws GeometryDataException {
        final var scan = new E57Scan(null, null, null, null, null, null, null, OFFSET, COUNT,
                List.of(new E57Field("cartesianX", E57Field.Kind.FLOAT, true, 0, 0, 1.0, 0.0)));
        final var out = new ByteArrayOutputStream();

        new E57Document(List.of(scan)).write(out);

        assertFalse(out.toString(StandardCharsets.UTF_8).contains("xmlns:nor"));
        final var read = E57Document.read(new ByteArrayInputStream(out.toByteArray())).getScans().get(0);
        assertNull(read.name());
        assertNotNull(read.guid());
        assertNull(read.rotation());
        assertNull(read.bounds());
    }

    /**
     * Checks that a pose with only a translation is written with an identity rotation.
     *
     * @throws GeometryDataException if the XML cannot be written or read.
     */
    @Test
    void write_whenOnlyTranslation_writesIdentityRotation() throws GeometryDataException {
        final var scan = new E57Scan(null, null, null, new double[]{1, 2, 3}, null, null, null, OFFSET, COUNT,
                List.of());
        final var out = new ByteArrayOutputStream();

        new E57Document(List.of(scan)).write(out);

        final var read = E57Document.read(new ByteArrayInputStream(out.toByteArray())).getScans().get(0);
        assertArrayEquals(new double[]{1, 0, 0, 0}, read.rotation(), DELTA);
        assertArrayEquals(new double[]{1, 2, 3}, read.translation(), DELTA);
    }

    /**
     * Checks that a pose with only a rotation is written with a zero translation.
     *
     * @throws GeometryDataException if the XML cannot be written or read.
     */
    @Test
    void write_whenOnlyRotation_writesZeroTranslation() throws GeometryDataException {
        final var scan = new E57Scan(null, null, new double[]{0, 1, 0, 0}, null, null, null, null, OFFSET, COUNT,
                List.of());
        final var out = new ByteArrayOutputStream();

        new E57Document(List.of(scan)).write(out);

        final var read = E57Document.read(new ByteArrayInputStream(out.toByteArray())).getScans().get(0);
        assertArrayEquals(new double[]{0, 1, 0, 0}, read.rotation(), DELTA);
        assertArrayEquals(new double[]{0, 0, 0}, read.translation(), DELTA);
    }

    /**
     * Checks that a failing output is reported.
     */
    @Test
    void write_whenStreamFails_throwsGeometryDataException() {
        final var document = new E57Document(List.of());
        final var out = new java.io.OutputStream() {
            @Override
            public void write(final int b) throws IOException {
                throw new IOException("failure");
            }
        };

        assertThrows(GeometryDataException.class, () -> document.write(out));
    }

    /**
     * Verifies that a pinhole image is read with all its values and its blob skipped.
     *
     * @throws GeometryDataException if the XML is not read.
     */
    @Test
    void getImages_whenPinholeImage_returnsValues() throws GeometryDataException {
        final var xml = root("<images2D type=\"Vector\"><vectorChild type=\"Structure\">"
                + "<name type=\"String\">img</name><guid type=\"String\">{g}</guid>"
                + "<associatedData3DGuid type=\"String\">{s}</associatedData3DGuid>" + IMAGE_POSE
                + "<pinholeRepresentation type=\"Structure\">"
                + "<jpegImage type=\"Blob\" fileOffset=\"48\" length=\"10\"/>"
                + "<imageWidth type=\"Integer\">640</imageWidth><imageHeight type=\"Integer\">480</imageHeight>"
                + "<focalLength type=\"Float\">0.01</focalLength><pixelWidth type=\"Float\">1e-5</pixelWidth>"
                + "<pixelHeight type=\"Float\">2e-5</pixelHeight>"
                + "<principalPointX type=\"Float\">320.5</principalPointX>"
                + "<principalPointY type=\"Float\">240.5</principalPointY></pinholeRepresentation>"
                + "<unknown type=\"Structure\"><a type=\"Float\">1</a></unknown></vectorChild></images2D>");

        final var images = read(xml).getImages();

        assertEquals(1, images.size());
        final var image = images.get(0);
        assertEquals("img", image.name());
        assertEquals("{g}", image.guid());
        assertEquals("{s}", image.associatedGuid());
        assertArrayEquals(new double[]{0.5, 0.5, 0.5, 0.5}, image.rotation(), IMAGE_TOLERANCE);
        assertArrayEquals(new double[]{1.0, 2.0, 3.0}, image.translation(), IMAGE_TOLERANCE);
        assertEquals(E57Image.Kind.PINHOLE, image.kind());
        assertEquals(IMAGE_WIDTH, image.width());
        assertEquals(IMAGE_HEIGHT, image.height());
        assertEquals(FOCAL_LENGTH, image.focalLength(), IMAGE_TOLERANCE);
        assertEquals(PIXEL_WIDTH, image.pixelWidth(), IMAGE_TOLERANCE);
        assertEquals(PIXEL_HEIGHT, image.pixelHeight(), IMAGE_TOLERANCE);
        assertEquals(PRINCIPAL_X, image.principalPointX(), IMAGE_TOLERANCE);
        assertEquals(PRINCIPAL_Y, image.principalPointY(), IMAGE_TOLERANCE);
        assertEquals(PINHOLE_VALUES, image.rawValues().size());
        assertFalse(image.rawValues().containsKey("jpegImage"));
    }

    /**
     * Verifies that spherical and cylindrical images keep their raw values.
     *
     * @throws GeometryDataException if the XML is not read.
     */
    @Test
    void getImages_whenSphericalAndCylindrical_returnsKindsAndRawValues() throws GeometryDataException {
        final var xml = root("<images2D type=\"Vector\">"
                + "<vectorChild type=\"Structure\"><sphericalRepresentation type=\"Structure\">"
                + "<imageWidth type=\"Integer\">100</imageWidth><imageHeight type=\"Integer\">50</imageHeight>"
                + "<pixelWidth type=\"Float\">0.01</pixelWidth><pixelHeight type=\"Float\">0.02</pixelHeight>"
                + "</sphericalRepresentation></vectorChild>"
                + "<vectorChild type=\"Structure\"><cylindricalRepresentation type=\"Structure\">"
                + "<imageWidth type=\"Integer\">200</imageWidth><imageHeight type=\"Integer\">60</imageHeight>"
                + "<radius type=\"Float\">4.5</radius><principalPointY type=\"Float\">30</principalPointY>"
                + "</cylindricalRepresentation></vectorChild></images2D>");

        final var images = read(xml).getImages();

        assertEquals(2, images.size());
        assertEquals(E57Image.Kind.SPHERICAL, images.get(0).kind());
        assertEquals(SPHERICAL_WIDTH, images.get(0).width());
        assertEquals(SPHERICAL_PIXEL_HEIGHT, images.get(0).pixelHeight(), IMAGE_TOLERANCE);
        assertNull(images.get(0).rotation());
        assertNull(images.get(0).translation());
        assertNull(images.get(0).name());
        assertEquals(E57Image.Kind.CYLINDRICAL, images.get(1).kind());
        assertEquals(RADIUS, images.get(1).rawValues().get("radius"), IMAGE_TOLERANCE);
        assertEquals(CYLINDER_PRINCIPAL_Y, images.get(1).principalPointY(), IMAGE_TOLERANCE);
    }

    /**
     * Verifies that an image without representation has no kind.
     *
     * @throws GeometryDataException if the XML is not read.
     */
    @Test
    void getImages_whenNoRepresentation_returnsNullKind() throws GeometryDataException {
        final var xml = root("<images2D type=\"Vector\"><vectorChild type=\"Structure\">"
                + "<name type=\"String\">x</name></vectorChild></images2D>");

        final var image = read(xml).getImages().get(0);

        assertNull(image.kind());
        assertTrue(image.rawValues().isEmpty());
    }

    /**
     * Verifies that a document without images2D has no images.
     *
     * @throws GeometryDataException if the XML is not read.
     */
    @Test
    void getImages_whenNoImages2D_returnsEmpty() throws GeometryDataException {
        assertTrue(read(root("")).getImages().isEmpty());
    }

    /**
     * Verifies that an empty images2D, as written by the writer, has no images.
     *
     * @throws IOException           if the document cannot be written.
     * @throws GeometryDataException if the XML is not written or read.
     */
    @Test
    void getImages_whenWrittenDocument_returnsEmpty() throws IOException, GeometryDataException {
        final var out = new ByteArrayOutputStream();
        new E57Document(List.of()).write(out);

        final var document = E57Document.read(new ByteArrayInputStream(out.toByteArray()));

        assertTrue(document.getImages().isEmpty());
    }

    /**
     * Verifies that an invalid number in an image is rejected.
     */
    @Test
    void read_whenInvalidImageNumber_throwsGeometryDataException() {
        final var xml = root("<images2D type=\"Vector\"><vectorChild type=\"Structure\">"
                + "<pinholeRepresentation type=\"Structure\"><focalLength type=\"Float\">abc</focalLength>"
                + "</pinholeRepresentation></vectorChild></images2D>");

        assertThrows(GeometryDataException.class, () -> read(xml));
    }

    /**
     * Reads a document from text.
     *
     * @param xml text.
     * @return document.
     * @throws GeometryDataException if the XML is not read.
     */
    private static E57Document read(final String xml) throws GeometryDataException {
        return E57Document.read(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
    }

    /**
     * Wraps content in the root element.
     *
     * @param content content.
     * @return XML.
     */
    private static String root(final String content) {
        return "<?xml version=\"1.0\"?><e57Root type=\"Structure\" "
                + "xmlns=\"http://www.astm.org/COMMIT/E57/2010-e57-v1.0\">" + content + "</e57Root>";
    }

    /**
     * Wraps content in a document with one scan.
     *
     * @param content content of the scan.
     * @return XML.
     */
    private static String scan(final String content) {
        return root("<data3D type=\"Vector\"><vectorChild type=\"Structure\">" + content
                + "</vectorChild></data3D>");
    }

    /**
     * Creates a points element.
     *
     * @param offset physical offset.
     * @param count  number of records.
     * @param fields XML of the fields of the prototype.
     * @return XML.
     */
    private static String points(final long offset, final long count, final String fields) {
        return "<points type=\"CompressedVector\" fileOffset=\"" + offset + "\" recordCount=\"" + count
                + "\"><prototype type=\"Structure\">" + fields + "</prototype><codecs type=\"Vector\"/></points>";
    }
}
