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
package com.irurueta.geometry.io;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

/**
 * Tests for {@link VTKWriter}.
 */
class VTKWriterTest {

    /**
     * Coordinates of a square.
     */
    private static final float[] SQUARE = {0, 0, 0, 1, 0, 0, 1, 1, 0, 0, 1, 0};

    /**
     * Indices of the two triangles of the square.
     */
    private static final int[] SQUARE_TRIANGLES = {0, 1, 2, 0, 2, 3};

    /**
     * Number of vertices of the square.
     */
    private static final int SQUARE_VERTICES = 4;

    /**
     * Number of bytes of the points of the square.
     */
    private static final int SQUARE_BYTES = 48;

    /**
     * Number of bytes of the 6 connectivity indices as 64-bit values.
     */
    private static final int CONNECTIVITY_BYTES = 48;

    /**
     * Number of bytes of the 2 offsets as 64-bit values.
     */
    private static final int OFFSETS_BYTES = 16;

    /**
     * Number of bytes of the header of an appended array.
     */
    private static final int HEADER_BYTES = 8;

    /**
     * Number of components of colors without alpha.
     */
    private static final int RGB = 3;

    /**
     * Number of components of colors with alpha.
     */
    private static final int RGBA = 4;

    /**
     * Number of components of an attribute that needs a field.
     */
    private static final int FIELD_COMPONENTS = 5;

    /**
     * Text of the legacy ASCII file of the square.
     */
    private static final String SQUARE_LEGACY_ASCII = "# vtk DataFile Version 3.0\nirurueta-geometry-io\nASCII\n"
            + "DATASET POLYDATA\nPOINTS 4 float\n0.0 0.0 0.0\n1.0 0.0 0.0\n1.0 1.0 0.0\n0.0 1.0 0.0\n"
            + "POLYGONS 2 8\n3 0 1 2\n3 0 2 3\n";

    /**
     * Temporary folder.
     */
    @TempDir
    private Path folder;

    /**
     * Checks the constructors.
     *
     * @throws Exception if something fails.
     */
    @Test
    void constructor_whenFileOrStream_isReady() throws Exception {
        final var file = folder.resolve("output.vtk").toFile();
        final var listener = mock(GeometryWriterListener.class);
        final var reader = createReader();

        final var first = new VTKWriter(reader, file);
        final var second = new VTKWriter(reader, file, listener);
        final var third = new VTKWriter(reader, new ByteArrayOutputStream());
        final var fourth = new VTKWriter(reader, new ByteArrayOutputStream(), listener);

        assertTrue(first.isReady());
        assertEquals(file, first.getFile());
        assertEquals(listener, second.getListener());
        assertTrue(third.isReady());
        assertEquals(listener, fourth.getListener());
    }

    /**
     * Checks the default mode of a stream and of the files.
     *
     * @throws Exception if something fails.
     */
    @Test
    void getStorageMode_whenNotSet_dependsOnTheExtension() throws Exception {
        final var reader = createReader();

        assertEquals(VTKStorageMode.LEGACY_BINARY, new VTKWriter(reader, new ByteArrayOutputStream())
                .getStorageMode());
        assertEquals(VTKStorageMode.LEGACY_BINARY, new VTKWriter(reader, folder.resolve("a.vtk").toFile())
                .getStorageMode());
        assertEquals(VTKStorageMode.XML_RAW, new VTKWriter(reader, folder.resolve("a.VTP").toFile())
                .getStorageMode());
    }

    /**
     * Checks that the mode set wins and that null restores the default.
     *
     * @throws Exception if something fails.
     */
    @Test
    void setStorageMode_whenSetAndCleared_returnsModeThenDefault() throws Exception {
        final var writer = new VTKWriter(createReader(), folder.resolve("a.vtp").toFile());

        writer.setStorageMode(VTKStorageMode.LEGACY_ASCII);
        assertEquals(VTKStorageMode.LEGACY_ASCII, writer.getStorageMode());
        writer.setStorageMode(null);
        assertEquals(VTKStorageMode.XML_RAW, writer.getStorageMode());
    }

    /**
     * Checks that the mode cannot be changed while the writer is locked.
     *
     * @throws Exception if something fails.
     */
    @Test
    void setStorageMode_whenLocked_throwsLockedException() throws Exception {
        final var writer = mock(VTKWriter.class, withSettings().useConstructor(createReader(),
                new ByteArrayOutputStream()).defaultAnswer(CALLS_REAL_METHODS));
        doReturn(true).when(writer).isLocked();

        assertThrows(LockedException.class, () -> writer.setStorageMode(VTKStorageMode.XML_ASCII));
    }

    /**
     * Checks the text of a legacy ASCII file.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenLegacyAscii_writesVersion3Text() throws Exception {
        final var text = text(write(squareReader(), VTKStorageMode.LEGACY_ASCII));

        assertEquals(SQUARE_LEGACY_ASCII, text);
    }

    /**
     * Checks the bytes of a legacy binary file: big endian floats and 32-bit records.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenLegacyBinary_writesBigEndianValues() throws Exception {
        final var bytes = write(squareReader(), VTKStorageMode.LEGACY_BINARY);

        final var header = "# vtk DataFile Version 3.0\nirurueta-geometry-io\nBINARY\nDATASET POLYDATA\n"
                + "POINTS 4 float\n";
        final var cells = "POLYGONS 2 8\n";
        assertTrue(text(bytes).startsWith(header));
        final var buffer = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN);
        buffer.position(header.length());
        for (final var value : SQUARE) {
            assertEquals(value, buffer.getFloat());
        }
        assertEquals('\n', buffer.get());
        assertEquals(cells, new String(bytes, buffer.position(), cells.length(), StandardCharsets.UTF_8));
        buffer.position(buffer.position() + cells.length());
        final var records = new int[]{3, 0, 1, 2, 3, 0, 2, 3};
        for (final var value : records) {
            assertEquals(value, buffer.getInt());
        }
        assertEquals('\n', buffer.get());
        assertEquals(bytes.length, buffer.position());
    }

    /**
     * Checks the text of an XML file with text values.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenXmlAscii_writesPolyData() throws Exception {
        final var text = text(write(squareReader(), VTKStorageMode.XML_ASCII));

        final var expected = "<?xml version=\"1.0\"?>\n"
                + "<VTKFile type=\"PolyData\" version=\"1.0\" byte_order=\"LittleEndian\" header_type=\"UInt64\">\n"
                + "<PolyData>\n"
                + "<Piece NumberOfPoints=\"4\" NumberOfVerts=\"0\" NumberOfLines=\"0\" NumberOfStrips=\"0\" "
                + "NumberOfPolys=\"2\">\n"
                + "<Points>\n"
                + "<DataArray type=\"Float32\" Name=\"Points\" NumberOfComponents=\"3\" format=\"ascii\">\n"
                + "0.0 0.0 0.0\n1.0 0.0 0.0\n1.0 1.0 0.0\n0.0 1.0 0.0\n</DataArray>\n"
                + "</Points>\n"
                + "<Polys>\n"
                + "<DataArray type=\"Int64\" Name=\"connectivity\" format=\"ascii\">\n"
                + "0 1 2\n0 2 3\n</DataArray>\n"
                + "<DataArray type=\"Int64\" Name=\"offsets\" format=\"ascii\">\n3\n6\n</DataArray>\n"
                + "</Polys>\n</Piece>\n</PolyData>\n</VTKFile>\n";
        assertEquals(expected, text);
    }

    /**
     * Checks that the base64 data of an XML file is the header followed by the little endian data.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenXmlBase64_encodesHeaderAndData() throws Exception {
        final var text = text(write(squareReader(), VTKStorageMode.XML_BASE64));

        final var marker = "Name=\"Points\" NumberOfComponents=\"3\" format=\"binary\">\n";
        final var start = text.indexOf(marker) + marker.length();
        final var encoded = text.substring(start, text.indexOf('\n', start));
        final var decoded = ByteBuffer.wrap(Base64.getDecoder().decode(encoded)).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(HEADER_BYTES + SQUARE_BYTES, decoded.remaining());
        assertEquals(SQUARE_BYTES, decoded.getLong());
        for (final var value : SQUARE) {
            assertEquals(value, decoded.getFloat());
        }
        assertTrue(text.contains("Name=\"offsets\" format=\"binary\">"));
        assertFalse(text.contains("AppendedData"));
    }

    /**
     * Checks the offsets and bytes of the appended raw data.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenXmlRaw_appendsArraysAtTheirOffsets() throws Exception {
        final var bytes = write(squareReader(), VTKStorageMode.XML_RAW);

        final var text = new String(bytes, StandardCharsets.ISO_8859_1);
        final var second = HEADER_BYTES + SQUARE_BYTES;
        final var third = second + HEADER_BYTES + CONNECTIVITY_BYTES;
        assertTrue(text.contains("Name=\"Points\" NumberOfComponents=\"3\" format=\"appended\" offset=\"0\"/>"));
        assertTrue(text.contains("Name=\"connectivity\" format=\"appended\" offset=\"" + second + "\"/>"));
        assertTrue(text.contains("Name=\"offsets\" format=\"appended\" offset=\"" + third + "\"/>"));

        final var marker = "<AppendedData encoding=\"raw\">\n_";
        final var start = text.indexOf(marker) + marker.length();
        final var buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        buffer.position(start);
        assertEquals(SQUARE_BYTES, buffer.getLong());
        assertEquals(SQUARE[0], buffer.getFloat());
        buffer.position(start + second);
        assertEquals(CONNECTIVITY_BYTES, buffer.getLong());
        assertArrayEquals(new long[]{0, 1, 2, 0, 2, 3}, longs(buffer, SQUARE_TRIANGLES.length));
        assertEquals(start + third, buffer.position());
        assertEquals(OFFSETS_BYTES, buffer.getLong());
        assertArrayEquals(new long[]{3, 6}, longs(buffer, 2));
        assertTrue(text.endsWith("\n</AppendedData>\n</VTKFile>\n"));
    }

    /**
     * Checks points, lines and triangles together in a legacy file, with the vertices of each chunk shifted.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenPointsLinesAndTriangles_writesThreeKindsOfCells() throws Exception {
        final var points = chunk(PrimitiveType.POINTS, new float[]{7, 7, 7}, null);
        final var lines = chunk(PrimitiveType.LINES, SQUARE, new int[]{0, 1, 1, 2});
        final var triangles = chunk(PrimitiveType.TRIANGLES, SQUARE, SQUARE_TRIANGLES);

        final var writer = new VTKWriter(createReader(points, lines, triangles), new ByteArrayOutputStream());
        final var output = new ByteArrayOutputStream();
        final var tested = new VTKWriter(createReader(points, lines, triangles), output);
        tested.setStorageMode(VTKStorageMode.LEGACY_ASCII);
        tested.write();

        final var text = text(output.toByteArray());
        assertTrue(text.contains("POINTS 9 float\n7.0 7.0 7.0\n"));
        assertTrue(text.endsWith("VERTICES 1 2\n1 0\nLINES 2 6\n2 1 2\n2 2 3\nPOLYGONS 2 8\n3 5 6 7\n3 5 7 8\n"));
        assertTrue(tested.getLostFeatures().isEmpty());
        assertTrue(writer.isReady());
    }

    /**
     * Checks the cells of an XML file with points, lines and triangles.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenXmlPointsLinesAndTriangles_writesVertsLinesAndPolys() throws Exception {
        final var points = chunk(PrimitiveType.POINTS, new float[]{7, 7, 7}, null);
        final var lines = chunk(PrimitiveType.LINES, SQUARE, new int[]{0, 1, 1, 2});
        final var triangles = chunk(PrimitiveType.TRIANGLES, SQUARE, SQUARE_TRIANGLES);

        final var text = text(write(createReader(points, lines, triangles), VTKStorageMode.XML_ASCII));

        assertTrue(text.contains("NumberOfPoints=\"9\" NumberOfVerts=\"1\" NumberOfLines=\"2\" "
                + "NumberOfStrips=\"0\" NumberOfPolys=\"2\""));
        assertTrue(text.contains("<Verts>\n<DataArray type=\"Int64\" Name=\"connectivity\" format=\"ascii\">\n0\n"
                + "</DataArray>\n<DataArray type=\"Int64\" Name=\"offsets\" format=\"ascii\">\n1\n</DataArray>\n"
                + "</Verts>\n"));
        assertTrue(text.contains("<Lines>\n<DataArray type=\"Int64\" Name=\"connectivity\" format=\"ascii\">\n1 2\n"
                + "2 3\n</DataArray>\n<DataArray type=\"Int64\" Name=\"offsets\" format=\"ascii\">\n2\n4\n"));
        assertTrue(text.contains("5 6 7\n5 7 8\n"));
    }

    /**
     * Checks a point cloud in legacy ASCII.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenPointCloud_writesVertices() throws Exception {
        final var text = text(write(createReader(chunk(PrimitiveType.POINTS, SQUARE, null)),
                VTKStorageMode.LEGACY_ASCII));

        assertTrue(text.contains("POINTS 4 float\n"));
        assertTrue(text.endsWith("VERTICES 4 8\n1 0\n1 1\n1 2\n1 3\n"));
    }

    /**
     * Checks normals, texture coordinates, colors and attributes of several components in a legacy file.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenPointDataOfSeveralComponents_writesLegacyArrays() throws Exception {
        final var chunk = chunk(PrimitiveType.TRIANGLES, SQUARE, SQUARE_TRIANGLES);
        chunk.setNormalsData(new float[]{0, 0, 1, 0, 0, 1, 0, 0, 1, 0, 0, 1});
        chunk.setTextureCoordinatesData(new float[]{0, 0, 1, 0, 1, 1, 0, 1});
        chunk.setColorComponents(RGB);
        chunk.setColorData(new short[]{255, 0, 0, 0, 255, 0, 0, 0, 255, 1, 2, 3});
        chunk.addVertexAttribute(new VertexAttribute("scalar", 1, new float[]{1, 2, 3, 4}));
        chunk.addVertexAttribute(new VertexAttribute("vec", RGB, new float[]{1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12}));
        final var big = new float[SQUARE_VERTICES * FIELD_COMPONENTS];
        Arrays.fill(big, 2);
        chunk.addVertexAttribute(new VertexAttribute("big", FIELD_COMPONENTS, big));

        final var text = text(write(createReader(chunk), VTKStorageMode.LEGACY_ASCII));

        final var data = text.substring(text.indexOf("POINT_DATA"));
        assertTrue(data.startsWith("POINT_DATA 4\nNORMALS Normals float\n0.0 0.0 1.0\n"));
        assertTrue(data.contains("TEXTURE_COORDINATES TextureCoordinates 2 float\n0.0 0.0\n1.0 0.0\n"));
        assertTrue(data.contains("SCALARS RGB unsigned_char 3\nLOOKUP_TABLE default\n255 0 0\n0 255 0\n"));
        assertTrue(data.contains("SCALARS scalar float 1\nLOOKUP_TABLE default\n1.0\n2.0\n3.0\n4.0\n"));
        assertTrue(data.contains("SCALARS vec float 3\nLOOKUP_TABLE default\n1.0 2.0 3.0\n4.0 5.0 6.0\n"));
        assertTrue(data.contains("FIELD FieldData 1\nbig 5 4 float\n2.0 2.0 2.0 2.0 2.0\n"));
    }

    /**
     * Checks that colors with alpha are named {@code RGBA} and have 4 components in an XML file.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenTransparentColorsAndXml_writesRgba() throws Exception {
        final var chunk = chunk(PrimitiveType.TRIANGLES, SQUARE, SQUARE_TRIANGLES);
        chunk.setColorComponents(RGBA);
        chunk.setColorData(new short[]{255, 0, 0, 128, 0, 255, 0, 255, 0, 0, 255, 255, 1, 2, 3, 255});
        chunk.setNormalsData(new float[]{0, 0, 1, 0, 0, 1, 0, 0, 1, 0, 0, 1});
        chunk.setTextureCoordinatesData(new float[]{0, 0, 1, 0, 1, 1, 0, 1});

        final var text = text(write(createReader(chunk), VTKStorageMode.XML_ASCII));

        assertTrue(text.contains("<PointData Normals=\"Normals\" TCoords=\"TextureCoordinates\">\n"));
        assertTrue(text.contains("<DataArray type=\"UInt8\" Name=\"RGBA\" NumberOfComponents=\"4\" "
                + "format=\"ascii\">\n255 0 0 128\n0 255 0 255\n"));
        assertTrue(text.contains("Name=\"TextureCoordinates\" NumberOfComponents=\"2\""));
    }

    /**
     * Checks that missing normals and colors in some chunks are completed.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenSomeChunksLackData_completesThem() throws Exception {
        final var first = chunk(PrimitiveType.TRIANGLES, SQUARE, SQUARE_TRIANGLES);
        first.setColorComponents(RGB);
        first.setColorData(new short[]{1, 2, 3, 1, 2, 3, 1, 2, 3, 1, 2, 3});
        final var second = chunk(PrimitiveType.TRIANGLES, new float[]{5, 5, 5, 6, 5, 5, 6, 6, 5}, null);

        final var text = text(write(createReader(first, second), VTKStorageMode.LEGACY_ASCII));

        assertTrue(text.contains("POINTS 7 float\n"));
        assertTrue(text.contains("1 2 3\n255 255 255\n255 255 255\n255 255 255\n"));
        assertTrue(text.contains("3 4 5 6\n"));
    }

    /**
     * Checks that names of attributes are percent-encoded in legacy files.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenLegacyAndNamesToEscape_percentEncodesNames() throws Exception {
        final var chunk = chunk(PrimitiveType.TRIANGLES, SQUARE, SQUARE_TRIANGLES);
        chunk.addVertexAttribute(new VertexAttribute("a b<&\"\u00e9", 1, new float[]{1, 2, 3, 4}));

        final var text = text(write(createReader(chunk), VTKStorageMode.LEGACY_ASCII));

        assertTrue(text.contains("SCALARS a%20b%3C%26%22%C3%A9 float 1\n"));
    }

    /**
     * Checks that names of attributes are escaped in XML files.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenXmlAndNamesToEscape_escapesNames() throws Exception {
        final var chunk = chunk(PrimitiveType.TRIANGLES, SQUARE, SQUARE_TRIANGLES);
        chunk.addVertexAttribute(new VertexAttribute("a b<>&\"'\n\r\t", 1, new float[]{1, 2, 3, 4}));

        final var text = text(write(createReader(chunk), VTKStorageMode.XML_ASCII));

        assertTrue(text.contains("Name=\"a b&lt;&gt;&amp;&quot;&apos;&#10;&#13;&#9;\""));
    }

    /**
     * Checks that a legacy file is version 5.1 with 64-bit offsets and connectivity when it is wide.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenWideCellsInAscii_writesVersion51() throws Exception {
        final var output = new ByteArrayOutputStream();
        final var writer = mock(VTKWriter.class, withSettings().useConstructor(squareReader(), output)
                .defaultAnswer(CALLS_REAL_METHODS));
        doReturn(true).when(writer).usesWideCells(any());
        writer.setStorageMode(VTKStorageMode.LEGACY_ASCII);

        writer.write();

        final var expected = SQUARE_LEGACY_ASCII.replace("3.0", "5.1").substring(0,
                SQUARE_LEGACY_ASCII.indexOf("POLYGONS")) + "POLYGONS 3 6\nOFFSETS vtktypeint64\n0\n3\n6\n"
                + "CONNECTIVITY vtktypeint64\n0 1 2\n0 2 3\n";
        assertEquals(expected, text(output.toByteArray()));
    }

    /**
     * Checks that wide cells are 64-bit big endian values in a legacy binary file.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenWideCellsInBinary_writes64BitValues() throws Exception {
        final var output = new ByteArrayOutputStream();
        final var writer = mock(VTKWriter.class, withSettings().useConstructor(squareReader(), output)
                .defaultAnswer(CALLS_REAL_METHODS));
        doReturn(true).when(writer).usesWideCells(any());

        writer.write();

        final var bytes = output.toByteArray();
        final var tail = "OFFSETS vtktypeint64\n";
        final var text = new String(bytes, StandardCharsets.ISO_8859_1);
        assertTrue(text.startsWith("# vtk DataFile Version 5.1\n"));
        assertTrue(text.contains("POLYGONS 3 6\n" + tail));
        final var buffer = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN);
        buffer.position(text.indexOf(tail) + tail.length());
        assertArrayEquals(new long[]{0, 3, 6}, longs(buffer, RGB));
        assertEquals('\n', buffer.get());
    }

    /**
     * Checks when version 5.1 is needed.
     */
    @Test
    void needsWideCells_whenSizeOrIndexDoNotFit_returnsTrue() {
        final var max = (long) Integer.MAX_VALUE;

        assertFalse(VTKWriter.needsWideCells(max, 0, 0, max / 4));
        assertTrue(VTKWriter.needsWideCells(max + 1, 0, 0, 0));
        assertTrue(VTKWriter.needsWideCells(1, max / 2 + 1, 0, 0));
        assertTrue(VTKWriter.needsWideCells(1, 0, max / 3 + 1, 0));
        assertTrue(VTKWriter.needsWideCells(1, 0, 0, max / 4 + 1));
    }

    /**
     * Checks the features that are lost: names, and in strict mode failure.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenNameOrMaterial_reportsLostFeatures() throws Exception {
        final var chunk = chunk(PrimitiveType.TRIANGLES, SQUARE, SQUARE_TRIANGLES);
        chunk.setName("named");
        final var listener = mock(GeometryWriterListener.class);
        final var writer = new VTKWriter(createReader(chunk), new ByteArrayOutputStream(), listener);

        writer.write();

        assertTrue(writer.getLostFeatures().contains(GeometryFeature.NAMES));
        verify(listener).onFeatureLost(writer, GeometryFeature.NAMES);
    }

    /**
     * Checks that strict mode fails with a lost feature.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenStrictAndName_throwsLostDataException() throws Exception {
        final var chunk = chunk(PrimitiveType.TRIANGLES, SQUARE, SQUARE_TRIANGLES);
        chunk.setName("named");
        final var writer = new VTKWriter(createReader(chunk), new ByteArrayOutputStream());
        writer.setStrict(true);

        assertThrows(LostDataException.class, writer::write);
    }

    /**
     * Checks that a file is written with the default mode of its name and progress is notified.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenVtpFile_writesRawXmlAndNotifiesProgress() throws Exception {
        final var file = folder.resolve("output.vtp").toFile();
        final var listener = mock(GeometryWriterListener.class);
        final var writer = new VTKWriter(squareReader(), file, listener);

        writer.write();

        assertTrue(new String(Files.readAllBytes(file.toPath()), StandardCharsets.ISO_8859_1)
                .contains("<AppendedData encoding=\"raw\">"));
        verify(listener).onWriteProgressChange(writer, 1.0f);
    }

    /**
     * Checks the held features.
     *
     * @throws Exception if something fails.
     */
    @Test
    void getHeldFeatures_whenCalled_containsEverythingVtkHolds() throws Exception {
        final var held = new VTKWriter(createReader(), new ByteArrayOutputStream()).getHeldFeatures();

        assertTrue(held.contains(GeometryFeature.POINTS));
        assertTrue(held.contains(GeometryFeature.LINES));
        assertTrue(held.contains(GeometryFeature.NORMALS));
        assertTrue(held.contains(GeometryFeature.VERTEX_COLORS));
        assertTrue(held.contains(GeometryFeature.COLOR_ALPHA));
        assertTrue(held.contains(GeometryFeature.TEXTURE_COORDINATES));
        assertTrue(held.contains(GeometryFeature.EXTRA_ATTRIBUTES));
        assertFalse(held.contains(GeometryFeature.NAMES));
    }

    /**
     * Checks that a simplifier reduces the triangles written.
     *
     * @throws Exception if writing or reading fails.
     */
    @Test
    void write_whenSimplifierIsSet_writesFewerTriangles() throws Exception {
        final var file = folder.resolve("simplified.vtk").toFile();
        try (var output = Files.newOutputStream(file.toPath())) {
            final var writer = new VTKWriter(SimplifierTestData.reader(SimplifierTestData.grid(0.0f)), output);
            writer.setSimplifier(SimplifierTestData.simplifier());
            writer.write();
        }

        final var triangles = SimplifierTestData.triangles(new VTKReader(file));
        assertTrue(triangles > 0 && triangles < SimplifierTestData.GRID_TRIANGLES, String.valueOf(triangles));
    }

    /**
     * Writes a mesh to a stream.
     *
     * @param reader reader of the mesh.
     * @param mode   storage mode.
     * @return written bytes.
     * @throws Exception if something fails.
     */
    private static byte[] write(final GeometryReader reader, final VTKStorageMode mode) throws Exception {
        final var output = new ByteArrayOutputStream();
        final var writer = new VTKWriter(reader, output);
        writer.setStorageMode(mode);
        writer.write();
        return output.toByteArray();
    }

    /**
     * Gets bytes as UTF-8 text.
     *
     * @param bytes bytes.
     * @return text.
     */
    private static String text(final byte[] bytes) {
        return new String(bytes, StandardCharsets.UTF_8);
    }

    /**
     * Reads 64-bit values.
     *
     * @param buffer buffer.
     * @param count  number of values.
     * @return values.
     */
    private static long[] longs(final ByteBuffer buffer, final int count) {
        final var result = new long[count];
        for (var i = 0; i < count; i++) {
            result[i] = buffer.getLong();
        }
        return result;
    }

    /**
     * Creates a reader of the square made of two triangles.
     *
     * @return reader.
     * @throws Exception if something fails.
     */
    private static GeometryReader squareReader() throws Exception {
        return createReader(chunk(PrimitiveType.TRIANGLES, SQUARE, SQUARE_TRIANGLES));
    }

    /**
     * Creates a chunk.
     *
     * @param type    primitive type.
     * @param coords  coordinates.
     * @param indices indices, or null.
     * @return chunk.
     */
    private static DataChunk chunk(final PrimitiveType type, final float[] coords, final int[] indices) {
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(coords.clone());
        chunk.setPrimitiveType(type);
        if (indices != null) {
            chunk.setIndicesData(indices.clone());
        }
        return chunk;
    }

    /**
     * Creates a reader that returns the given chunks.
     *
     * @param chunks chunks to be returned.
     * @return mocked reader.
     * @throws Exception if something fails.
     */
    private static GeometryReader createReader(final DataChunk... chunks) throws Exception {
        final var reader = mock(GeometryReader.class,
                withSettings().useConstructor().defaultAnswer(CALLS_REAL_METHODS));
        doReturn(true).when(reader).isReady();
        final var iterator = mock(DataChunkIterator.class);
        final var index = new int[1];
        when(iterator.hasNext()).thenAnswer(invocation -> index[0] < chunks.length);
        when(iterator.next()).thenAnswer(invocation -> chunks[index[0]++]);
        doReturn(iterator).when(reader).read();
        return reader;
    }
}
