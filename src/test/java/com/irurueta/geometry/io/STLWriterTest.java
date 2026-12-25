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

import com.irurueta.algebra.Matrix;
import com.irurueta.geometry.ProjectiveTransformation3D;
import com.irurueta.geometry.io.internal.binary.BinaryV3Writer;
import com.irurueta.statistics.UniformRandomizer;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;


import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * Unit tests for {@link STLWriter}.
 */
class STLWriterTest {

    /**
     * Seed of the randomisers.
     */
    private static final long SEED = 2026L;

    /**
     * Tolerance to compare floats.
     */
    private static final float ABSOLUTE_ERROR = 1e-6f;

    /**
     * Number of facets that does not fit in the buffer of the writer.
     */
    private static final int MANY_FACETS = 3000;

    /**
     * Size of the header and facet count of a binary file.
     */
    private static final int BINARY_PREAMBLE_SIZE = 84;

    /**
     * Offset of the facet count of a binary file.
     */
    private static final int COUNT_OFFSET = 80;

    /**
     * Size of a facet of a binary file.
     */
    private static final int FACET_SIZE = 50;

    /**
     * Number of coordinates of a triangle.
     */
    private static final int TRIANGLE_VALUES = 9;

    /**
     * Mask to read an unsigned attribute.
     */
    private static final int ATTRIBUTE_MASK = 0xffff;

    /**
     * Number of floats of a facet: normal and three vertices.
     */
    private static final int FACET_FLOATS = 12;

    /**
     * Size of the matrix of a transformation.
     */
    private static final int MATRIX_SIZE = 4;

    /**
     * Number of colour components.
     */
    private static final int RGB = 3;

    /**
     * Name of the output file.
     */
    private static final String OUTPUT_NAME = "output.stl";

    /**
     * Name of the source file.
     */
    private static final String SOURCE_NAME = "source.bin";

    /**
     * Name of the first chunk.
     */
    private static final String FIRST_NAME = "first";

    /**
     * Name of the second chunk.
     */
    private static final String SECOND_NAME = "second";

    /**
     * Attribute bytes of a facet coloured with red 255, green 0 and blue 0.
     */
    private static final int RED_ATTRIBUTE = 0xFC00;

    /**
     * Attribute bytes of a facet coloured with red 123 (quantised to 15), green 0 and blue 255 (quantised to 31).
     */
    private static final int MIXED_ATTRIBUTE = 0xBC1F;

    /**
     * Attribute bytes of a facet coloured with red 100 (quantised to 12), which reads back as 99.
     */
    private static final int LOSSY_ATTRIBUTE = 0xB000;

    /**
     * Coordinates of the triangle used by most tests.
     */
    private static final float[] TRIANGLE = {0.0f, 0.0f, 0.0f, 1.0f, 0.0f, 0.0f, 0.0f, 1.0f, 0.0f};

    /**
     * Coordinates of a square made of two triangles.
     */
    private static final float[] SQUARE = {0.0f, 0.0f, 0.0f, 1.0f, 0.0f, 0.0f, 0.0f, 1.0f, 0.0f, 1.0f, 1.0f, 0.0f};

    /**
     * Folder where files are created.
     */
    @TempDir
    private Path folder;

    /**
     * Checks that the constructors with a file keep their arguments and use default properties.
     *
     * @throws Exception if something fails.
     */
    @Test
    void constructor_whenFile_hasDefaultProperties() throws Exception {
        final var output = folder.resolve(OUTPUT_NAME).toFile();
        final var listener = mock(GeometryWriterListener.class);
        try (var reader = readerOf(triangle(null))) {
            final var writer = new STLWriter(reader, output);
            assertSame(output, writer.getFile());
            assertNull(writer.getStream());
            assertNull(writer.getListener());
            assertTrue(writer.isReady());
            assertEquals(STLWriter.DEFAULT_ASCII_ENABLED, writer.isAsciiEnabled());
            assertEquals(STLWriter.DEFAULT_FACET_COLORS_ENABLED, writer.isFacetColorsEnabled());
            assertNull(writer.getTemporaryFolder());
            assertFalse(writer.isLocked());

            final var withListener = new STLWriter(reader, output, listener);
            assertSame(listener, withListener.getListener());
            assertSame(output, withListener.getFile());
        }
    }

    /**
     * Checks that the constructors with a stream keep their arguments.
     *
     * @throws Exception if something fails.
     */
    @Test
    void constructor_whenStream_hasNoFile() throws Exception {
        final var stream = new ByteArrayOutputStream();
        final var listener = mock(GeometryWriterListener.class);
        try (var reader = readerOf(triangle(null))) {
            final var writer = new STLWriter(reader, stream);
            assertNull(writer.getFile());
            assertSame(stream, writer.getStream());
            assertTrue(writer.isReady());

            final var withListener = new STLWriter(reader, stream, listener);
            assertSame(listener, withListener.getListener());
            assertSame(stream, withListener.getStream());
        }
    }

    /**
     * Checks that a writer is not ready without a reader or without output.
     *
     * @throws Exception if something fails.
     */
    @Test
    void isReady_whenReaderOrOutputIsMissing_returnsFalse() throws Exception {
        try (var reader = readerOf(triangle(null))) {
            assertFalse(new STLWriter(reader, (File) null).isReady());
            assertFalse(new STLWriter(reader, (OutputStream) null).isReady());
        }
        assertFalse(new STLWriter(null, folder.resolve(OUTPUT_NAME).toFile()).isReady());
    }

    /**
     * Checks that properties can be changed.
     *
     * @throws Exception if something fails.
     */
    @Test
    void setters_whenNotLocked_changeProperties() throws Exception {
        try (var reader = readerOf(triangle(null))) {
            final var writer = new STLWriter(reader, folder.resolve(OUTPUT_NAME).toFile());
            writer.setAsciiEnabled(true);
            writer.setFacetColorsEnabled(true);
            writer.setTemporaryFolder(folder.toFile());

            assertTrue(writer.isAsciiEnabled());
            assertTrue(writer.isFacetColorsEnabled());
            assertEquals(folder.toFile(), writer.getTemporaryFolder());
        }
    }

    /**
     * Checks that properties cannot be changed while writing.
     *
     * @throws Exception if something fails.
     */
    @Test
    void setters_whenLocked_throwLockedException() throws Exception {
        final var listener = mock(GeometryWriterListener.class);
        final var writerHolder = new STLWriter[1];
        doAnswer(invocation -> {
            final var writer = writerHolder[0];
            assertTrue(writer.isLocked());
            assertThrows(LockedException.class, () -> writer.setAsciiEnabled(true));
            assertThrows(LockedException.class, () -> writer.setFacetColorsEnabled(true));
            assertThrows(LockedException.class, () -> writer.setTemporaryFolder(null));
            return null;
        }).when(listener).onWriteStart(any());

        try (var reader = readerOf(triangle(null))) {
            writerHolder[0] = new STLWriter(reader, folder.resolve(OUTPUT_NAME).toFile(), listener);
            writerHolder[0].write();
            assertFalse(writerHolder[0].isLocked());
        }
        verify(listener).onWriteEnd(any());
    }

    /**
     * Checks that a writer without output cannot write.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenNotReady_throwsNotReadyException() throws Exception {
        try (var reader = readerOf(triangle(null))) {
            final var writer = new STLWriter(reader, (File) null);
            assertThrows(NotReadyException.class, writer::write);
        }
    }

    /**
     * Checks that the material library of an OBJ source is found without a listener, so every material feature is
     * reported as lost.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenObjSourceWithLibraryAndNoListener_reportsMaterialFeatures() throws Exception {
        Files.writeString(folder.resolve("lib.mtl"), "newmtl mat\nKd 0.8 0.2 0.2\n");
        final var source = folder.resolve("source.obj");
        Files.writeString(source, "mtllib lib.mtl\nusemtl mat\nv 0 0 0\nv 1 0 0\nv 0 1 0\nf 1 2 3\n");

        try (var reader = GeometryReader.create(source.toFile())) {
            final var writer = new STLWriter(reader, folder.resolve(OUTPUT_NAME).toFile());
            writer.write();

            assertEquals(EnumSet.of(GeometryFeature.MATERIALS, GeometryFeature.MATERIAL_NAMES),
                    writer.getLostFeatures());
        }
    }

    /**
     * Checks that a missing material library of an OBJ source is reported as lost materials.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenObjSourceWithMissingLibraryAndNoListener_reportsMaterials() throws Exception {
        final var source = folder.resolve("source.obj");
        Files.writeString(source, "mtllib missing.mtl\nv 0 0 0\nv 1 0 0\nv 0 1 0\nf 1 2 3\n");

        try (var reader = GeometryReader.create(source.toFile())) {
            final var writer = new STLWriter(reader, folder.resolve(OUTPUT_NAME).toFile());
            writer.write();

            assertEquals(EnumSet.of(GeometryFeature.MATERIALS), writer.getLostFeatures());
        }
    }

    /**
     * Checks that the output cannot be the file read by the reader.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenOutputIsReaderFile_throwsIOException() throws Exception {
        final var source = writeStl(triangle(null), false, false);
        try (var reader = GeometryReader.create(source)) {
            final var writer = new STLWriter(reader, source);
            assertThrows(IOException.class, writer::write);
            assertFalse(writer.isLocked());
        }
    }

    /**
     * Checks the layout of a binary file: header, little-endian count and facet.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenBinary_writesHeaderCountAndFacets() throws Exception {
        final var output = writeStl(triangle(null), false, false);

        final var bytes = Files.readAllBytes(output.toPath());
        assertEquals(BINARY_PREAMBLE_SIZE + FACET_SIZE, bytes.length);
        final var header = new String(bytes, 0, COUNT_OFFSET, StandardCharsets.ISO_8859_1);
        assertFalse(header.startsWith("solid"));
        assertFalse(header.contains("COLOR="));
        assertFalse(header.contains("MATERIAL="));

        final var buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(1, buffer.getInt(COUNT_OFFSET));
        final var floats = new float[FACET_FLOATS];
        for (var i = 0; i < floats.length; i++) {
            floats[i] = buffer.getFloat(BINARY_PREAMBLE_SIZE + i * Float.BYTES);
        }
        final var expected = new float[]{0.0f, 0.0f, 1.0f, 0.0f, 0.0f, 0.0f, 1.0f, 0.0f, 0.0f, 0.0f, 1.0f, 0.0f};
        assertArrayEquals(expected, floats, 0.0f);
        assertEquals(0, buffer.getShort(BINARY_PREAMBLE_SIZE + 48));
    }

    /**
     * Checks that a file written in binary or ASCII is detected and read back with the same triangles.
     *
     * @param ascii true to write ASCII.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void write_whenIndexedMesh_roundTripsAndIsDetected(final boolean ascii) throws Exception {
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(SQUARE.clone());
        chunk.setIndicesData(new int[]{0, 1, 2, 1, 3, 2});
        chunk.setPrimitiveType(PrimitiveType.TRIANGLES);

        final var output = writeStl(chunk, ascii, false);

        try (var reader = GeometryReader.create(output)) {
            assertInstanceOf(STLReader.class, reader);
            assertEquals(GeometryFormat.STL, reader.getGeometryFormat());
            final var triangles = triangles(readAll(reader));
            assertEquals(2, triangles.size());
            assertArrayEquals(new float[]{0, 0, 0, 1, 0, 0, 0, 1, 0}, triangles.get(0), ABSOLUTE_ERROR);
            assertArrayEquals(new float[]{1, 0, 0, 1, 1, 0, 0, 1, 0}, triangles.get(1), ABSOLUTE_ERROR);
        }
    }

    /**
     * Checks that chunks without indices use consecutive vertices.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenChunkHasNoIndices_usesConsecutiveVertices() throws Exception {
        final var output = writeStl(triangle(null), false, false);

        try (var reader = GeometryReader.create(output)) {
            final var triangles = triangles(readAll(reader));
            assertEquals(1, triangles.size());
            assertArrayEquals(TRIANGLE, triangles.getFirst(), ABSOLUTE_ERROR);
        }
    }

    /**
     * Checks that writing to a file and to a stream gives the same bytes.
     *
     * @param ascii true to write ASCII.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void write_whenFileAndStream_giveSameBytes(final boolean ascii) throws Exception {
        final var chunk = triangle(FIRST_NAME);
        final var fileOutput = writeStl(chunk, ascii, false);

        final var stream = new ByteArrayOutputStream();
        try (var reader = readerOf(chunk)) {
            final var writer = new STLWriter(reader, stream);
            writer.setAsciiEnabled(ascii);
            writer.write();
        }

        assertArrayEquals(Files.readAllBytes(fileOutput.toPath()), stream.toByteArray());
    }

    /**
     * Checks that a stream is not closed and the temporary file is deleted from its folder.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenBinaryStream_deletesTemporaryFile() throws Exception {
        final var temporary = Files.createDirectory(folder.resolve("temporary"));
        final var stream = mock(OutputStream.class);
        try (var reader = readerOf(triangle(null))) {
            final var writer = new STLWriter(reader, stream);
            writer.setTemporaryFolder(temporary.toFile());
            writer.write();
        }

        verify(stream, never()).close();
        try (var files = Files.list(temporary)) {
            assertEquals(0, files.count());
        }
    }

    /**
     * Checks that the temporary file is deleted also after a failure.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenBinaryStreamFails_deletesTemporaryFile() throws Exception {
        final var temporary = Files.createDirectory(folder.resolve("temporary"));
        try (var reader = readerOf(triangle(FIRST_NAME))) {
            final var writer = new STLWriter(reader, new ByteArrayOutputStream());
            writer.setTemporaryFolder(temporary.toFile());
            writer.setStrict(true);
            assertThrows(LostDataException.class, writer::write);
            assertFalse(writer.isLocked());
        }

        try (var files = Files.list(temporary)) {
            assertEquals(0, files.count());
        }
    }

    /**
     * Checks that more facets than the buffer holds are written and counted.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenManyFacets_patchesCount() throws Exception {
        final var randomizer = new UniformRandomizer(new Random(SEED));
        final var coords = new float[MANY_FACETS * TRIANGLE_VALUES];
        for (var i = 0; i < coords.length; i++) {
            coords[i] = randomizer.nextFloat(-1.0f, 1.0f);
        }
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(coords);
        chunk.setPrimitiveType(PrimitiveType.TRIANGLES);

        final var output = writeStl(chunk, false, false);

        assertEquals((long) BINARY_PREAMBLE_SIZE + (long) MANY_FACETS * FACET_SIZE, output.length());
        try (var reader = GeometryReader.create(output)) {
            final var triangles = triangles(readAll(reader));
            assertEquals(MANY_FACETS, triangles.size());
            assertArrayEquals(Arrays.copyOfRange(coords, coords.length - TRIANGLE_VALUES, coords.length),
                    triangles.getLast(), ABSOLUTE_ERROR);
        }
    }

    /**
     * Checks that binary files hold no names and ASCII files hold a solid for each name.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenNames_asciiKeepsThemAndBinaryReportsThem() throws Exception {
        final var first = triangle(FIRST_NAME);
        final var second = triangle(SECOND_NAME);

        final var ascii = writeStl(true, false, false, first, second);
        try (var reader = GeometryReader.create(ascii)) {
            final var chunks = readAll(reader);
            assertEquals(List.of(FIRST_NAME, SECOND_NAME), chunks.stream().map(DataChunk::getName).toList());
        }
        final var text = Files.readString(ascii.toPath());
        assertTrue(text.startsWith("solid first\n"));
        assertTrue(text.contains("endsolid first\nsolid second\n"));
        assertTrue(text.endsWith("endsolid second\n"));

        final var listener = mock(GeometryWriterListener.class);
        final var binary = folder.resolve("binary.stl").toFile();
        try (var reader = readerOf(first, second)) {
            final var writer = new STLWriter(reader, binary, listener);
            writer.write();
            assertEquals(EnumSet.of(GeometryFeature.NAMES), writer.getLostFeatures());
        }
        verify(listener, times(1)).onFeatureLost(any(), eq(GeometryFeature.NAMES));
    }

    /**
     * Checks that chunks with the same name, or none, share a solid, and control characters are removed.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenAsciiNamesRepeatOrHaveControlCharacters_groupsAndSanitizes() throws Exception {
        final var output = writeStl(true, false, false, triangle("a\nb"), triangle("a\nb"), triangle(null),
                triangle(null));

        final var text = Files.readString(output.toPath());
        final var lines = Arrays.asList(text.split("\n"));
        assertEquals(1, lines.stream().filter("solid a b"::equals).count());
        assertEquals(1, lines.stream().filter("endsolid a b"::equals).count());
        assertTrue(text.contains("endsolid a b\nsolid\n"));
        assertTrue(text.endsWith("endsolid\n"));
    }

    /**
     * Checks that an empty mesh gives a valid file.
     *
     * @param ascii true to write ASCII.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void write_whenEmptyMesh_writesEmptyFile(final boolean ascii) throws Exception {
        final var output = writeStl(ascii, false, false);

        if (ascii) {
            assertEquals("solid\nendsolid\n", Files.readString(output.toPath()));
        } else {
            final var bytes = Files.readAllBytes(output.toPath());
            assertEquals(BINARY_PREAMBLE_SIZE, bytes.length);
            assertEquals(0, ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).getInt(COUNT_OFFSET));
        }
    }

    /**
     * Checks that facets with equal non-zero normals keep them, without reporting anything.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenNormalsAreEqual_keepsThem() throws Exception {
        final var chunk = triangle(null);
        final var normal = new float[]{0.0f, 0.6f, 0.8f};
        chunk.setNormalsData(new float[]{0.0f, 0.6f, 0.8f, 0.0f, 0.6f, 0.8f, 0.0f, 0.6f, 0.8f});

        final var output = writeStl(chunk, false, false);

        try (var reader = GeometryReader.create(output)) {
            final var read = readAll(reader).getFirst();
            assertArrayEquals(normal, Arrays.copyOf(read.getNormalsData(), RGB), ABSOLUTE_ERROR);
        }
    }

    /**
     * Checks that smooth normals are replaced by the normal of the facet and reported.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenNormalsDiffer_usesCrossProductAndReports() throws Exception {
        final var chunk = triangle(null);
        chunk.setNormalsData(new float[]{0.0f, 0.0f, 1.0f, 0.0f, 1.0f, 0.0f, 1.0f, 0.0f, 0.0f});

        final var lost = lostWhenWriting(false, false, chunk);

        assertEquals(EnumSet.of(GeometryFeature.NORMALS), lost);
        final var output = folder.resolve(OUTPUT_NAME).toFile();
        try (var reader = GeometryReader.create(output)) {
            final var read = readAll(reader).getFirst();
            assertArrayEquals(new float[]{0.0f, 0.0f, 1.0f},
                    Arrays.copyOf(read.getNormalsData(), RGB), ABSOLUTE_ERROR);
        }
    }

    /**
     * Checks that missing or zero normals are computed without reporting a loss.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenNormalsAreMissingOrZero_computesThemWithoutReport() throws Exception {
        final var zero = triangle(null);
        zero.setNormalsData(new float[TRIANGLE_VALUES]);

        assertTrue(lostWhenWriting(false, false, triangle(null)).isEmpty());
        assertTrue(lostWhenWriting(false, false, zero).isEmpty());
        try (var reader = GeometryReader.create(folder.resolve(OUTPUT_NAME).toFile())) {
            final var read = readAll(reader).getFirst();
            assertArrayEquals(new float[]{0.0f, 0.0f, 1.0f},
                    Arrays.copyOf(read.getNormalsData(), RGB), ABSOLUTE_ERROR);
        }
    }

    /**
     * Checks that a degenerate facet gets a zero normal.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenFacetIsDegenerate_writesZeroNormal() throws Exception {
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(new float[]{0, 0, 0, 1, 1, 1, 2, 2, 2});
        chunk.setPrimitiveType(PrimitiveType.TRIANGLES);

        final var output = writeStl(chunk, false, false);

        final var buffer = ByteBuffer.wrap(Files.readAllBytes(output.toPath())).order(ByteOrder.LITTLE_ENDIAN);
        for (var i = 0; i < RGB; i++) {
            assertEquals(0.0f, buffer.getFloat(BINARY_PREAMBLE_SIZE + i * Float.BYTES), 0.0f);
        }
    }

    /**
     * Checks that colours that are stored exactly are written using the VisCAM convention and read back.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenFacetColorsEnabled_writesAttributeAndReadsBack() throws Exception {
        final var uniform = new DataChunk();
        uniform.setVerticesCoordinatesData(TRIANGLE.clone());
        uniform.setPrimitiveType(PrimitiveType.TRIANGLES);
        uniform.setColorData(new short[]{255, 0, 0, 255, 0, 0, 255, 0, 0});

        assertTrue(lostWhenWriting(false, true, uniform).isEmpty());
        assertEquals(RED_ATTRIBUTE, attributeOfFirstFacet(folder.resolve(OUTPUT_NAME)));
        try (var reader = GeometryReader.create(folder.resolve(OUTPUT_NAME).toFile())) {
            final var read = readAll(reader).getFirst();
            assertArrayEquals(new short[]{255, 0, 0, 255, 0, 0, 255, 0, 0}, read.getColorData());
        }

        final var mixed = new DataChunk();
        mixed.setVerticesCoordinatesData(TRIANGLE.clone());
        mixed.setPrimitiveType(PrimitiveType.TRIANGLES);
        mixed.setColorData(new short[]{123, 0, 255, 123, 0, 255, 123, 0, 255});
        assertTrue(lostWhenWriting(false, true, mixed).isEmpty());
        assertEquals(MIXED_ATTRIBUTE, attributeOfFirstFacet(folder.resolve(OUTPUT_NAME)));
    }

    /**
     * Checks that colours that change when stored are reported, and the stored value is the quantised one.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenColorChangesWhenStored_reportsLoss() throws Exception {
        final var lossy = new DataChunk();
        lossy.setVerticesCoordinatesData(TRIANGLE.clone());
        lossy.setPrimitiveType(PrimitiveType.TRIANGLES);
        lossy.setColorData(new short[]{100, 0, 0, 100, 0, 0, 100, 0, 0});
        assertEquals(EnumSet.of(GeometryFeature.VERTEX_COLORS), lostWhenWriting(false, true, lossy));
        assertEquals(LOSSY_ATTRIBUTE, attributeOfFirstFacet(folder.resolve(OUTPUT_NAME)));

        final var different = new DataChunk();
        different.setVerticesCoordinatesData(TRIANGLE.clone());
        different.setPrimitiveType(PrimitiveType.TRIANGLES);
        different.setColorData(new short[]{255, 0, 0, 0, 0, 0, 255, 0, 0});
        assertEquals(EnumSet.of(GeometryFeature.VERTEX_COLORS), lostWhenWriting(false, true, different));
    }

    /**
     * Checks that colours are reported as lost when the option is off, and for ASCII files, and not written.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenColorsAreNotEnabledOrAscii_reportsLossAndWritesZero() throws Exception {
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(TRIANGLE.clone());
        chunk.setPrimitiveType(PrimitiveType.TRIANGLES);
        chunk.setColorData(new short[]{255, 0, 0, 255, 0, 0, 255, 0, 0});

        assertEquals(EnumSet.of(GeometryFeature.VERTEX_COLORS), lostWhenWriting(false, false, chunk));
        assertEquals(0, attributeOfFirstFacet(folder.resolve(OUTPUT_NAME)));
        assertEquals(EnumSet.of(GeometryFeature.VERTEX_COLORS), lostWhenWriting(true, true, chunk));
    }

    /**
     * Checks that chunks without colours write a zero attribute even when colours are enabled.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenColorsEnabledButChunkHasNone_writesZero() throws Exception {
        assertTrue(lostWhenWriting(false, true, triangle(null)).isEmpty());
        assertEquals(0, attributeOfFirstFacet(folder.resolve(OUTPUT_NAME)));
    }

    /**
     * Checks that data that STL cannot hold is reported.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenChunkHasDataThatStlCannotHold_reportsIt() throws Exception {
        final var chunk = triangle(null);
        chunk.setTextureCoordinatesData(new float[]{0, 0, 1, 0, 0, 1});
        chunk.setSecondTextureCoordinatesData(new float[]{0, 0, 1, 0, 0, 1});
        chunk.setFloatColorData(new float[TRIANGLE_VALUES]);
        chunk.addVertexAttribute(new VertexAttribute("intensity", 1, new float[]{1, 2, 3}));

        assertEquals(EnumSet.of(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.SECOND_TEXTURE_COORDINATES,
                        GeometryFeature.FLOAT_COLORS, GeometryFeature.EXTRA_ATTRIBUTES),
                lostWhenWriting(false, false, chunk));
    }

    /**
     * Checks that points and lines are skipped and reported.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenPointsAndLines_skipsAndReportsThem() throws Exception {
        final var points = new DataChunk();
        points.setVerticesCoordinatesData(TRIANGLE.clone());
        points.setPrimitiveType(PrimitiveType.POINTS);
        final var lines = new DataChunk();
        lines.setVerticesCoordinatesData(new float[]{0, 0, 0, 1, 0, 0});
        lines.setPrimitiveType(PrimitiveType.LINES);

        final var listener = mock(GeometryWriterListener.class);
        final var output = folder.resolve(OUTPUT_NAME).toFile();
        try (var reader = readerOf(points, triangle(null), lines)) {
            final var writer = new STLWriter(reader, output, listener);
            writer.write();
            assertEquals(EnumSet.of(GeometryFeature.POINTS, GeometryFeature.LINES), writer.getLostFeatures());
        }

        verify(listener).onFeatureLost(any(), eq(GeometryFeature.POINTS));
        verify(listener).onFeatureLost(any(), eq(GeometryFeature.LINES));
        assertEquals(BINARY_PREAMBLE_SIZE + FACET_SIZE, output.length());
    }

    /**
     * Checks that a strict writer fails with the first lost feature.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenStrictAndFeatureIsLost_throwsLostDataException() throws Exception {
        final var points = new DataChunk();
        points.setVerticesCoordinatesData(TRIANGLE.clone());
        points.setPrimitiveType(PrimitiveType.POINTS);

        try (var reader = readerOf(points)) {
            final var writer = new STLWriter(reader, folder.resolve(OUTPUT_NAME).toFile());
            writer.setStrict(true);
            final var error = assertThrows(LostDataException.class, writer::write);
            assertEquals(GeometryFeature.POINTS, error.getFeature());
            assertFalse(writer.isLocked());
        }
    }

    /**
     * Checks that a strict writer succeeds when nothing is lost.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenStrictAndNothingIsLost_writes() throws Exception {
        try (var reader = readerOf(triangle(null))) {
            final var writer = new STLWriter(reader, folder.resolve(OUTPUT_NAME).toFile());
            writer.setStrict(true);
            writer.write();
            assertTrue(writer.getLostFeatures().isEmpty());
        }
    }

    /**
     * Checks that a transform with a reflection is applied, flipping the winding so that normals still point outwards,
     * and is not reported.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenTransformReflects_appliesItAndKeepsOrientation() throws Exception {
        final var matrix = new Matrix(MATRIX_SIZE, MATRIX_SIZE);
        matrix.setElementAt(0, 0, -1.0);
        matrix.setElementAt(1, 1, 1.0);
        matrix.setElementAt(2, 2, 1.0);
        matrix.setElementAt(MATRIX_SIZE - 1, MATRIX_SIZE - 1, 1.0);
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(TRIANGLE.clone());
        chunk.setIndicesData(new int[]{0, 1, 2});
        chunk.setPrimitiveType(PrimitiveType.TRIANGLES);
        chunk.setTransform(new ProjectiveTransformation3D(matrix));

        assertTrue(lostWhenWriting(false, false, chunk).isEmpty());

        try (var reader = GeometryReader.create(folder.resolve(OUTPUT_NAME).toFile())) {
            final var read = readAll(reader);
            final var triangle = triangles(read).getFirst();
            assertArrayEquals(new float[]{0, 0, 0, 0, 1, 0, -1, 0, 0}, triangle, ABSOLUTE_ERROR);
            assertEquals(1.0f, read.getFirst().getNormalsData()[2], ABSOLUTE_ERROR);
        }
    }

    /**
     * Checks that the reader is released after a failure so the writer can be used again.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenCalledTwice_writesAgain() throws Exception {
        try (var reader = readerOf(triangle(null))) {
            final var writer = new STLWriter(reader, folder.resolve(OUTPUT_NAME).toFile());
            writer.write();
            final var first = Files.readAllBytes(folder.resolve(OUTPUT_NAME));
            writer.write();
            assertArrayEquals(first, Files.readAllBytes(folder.resolve(OUTPUT_NAME)));
        }
    }

    /**
     * Checks that texture files are ignored.
     *
     * @throws Exception if something fails.
     */
    @Test
    void processTextureFile_whenCalled_doesNothing() throws Exception {
        try (var reader = readerOf(triangle(null))) {
            final var writer = new STLWriter(reader, folder.resolve(OUTPUT_NAME).toFile());
            writer.processTextureFile(new Texture(0), folder.resolve("missing.jpg").toFile());
            assertNotNull(writer);
        }
    }

    /**
     * Checks that a simplifier reduces the triangles written.
     *
     * @throws Exception if writing or reading fails.
     */
    @Test
    void write_whenSimplifierIsSet_writesFewerTriangles() throws Exception {
        final var file = folder.resolve("simplified.stl").toFile();
        try (var output = Files.newOutputStream(file.toPath())) {
            final var writer = new STLWriter(SimplifierTestData.reader(SimplifierTestData.grid(0.0f)), output);
            writer.setSimplifier(SimplifierTestData.simplifier());
            writer.write();
        }

        final var triangles = SimplifierTestData.triangles(new STLReader(file));
        assertTrue(triangles > 0 && triangles < SimplifierTestData.GRID_TRIANGLES, String.valueOf(triangles));
    }

    /**
     * Creates a chunk with one triangle and no indices.
     *
     * @param name name of the chunk, or null.
     * @return created chunk.
     */
    private static DataChunk triangle(final String name) {
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(TRIANGLE.clone());
        chunk.setPrimitiveType(PrimitiveType.TRIANGLES);
        if (name != null) {
            chunk.setName(name);
        }
        return chunk;
    }

    /**
     * Creates a binary reader that returns the given chunks.
     *
     * @param chunks chunks to be returned.
     * @return reader, which must be closed.
     * @throws Exception if something fails.
     */
    private GeometryReader readerOf(final DataChunk... chunks) throws Exception {
        final var source = folder.resolve(SOURCE_NAME).toFile();
        try (var writer = new BinaryV3Writer(source, ByteOrder.LITTLE_ENDIAN, false)) {
            for (final var chunk : chunks) {
                writer.writeChunk(chunk);
            }
            writer.finish();
        }
        return new BinaryReader(source);
    }

    /**
     * Writes chunks to an STL file.
     *
     * @param chunk       chunk to write.
     * @param ascii       true to write ASCII.
     * @param facetColors true to write facet colours.
     * @return output file.
     * @throws Exception if something fails.
     */
    private File writeStl(final DataChunk chunk, final boolean ascii, final boolean facetColors) throws Exception {
        return writeStl(ascii, facetColors, false, chunk);
    }

    /**
     * Writes chunks to an STL file.
     *
     * @param ascii       true to write ASCII.
     * @param facetColors true to write facet colours.
     * @param strict      true to be strict.
     * @param chunks      chunks to write.
     * @return output file.
     * @throws Exception if something fails.
     */
    private File writeStl(final boolean ascii, final boolean facetColors, final boolean strict,
                          final DataChunk... chunks) throws Exception {
        final var output = folder.resolve(OUTPUT_NAME).toFile();
        try (var reader = readerOf(chunks)) {
            final var writer = new STLWriter(reader, output);
            writer.setAsciiEnabled(ascii);
            writer.setFacetColorsEnabled(facetColors);
            writer.setStrict(strict);
            writer.write();
        }
        return output;
    }

    /**
     * Writes a chunk to an STL file and gets the lost features.
     *
     * @param ascii       true to write ASCII.
     * @param facetColors true to write facet colours.
     * @param chunk       chunk to write.
     * @return lost features.
     * @throws Exception if something fails.
     */
    private EnumSet<GeometryFeature> lostWhenWriting(final boolean ascii, final boolean facetColors,
                                                 final DataChunk chunk) throws Exception {
        final var output = folder.resolve(OUTPUT_NAME).toFile();
        try (var reader = readerOf(chunk)) {
            final var writer = new STLWriter(reader, output);
            writer.setAsciiEnabled(ascii);
            writer.setFacetColorsEnabled(facetColors);
            writer.write();
            final var result = EnumSet.noneOf(GeometryFeature.class);
            result.addAll(writer.getLostFeatures());
            return result;
        }
    }

    /**
     * Reads the attribute bytes of the first facet of a binary file.
     *
     * @param file binary STL file.
     * @return unsigned attribute bytes.
     * @throws IOException if the file cannot be read.
     */
    private static int attributeOfFirstFacet(final Path file) throws IOException {
        final var buffer = ByteBuffer.wrap(Files.readAllBytes(file)).order(ByteOrder.LITTLE_ENDIAN);
        return buffer.getShort(BINARY_PREAMBLE_SIZE + FACET_SIZE - 2) & ATTRIBUTE_MASK;
    }

    /**
     * Reads every chunk.
     *
     * @param reader reader to read.
     * @return chunks.
     * @throws Exception if something fails.
     */
    private static List<DataChunk> readAll(final GeometryReader reader) throws Exception {
        final var result = new ArrayList<DataChunk>();
        final var iterator = reader.read();
        while (iterator.hasNext()) {
            result.add(iterator.next());
        }
        return result;
    }

    /**
     * Gets the coordinates of every triangle of the chunks.
     *
     * @param chunks chunks read.
     * @return list of 9 coordinates for each triangle.
     */
    private static List<float[]> triangles(final List<DataChunk> chunks) {
        final var result = new ArrayList<float[]>();
        for (final var chunk : chunks) {
            final var coords = chunk.getVerticesCoordinatesData();
            final var indices = chunk.getIndicesData();
            final var count = (indices != null ? indices.length : coords.length / RGB) / RGB;
            for (var t = 0; t < count; t++) {
                final var triangle = new float[TRIANGLE_VALUES];
                for (var k = 0; k < RGB; k++) {
                    final var vertex = indices != null ? indices[t * RGB + k] : t * RGB + k;
                    System.arraycopy(coords, vertex * RGB, triangle, k * RGB, RGB);
                }
                result.add(triangle);
            }
        }
        return result;
    }
}
