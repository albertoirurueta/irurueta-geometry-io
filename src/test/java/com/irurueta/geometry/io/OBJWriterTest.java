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

import com.irurueta.geometry.io.internal.core.TestTransformations;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;


import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;

/**
 * Unit tests for {@link OBJWriter}.
 */
class OBJWriterTest {

    /**
     * Name of the OBJ file with materials and textures.
     */
    private static final String TEXTURED_OBJ = "M1112.obj";

    /**
     * Name of the material library of the OBJ file with materials and textures.
     */
    private static final String TEXTURED_MTL = "M1112.mtl";

    /**
     * Name of the image used by the OBJ file with materials and textures.
     */
    private static final String TEXTURE_IMAGE = "hierronegro.jpg";

    /**
     * Name of the generated OBJ file.
     */
    private static final String OUT_OBJ = "out.obj";

    /**
     * Name of a chunk.
     */
    private static final String NAME = "wall";

    /**
     * Name of another chunk.
     */
    private static final String OTHER_NAME = "floor";

    /**
     * Name of a material.
     */
    private static final String MATERIAL_NAME = "wood";

    /**
     * Name of a material library.
     */
    private static final String LIBRARY_NAME = "library.mtl";

    /**
     * Identifier of the textures.
     */
    private static final int TEXTURE_ID = 3;

    /**
     * Number of vertices of a triangle.
     */
    private static final int TRIANGLE_VERTICES = 3;

    /**
     * Number of components of an RGB color.
     */
    private static final int RGB_COMPONENTS = 3;

    /**
     * Number of color values of a triangle with colors with alpha.
     */
    private static final int RGBA_VALUES = 12;

    /**
     * Number of texture coordinates values of a triangle.
     */
    private static final int UV_VALUES = 6;

    /**
     * Number of chunks of the files with two triangles, which have one triangle each.
     */
    private static final int TWO_TRIANGLES = 2;

    /**
     * Largest value of a color component.
     */
    private static final short MAX_COLOR = 255;

    /**
     * Value of a color component.
     */
    private static final short COLOR = 128;

    /**
     * Value of a color component that reads back from text.
     */
    private static final short LOW_COLOR = 51;

    /**
     * Translation applied by transforms.
     */
    private static final double TRANSLATION = 10.0;

    /**
     * Text of the single triangle.
     */
    private static final String TRIANGLE_VERTICES_TEXT = "v 0.0 0.0 0.0\nv 1.0 0.0 0.0\nv 0.0 1.0 0.0\n";

    /**
     * Name of an image in a folder.
     */
    private static final String NESTED_IMAGE = "textures/wood.png";

    /**
     * Contents of an image.
     */
    private static final String IMAGE_CONTENTS = "image";

    /**
     * Contents of an image of another mesh.
     */
    private static final String OTHER_IMAGE_CONTENTS = "another image";

    /**
     * Temporary folder.
     */
    @TempDir
    private Path folder;

    /**
     * Checks the constructor that writes to a file.
     */
    @Test
    void constructor_whenFile_keepsArguments() {
        final var reader = mock(GeometryReader.class);
        final var file = new File(OUT_OBJ);
        final var writer = new OBJWriter(reader, file);

        assertSame(file, writer.getFile());
        assertNull(writer.getStream());
        assertNull(writer.getListener());
        assertTrue(writer.isReady());
        assertFalse(writer.isVertexColorsEnabled());
        assertTrue(writer.isTextureCopyEnabled());
        assertEquals("out.mtl", writer.getMaterialLibraryName());
    }

    /**
     * Checks the constructor that writes to a file and has a listener.
     */
    @Test
    void constructor_whenFileAndListener_keepsArguments() {
        final var listener = mock(GeometryWriterListener.class);
        final var writer = new OBJWriter(mock(GeometryReader.class), new File(OUT_OBJ), listener);

        assertSame(listener, writer.getListener());
        assertTrue(writer.isReady());
    }

    /**
     * Checks the constructor that writes to a stream.
     */
    @Test
    void constructor_whenStream_keepsArguments() {
        final var stream = new ByteArrayOutputStream();
        final var writer = new OBJWriter(mock(GeometryReader.class), stream);

        assertNull(writer.getFile());
        assertSame(stream, writer.getStream());
        assertTrue(writer.isReady());
        assertEquals(OBJWriter.DEFAULT_STREAM_LIBRARY_NAME, writer.getMaterialLibraryName());
    }

    /**
     * Checks the constructor that writes to a stream and has a listener.
     */
    @Test
    void constructor_whenStreamAndListener_keepsArguments() {
        final var listener = mock(OBJWriterListener.class);
        final var writer = new OBJWriter(mock(GeometryReader.class), new ByteArrayOutputStream(), listener);

        assertSame(listener, writer.getListener());
        assertTrue(writer.isReady());
    }

    /**
     * Checks that a writer without reader or output is not ready.
     */
    @Test
    void isReady_whenReaderOrOutputIsMissing_returnsFalse() {
        assertFalse(new OBJWriter(null, new File(OUT_OBJ)).isReady());
        assertFalse(new OBJWriter(mock(GeometryReader.class), (File) null).isReady());
        assertFalse(new OBJWriter(mock(GeometryReader.class), (OutputStream) null).isReady());
    }

    /**
     * Checks that properties can be set.
     *
     * @throws LockedException never happens.
     */
    @Test
    void setters_whenNotLocked_setProperties() throws LockedException {
        final var writer = new OBJWriter(mock(GeometryReader.class), new File(OUT_OBJ));

        writer.setVertexColorsEnabled(true);
        writer.setTextureCopyEnabled(false);
        writer.setMaterialLibraryName(LIBRARY_NAME);

        assertTrue(writer.isVertexColorsEnabled());
        assertFalse(writer.isTextureCopyEnabled());
        assertEquals(LIBRARY_NAME, writer.getMaterialLibraryName());

        writer.setMaterialLibraryName(null);
        assertEquals("out.mtl", writer.getMaterialLibraryName());
    }

    /**
     * Checks that invalid library names are rejected.
     */
    @Test
    void setMaterialLibraryName_whenInvalid_throwsIllegalArgumentException() {
        final var writer = new OBJWriter(mock(GeometryReader.class), new File(OUT_OBJ));

        assertThrows(IllegalArgumentException.class, () -> writer.setMaterialLibraryName(" "));
        assertThrows(IllegalArgumentException.class, () -> writer.setMaterialLibraryName("a/b.mtl"));
        assertThrows(IllegalArgumentException.class, () -> writer.setMaterialLibraryName("a\\b.mtl"));
        assertThrows(IllegalArgumentException.class, () -> writer.setMaterialLibraryName("a\nb.mtl"));
    }

    /**
     * Checks that the default library name is derived from the name of the file, without line breaks.
     */
    @Test
    void getMaterialLibraryName_whenFile_derivesNameFromFile() {
        assertEquals("model.mtl", new OBJWriter(mock(GeometryReader.class), new File("model.v2.obj"))
                .getMaterialLibraryName().replace("model.v2", "model"));
        assertEquals("noext.mtl", new OBJWriter(mock(GeometryReader.class),
                new File("noext")).getMaterialLibraryName());
        assertEquals("a_b.mtl", new OBJWriter(mock(GeometryReader.class),
                new File("a\nb.obj")).getMaterialLibraryName());
        assertEquals("materials.mtl", new OBJWriter(mock(GeometryReader.class), new File("")).getMaterialLibraryName());
    }

    /**
     * Checks that properties cannot be changed while writing and that the writer is unlocked afterwards.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void setters_whenWriting_throwLockedException() throws Exception {
        final var failures = new ArrayList<Class<?>>();
        final var writer = createWriter(out(), List.of(triangle()), w -> {
            try {
                w.setVertexColorsEnabled(true);
            } catch (final LockedException e) {
                failures.add(e.getClass());
            }
            try {
                w.setTextureCopyEnabled(true);
            } catch (final LockedException e) {
                failures.add(e.getClass());
            }
            try {
                w.setMaterialLibraryName(null);
            } catch (final LockedException e) {
                failures.add(e.getClass());
            }
            assertTrue(w.isLocked());
        });

        writer.write();

        assertEquals(TRIANGLE_VERTICES, failures.size());
        assertFalse(writer.isLocked());
    }

    /**
     * Checks that a writer that is not ready cannot write.
     */
    @Test
    void write_whenNotReady_throwsNotReadyException() {
        final var writer = new OBJWriter(null, new File(OUT_OBJ));

        assertThrows(NotReadyException.class, writer::write);
    }

    /**
     * Checks the text of a triangle with every attribute that OBJ holds.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenTriangle_writesVerticesTexturesNormalsAndFace() throws Exception {
        final var chunk = triangle();
        chunk.setTextureCoordinatesData(new float[]{0.0f, 0.0f, 1.0f, 0.0f, 0.0f, 1.0f});
        chunk.setNormalsData(new float[]{0.0f, 0.0f, 1.0f, 0.0f, 0.0f, 1.0f, 0.0f, 0.0f, 1.0f});
        final var out = out();
        final var writer = createWriter(out, List.of(chunk), null);

        writer.write();

        assertEquals(TRIANGLE_VERTICES_TEXT + "vt 0.0 0.0\nvt 1.0 0.0\nvt 0.0 1.0\n"
                + "vn 0.0 0.0 1.0\nvn 0.0 0.0 1.0\nvn 0.0 0.0 1.0\nf 1/1/1 2/2/2 3/3/3\n", read(out));
        assertTrue(writer.getLostFeatures().isEmpty());
    }

    /**
     * Checks the face formats of a triangle with only normals and the global offsets of several chunks.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenSeveralChunks_offsetsIndicesOfEachKindSeparately() throws Exception {
        final var first = triangle();
        first.setTextureCoordinatesData(new float[]{0.0f, 0.0f, 1.0f, 0.0f, 0.0f, 1.0f});
        final var second = triangle();
        second.setNormalsData(new float[]{0.0f, 0.0f, 1.0f, 0.0f, 0.0f, 1.0f, 0.0f, 0.0f, 1.0f});
        second.setIndicesData(new int[]{2, 1, 0});
        final var third = triangle();
        third.setIndicesData(new int[]{0, 2, 1});
        final var fourth = triangle();
        fourth.setTextureCoordinatesData(new float[]{0.0f, 0.0f, 1.0f, 0.0f, 0.0f, 1.0f});
        final var out = out();

        createWriter(out, List.of(first, second, third, fourth), null).write();

        final var text = read(out);
        assertTrue(text.contains("f 1/1 2/2 3/3\n"));
        assertTrue(text.contains("f 6//3 5//2 4//1\n"));
        assertTrue(text.contains("f 7 9 8\n"));
        assertTrue(text.contains("f 10/4 11/5 12/6\n"));
    }

    /**
     * Checks that a triangle without indices uses consecutive vertices.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenNoIndices_usesConsecutiveVertices() throws Exception {
        final var chunk = triangle();
        chunk.setIndicesData(null);
        chunk.setPrimitiveType(PrimitiveType.TRIANGLES);
        final var out = out();

        createWriter(out, List.of(chunk), null).write();

        assertEquals(TRIANGLE_VERTICES_TEXT + "f 1 2 3\n", read(out));
    }

    /**
     * Checks that groups are written when the name changes and that a bare group is written for no name.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenNamesChange_writesGroups() throws Exception {
        final var named = triangle();
        named.setName(NAME);
        final var same = triangle();
        same.setName(NAME);
        final var unnamed = triangle();
        final var other = triangle();
        other.setName(OTHER_NAME + "\n");
        final var out = out();

        createWriter(out, List.of(named, same, unnamed, other), null).write();

        final var lines = read(out).lines().filter(line -> line.startsWith("g")).toList();
        assertEquals(List.of("g " + NAME, "g", "g " + OTHER_NAME + "_"), lines);
    }

    /**
     * Checks that vertex colors are reported as lost and not written by default.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenColorsAndNotEnabled_reportsThemLost() throws Exception {
        final var chunk = coloredTriangle(RGB_COMPONENTS);
        final var out = out();
        final var writer = createWriter(out, List.of(chunk), null);

        writer.write();

        assertEquals(TRIANGLE_VERTICES_TEXT + "f 1 2 3\n", read(out));
        assertEquals(EnumSet.of(GeometryFeature.VERTEX_COLORS), writer.getLostFeatures());
    }

    /**
     * Checks that vertex colors are written when enabled, with text that reads back as the same value.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenColorsEnabled_writesColors() throws Exception {
        final var chunk = coloredTriangle(RGB_COMPONENTS);
        final var out = out();
        final var writer = createWriter(out, List.of(chunk), null);
        writer.setVertexColorsEnabled(true);

        writer.write();

        final var text = read(out);
        final var line = text.lines().filter(l -> l.startsWith("v ")).toList().getFirst();
        final var parts = line.split(" ");
        assertEquals(RGB_COMPONENTS + RGB_COMPONENTS + 1, parts.length);
        assertEquals(COLOR, (short) (Float.parseFloat(parts[4]) * MAX_COLOR));
        assertEquals(LOW_COLOR, (short) (Float.parseFloat(parts[5]) * MAX_COLOR));
        assertEquals(MAX_COLOR, (short) (Float.parseFloat(parts[6]) * MAX_COLOR));
        assertTrue(writer.getLostFeatures().isEmpty());
    }

    /**
     * Checks that colors with alpha, float colors, second texture coordinates and extra attributes are lost.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenFeaturesObjCannotHold_reportsThemLost() throws Exception {
        final var chunk = coloredTriangle(RGB_COMPONENTS + 1);
        chunk.setColorData(new short[]{COLOR, COLOR, COLOR, 1, COLOR, COLOR, COLOR, 1, COLOR, COLOR, COLOR, 1});
        chunk.setFloatColorData(new float[RGBA_VALUES]);
        chunk.setSecondTextureCoordinatesData(new float[UV_VALUES]);
        chunk.addVertexAttribute(new VertexAttribute("attr", 1, new float[TRIANGLE_VERTICES]));
        final var writer = createWriter(out(), List.of(chunk), null);
        writer.write();

        assertEquals(EnumSet.of(GeometryFeature.VERTEX_COLORS, GeometryFeature.FLOAT_COLORS,
                GeometryFeature.COLOR_ALPHA,
                GeometryFeature.SECOND_TEXTURE_COORDINATES, GeometryFeature.EXTRA_ATTRIBUTES),
                writer.getLostFeatures());
    }

    /**
     * Checks that lines keep texture coordinates, while normals are lost.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenLines_writesLinesAndReportsNormalsLost() throws Exception {
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(new float[]{0.0f, 0.0f, 0.0f, 1.0f, 0.0f, 0.0f});
        chunk.setTextureCoordinatesData(new float[]{0.0f, 0.0f, 1.0f, 1.0f});
        chunk.setNormalsData(new float[]{0.0f, 0.0f, 1.0f, 0.0f, 0.0f, 1.0f});
        chunk.setPrimitiveType(PrimitiveType.LINES);
        final var out = out();
        final var writer = createWriter(out, List.of(chunk), null);

        writer.write();

        assertEquals("v 0.0 0.0 0.0\nv 1.0 0.0 0.0\nvt 0.0 0.0\nvt 1.0 1.0\nl 1/1 2/2\n", read(out));
        assertEquals(EnumSet.of(GeometryFeature.NORMALS), writer.getLostFeatures());
    }

    /**
     * Checks that points are written one by one, and that normals and texture coordinates are lost.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenPoints_writesPointsAndReportsNormalsAndTextureCoordinatesLost() throws Exception {
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(new float[]{0.0f, 0.0f, 0.0f, 1.0f, 0.0f, 0.0f});
        chunk.setTextureCoordinatesData(new float[]{0.0f, 0.0f, 1.0f, 1.0f});
        chunk.setNormalsData(new float[]{0.0f, 0.0f, 1.0f, 0.0f, 0.0f, 1.0f});
        final var out = out();
        final var writer = createWriter(out, List.of(chunk, triangle()), null);

        writer.write();

        final var text = read(out);
        assertTrue(text.startsWith("v 0.0 0.0 0.0\nv 1.0 0.0 0.0\np 1\np 2\n"));
        assertTrue(text.endsWith("f 3 4 5\n"));
        assertEquals(EnumSet.of(GeometryFeature.NORMALS, GeometryFeature.TEXTURE_COORDINATES),
                writer.getLostFeatures());
    }

    /**
     * Checks that the transform of a chunk is applied to the written coordinates and not to the chunk.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenTransform_writesTransformedCoordinatesWithoutChangingChunk() throws Exception {
        final var chunk = triangle();
        chunk.setTransform(TestTransformations.transformation(new double[]{1, 0, 0, TRANSLATION,
                0, 1, 0, 0,
                0, 0, 1, 0,
                0, 0, 0, 1}));
        final var out = out();
        final var writer = createWriter(out, List.of(chunk), null);

        writer.write();

        assertTrue(read(out).startsWith("v 10.0 0.0 0.0\nv 11.0 0.0 0.0\nv 10.0 1.0 0.0\n"));
        assertArrayEquals(new float[]{0.0f, 0.0f, 0.0f, 1.0f, 0.0f, 0.0f, 0.0f, 1.0f, 0.0f},
                chunk.getVerticesCoordinatesData());
        assertTrue(chunk.isTransformAvailable());
        assertTrue(writer.getLostFeatures().isEmpty());
    }

    /**
     * Checks that a chunk without vertices writes nothing.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenChunkWithoutVertices_writesNothing() throws Exception {
        final var out = out();

        createWriter(out, List.of(new DataChunk()), null).write();

        assertEquals("", read(out));
    }

    /**
     * Checks that an invalid chunk fails and leaves the writer unlocked.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenChunkIsInvalid_throwsGeometryDataExceptionAndUnlocks() throws Exception {
        final var chunk = triangle();
        chunk.setNormalsData(new float[TRIANGLE_VERTICES]);
        final var writer = createWriter(out(), List.of(chunk), null);

        assertThrows(GeometryDataException.class, writer::write);

        assertFalse(writer.isLocked());
    }

    /**
     * Checks that a failure of the reader is propagated and the writer is unlocked.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenReaderFails_throwsIoExceptionAndUnlocks() throws Exception {
        final var reader = mock(GeometryReader.class);
        doAnswer(invocation -> {
            throw new IOException("failure");
        }).when(reader).read();
        final var writer = new OBJWriter(reader, out());

        assertThrows(IOException.class, writer::write);

        assertFalse(writer.isLocked());
        verify(reader).abandonReading();
    }

    /**
     * Checks that strict writers fail when something is lost, and are unlocked afterwards.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenStrictAndFeatureLost_throwsLostDataExceptionAndUnlocks() throws Exception {
        final var writer = createWriter(out(), List.of(coloredTriangle(RGB_COMPONENTS)), null);
        writer.setStrict(true);

        final var exception = assertThrows(LostDataException.class, writer::write);

        assertEquals(GeometryFeature.VERTEX_COLORS, exception.getFeature());
        assertFalse(writer.isLocked());
    }

    /**
     * Checks that the listener is notified of every step.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenListener_notifiesIt() throws Exception {
        final var listener = mock(GeometryWriterListener.class);
        final var writer = createWriter(out(), List.of(coloredTriangle(RGB_COMPONENTS)), null);
        writer.setListener(listener);

        writer.write();

        verify(listener).onWriteStart(writer);
        verify(listener).onChunkAvailable(eq(writer), any());
        verify(listener).onFeatureLost(writer, GeometryFeature.VERTEX_COLORS);
        verify(listener).onWriteEnd(writer);
    }

    /**
     * Checks that the output cannot be the file read by the reader.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenOutputIsSourceFile_throwsIoException() throws Exception {
        final var source = TwoTrianglesTestFiles.create(folder, "obj");

        try (var reader = TwoTrianglesTestFiles.createReader(source)) {
            final var writer = new OBJWriter(reader, source);

            assertThrows(IOException.class, writer::write);
            assertFalse(writer.isLocked());
        }
    }

    /**
     * Checks round trips from every format.
     *
     * @param extension extension of the source file.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @ValueSource(strings = {"obj", "ply", "stl", "igb"})
    void write_whenSourceHasTwoTriangles_roundTripsGeometry(final String extension) throws Exception {
        final var source = TwoTrianglesTestFiles.create(folder, extension);
        final var out = folder.resolve("converted.obj").toFile();

        try (var reader = TwoTrianglesTestFiles.createReader(source)) {
            new OBJWriter(reader, out).write();
        }

        final var expected = chunksOf(source);
        final var actual = chunksOf(out);
        assertEquals(totalTriangles(expected), totalTriangles(actual));
        assertEquals(TWO_TRIANGLES, totalTriangles(actual));
        assertTrue(Files.readString(out.toPath()).lines().noneMatch(line -> line.startsWith("mtllib")));
        assertFalse(new File(folder.toFile(), "converted.mtl").exists());
    }

    /**
     * Checks a round trip of a file with materials and textures: the library and the image are written next to the
     * OBJ and read back.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenSourceHasMaterialsAndTextures_writesLibraryAndImage() throws Exception {
        final var source = copySourceFiles();
        final var target = Files.createDirectory(folder.resolve("target"));
        final var out = target.resolve(OUT_OBJ).toFile();

        try (var reader = new OBJReader(source)) {
            new OBJWriter(reader, out).write();
        }

        assertTrue(new File(target.toFile(), "out.mtl").exists());
        assertTrue(new File(target.toFile(), TEXTURE_IMAGE).exists());
        final var text = Files.readString(out.toPath());
        assertEquals(1, text.lines().filter(line -> line.startsWith("mtllib")).count());
        assertTrue(text.contains("mtllib out.mtl\n"));
        final var chunks = chunksOf(out);
        assertTrue(chunks.stream().anyMatch(chunk -> chunk.getMaterial() != null
                && chunk.getMaterial().isDiffuseTextureMapAvailable()));
        assertTrue(Files.readString(target.resolve("out.mtl")).contains("map_Kd " + TEXTURE_IMAGE));
    }

    /**
     * Checks that textures are not copied when copying is disabled, and that they are only referenced by name.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenTextureCopyDisabled_onlyReferencesTexture() throws Exception {
        final var source = copySourceFiles();
        final var target = Files.createDirectory(folder.resolve("target"));
        final var out = target.resolve(OUT_OBJ).toFile();

        try (var reader = new OBJReader(source)) {
            final var writer = new OBJWriter(reader, out);
            writer.setTextureCopyEnabled(false);
            writer.write();

            assertTrue(writer.getLostFeatures().isEmpty());
        }

        assertFalse(new File(target.toFile(), TEXTURE_IMAGE).exists());
        assertTrue(Files.readString(target.resolve("out.mtl")).contains("map_Kd " + TEXTURE_IMAGE));
    }

    /**
     * Checks that textures that are not copied keep the folder of their original name.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenTextureIsNotCopied_keepsFolderInReference() throws Exception {
        final var source = createNestedSource();
        final var out = folder.resolve("copy.obj").toFile();

        try (var reader = new OBJReader(source)) {
            final var writer = new OBJWriter(reader, out);
            writer.setTextureCopyEnabled(false);
            writer.write();
        }

        assertTrue(Files.readString(folder.resolve("copy.mtl")).contains("map_Kd " + NESTED_IMAGE + "\n"));
    }

    /**
     * Checks that images of other meshes in the output folder are neither overwritten nor deleted.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenOutputFolderHasOtherImages_keepsThem() throws Exception {
        final var source = createNestedSource();
        final var target = Files.createDirectory(folder.resolve("target"));
        final var used = Files.writeString(target.resolve("wood.png"), OTHER_IMAGE_CONTENTS);
        final var unused = Files.writeString(target.resolve("spare.png"), OTHER_IMAGE_CONTENTS);

        try (var reader = new OBJReader(source)) {
            new OBJWriter(reader, target.resolve(OUT_OBJ).toFile()).write();
        }

        assertEquals(OTHER_IMAGE_CONTENTS, Files.readString(used));
        assertEquals(OTHER_IMAGE_CONTENTS, Files.readString(unused));
        assertEquals(IMAGE_CONTENTS, Files.readString(target.resolve("wood_1.png")));
        assertFalse(Files.exists(target.resolve("spare_1.png")));
        assertTrue(Files.readString(target.resolve("out.mtl")).contains("map_Kd wood_1.png\n"));
    }

    /**
     * Checks that a call to write while writing fails without breaking the writing in progress.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenCalledWhileWriting_doesNotBreakWriting() throws Exception {
        final var source = createNestedSource();
        final var target = Files.createDirectory(folder.resolve("target"));
        final var listener = mock(GeometryWriterListener.class);
        doReturn(folder.resolve("nested.mtl").toFile()).when(listener).onMaterialFileRequested(any(), anyString());
        doAnswer(invocation -> {
            assertThrows(LockedException.class, invocation.<GeometryWriter>getArgument(0)::write);
            final var texture = invocation.<Texture>getArgument(1);
            texture.setValid(true);
            return folder.resolve(texture.getFileName()).toFile();
        }).when(listener).onValidateTexture(any(), any());

        try (var reader = new OBJReader(source)) {
            new OBJWriter(reader, target.resolve(OUT_OBJ).toFile(), listener).write();
        }

        verify(listener, atLeastOnce()).onValidateTexture(any(), any());
        assertTrue(Files.readString(target.resolve("out.mtl")).contains("map_Kd wood.png\n"));
        assertEquals(1, totalTriangles(chunksOf(target.resolve(OUT_OBJ).toFile())));
    }

    /**
     * Checks that the material library cannot overwrite the OBJ being written, whatever the case of its name.
     *
     * @param name name of the output and of its material library.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @ValueSource(strings = {OUT_OBJ, "OUT.obj"})
    void write_whenLibraryIsOutputFile_throwsIoExceptionBeforeWriting(final String name) throws Exception {
        final var out = out();
        final var writer = createWriter(out, List.of(triangle()), null);
        writer.setMaterialLibraryName(name);

        assertThrows(IOException.class, writer::write);

        assertFalse(out.exists());
        assertFalse(writer.isLocked());
    }

    /**
     * Checks that an output file whose name is the default one of its material library is rejected.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenOutputHasLibraryExtension_throwsIoException() throws Exception {
        final var out = folder.resolve(LIBRARY_NAME).toFile();

        assertThrows(IOException.class, createWriter(out, List.of(triangle()), null)::write);

        assertFalse(out.exists());
    }

    /**
     * Checks that the material library cannot overwrite the file read by the reader.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenLibraryIsReaderFile_throwsIoExceptionAndKeepsSource() throws Exception {
        final var source = createNestedSource();
        final var contents = read(source);

        try (var reader = new OBJReader(source)) {
            final var writer = new OBJWriter(reader, out());
            writer.setMaterialLibraryName(source.getName());

            assertThrows(IOException.class, writer::write);
        }

        assertEquals(contents, read(source));
        assertFalse(out().exists());
    }

    /**
     * Checks that a material library of the source cannot be overwritten.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenLibraryOverwritesSourceLibrary_throwsIoExceptionBeforeWriting() throws Exception {
        final var source = copySourceFiles();
        final var out = folder.resolve(OUT_OBJ).toFile();

        try (var reader = new OBJReader(source)) {
            final var writer = new OBJWriter(reader, out);
            writer.setMaterialLibraryName(TEXTURED_MTL);

            assertThrows(IOException.class, writer::write);

            assertFalse(writer.isLocked());
        }
        assertFalse(out.exists());
    }

    /**
     * Checks that the library of the source provided by a listener cannot be overwritten either.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenListenerProvidesLibraryThatWouldBeOverwritten_throwsIoException() throws Exception {
        final var source = copySourceFiles();
        final var out = folder.resolve(OUT_OBJ).toFile();
        final var listener = mock(GeometryWriterListener.class);
        doReturn(new File(folder.toFile(), TEXTURED_MTL)).when(listener).onMaterialFileRequested(any(), anyString());
        doAnswer(invocation -> {
            invocation.<Texture>getArgument(1).setValid(true);
            return new File(folder.toFile(), TEXTURE_IMAGE);
        }).when(listener).onValidateTexture(any(), any());

        try (var reader = new OBJReader(source)) {
            final var writer = new OBJWriter(reader, out, listener);
            writer.setMaterialLibraryName(TEXTURED_MTL);

            assertThrows(IOException.class, writer::write);
        }
    }

    /**
     * Checks that a source whose material library is missing loses its materials but is written.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenSourceLibraryIsMissing_reportsMaterialsLost() throws Exception {
        final var source = folder.resolve("missing.obj");
        Files.writeString(source, "mtllib missing.mtl\nv 0 0 0\nv 1 0 0\nv 0 1 0\nusemtl a\nf 1 2 3\n");
        final var out = folder.resolve(OUT_OBJ).toFile();

        try (var reader = new OBJReader(source.toFile())) {
            final var writer = new OBJWriter(reader, out);
            writer.write();

            assertTrue(writer.getLostFeatures().contains(GeometryFeature.MATERIALS));
        }
        assertFalse(Files.readString(out.toPath()).contains("mtllib"));
    }

    /**
     * Checks that a listener of a source can provide the material library of the source.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenListenerProvidesLibraryAndTexture_usesThem() throws Exception {
        final var source = copySourceFiles();
        final var target = Files.createDirectory(folder.resolve("target"));
        final var out = target.resolve(OUT_OBJ).toFile();
        final var listener = mock(GeometryWriterListener.class);
        doReturn(new File(folder.toFile(), TEXTURED_MTL)).when(listener).onMaterialFileRequested(any(), anyString());
        doAnswer(invocation -> {
            final var texture = invocation.<Texture>getArgument(1);
            texture.setValid(true);
            return new File(folder.toFile(), TEXTURE_IMAGE);
        }).when(listener).onValidateTexture(any(), any());

        try (var reader = new OBJReader(source)) {
            new OBJWriter(reader, out, listener).write();
        }

        assertTrue(new File(target.toFile(), TEXTURE_IMAGE).exists());
        assertTrue(new File(target.toFile(), "out.mtl").exists());
        verify(listener, atLeastOnce()).onDidValidateTexture(any(), any());
    }

    /**
     * Checks that textures that no material uses are not left in the output folder.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenTextureIsUnused_deletesCopiedImage() throws Exception {
        final var image = folder.resolve(TEXTURE_IMAGE);
        Files.copy(TestFiles.get("obj/" + TEXTURE_IMAGE).toPath(), image);
        final var target = Files.createDirectory(folder.resolve("target"));
        final var out = target.resolve(OUT_OBJ).toFile();
        final var listener = mock(GeometryWriterListener.class);
        doAnswer(invocation -> {
            invocation.<Texture>getArgument(1).setValid(true);
            return image.toFile();
        }).when(listener).onValidateTexture(any(), any());
        final var writer = createWriter(out, List.of(triangle()), w -> deliverTexture(w, new Texture(TEXTURE_IMAGE,
                TEXTURE_ID)));
        writer.setListener(listener);

        writer.write();

        assertFalse(new File(target.toFile(), TEXTURE_IMAGE).exists());
    }

    /**
     * Checks that materials of chunks are written, once, with the library name before the first material, and that a
     * chunk without material after others uses an empty one.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenMaterials_writesLibraryAndUsesMaterials() throws Exception {
        final var withMaterial = triangle();
        withMaterial.setMaterial(material());
        final var withSame = triangle();
        withSame.setMaterial(withMaterial.getMaterial());
        final var without = triangle();
        final var out = out();
        final var writer = createWriter(out, List.of(withMaterial, withSame, without), null);

        writer.write();

        final var text = read(out);
        final var lines = text.lines().toList();
        assertEquals(1, lines.stream().filter(line -> line.startsWith("mtllib")).count());
        assertEquals("mtllib out.mtl", lines.stream().filter(line -> line.startsWith("mtllib")).findFirst()
                .orElseThrow());
        assertEquals(2, lines.stream().filter(line -> line.startsWith("usemtl")).count());
        assertTrue(text.indexOf("mtllib") < text.indexOf("usemtl"));
        final var library = Files.readString(folder.resolve("out.mtl"));
        assertTrue(library.contains("newmtl " + MATERIAL_NAME));
        assertTrue(library.contains("Kd "));
        assertTrue(writer.getLostFeatures().isEmpty());
    }

    /**
     * Checks that materials of a stream are written to the stream of the listener, and that images are written to the
     * streams of the listener before the first byte of the OBJ.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenStreamAndListener_writesLibraryAndTexturesToListenerStreams() throws Exception {
        final var image = TestFiles.get("obj/" + TEXTURE_IMAGE);
        final var obj = new ByteArrayOutputStream();
        final var library = spy(new ByteArrayOutputStream());
        final var textureStream = spy(new ByteArrayOutputStream());
        final var objSizeAtTextureRequest = new AtomicReference<Integer>();
        final var listener = mock(OBJWriterListener.class);
        doReturn(library).when(listener).onMaterialLibraryRequested(any(), anyString());
        doAnswer(invocation -> {
            objSizeAtTextureRequest.set(obj.size());
            return textureStream;
        }).when(listener).onTextureRequested(any(), any(), anyString());
        doAnswer(invocation -> {
            invocation.<Texture>getArgument(1).setValid(true);
            return image;
        }).when(listener).onValidateTexture(any(), any());

        final var chunk = triangle();
        chunk.setMaterial(texturedMaterial());
        final var reader = readerOf(List.of(chunk), w -> deliverTexture(w, texture()));
        final var writer = new OBJWriter(reader.reader, obj, listener);
        reader.holder.set(writer);
        writer.setMaterialLibraryName(LIBRARY_NAME);

        writer.write();

        assertEquals(0, objSizeAtTextureRequest.get());
        assertEquals(Files.size(image.toPath()), textureStream.size());
        verify(textureStream).close();
        verify(library).close();
        final var libraryText = library.toString(StandardCharsets.UTF_8);
        assertTrue(libraryText.contains("map_Kd " + TEXTURE_IMAGE));
        assertTrue(obj.toString(StandardCharsets.UTF_8).contains("mtllib " + LIBRARY_NAME + "\n"));
        assertTrue(writer.getLostFeatures().isEmpty());
    }

    /**
     * Checks that a null stream for the library loses the materials, and a null stream for a texture only references
     * it.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenListenerReturnsNullStreams_reportsMaterialsLostAndReferencesTextures() throws Exception {
        final var obj = new ByteArrayOutputStream();
        final var listener = mock(OBJWriterListener.class);
        final var chunk = triangle();
        chunk.setMaterial(texturedMaterial());
        final var reader = readerOf(List.of(chunk), null);
        final var writer = new OBJWriter(reader.reader, obj, listener);
        reader.holder.set(writer);

        writer.write();

        assertFalse(obj.toString(StandardCharsets.UTF_8).contains("mtllib"));
        assertEquals(EnumSet.of(GeometryFeature.MATERIALS, GeometryFeature.TEXTURES), writer.getLostFeatures());
        verify(listener).onMaterialLibraryRequested(writer, "materials.mtl");
    }

    /**
     * Checks that a null stream for a texture keeps the reference by name.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenListenerReturnsNullTextureStream_keepsReference() throws Exception {
        final var image = TestFiles.get("obj/" + TEXTURE_IMAGE);
        final var library = new ByteArrayOutputStream();
        final var listener = mock(OBJWriterListener.class);
        doReturn(library).when(listener).onMaterialLibraryRequested(any(), anyString());
        doAnswer(invocation -> {
            invocation.<Texture>getArgument(1).setValid(true);
            return image;
        }).when(listener).onValidateTexture(any(), any());
        final var chunk = triangle();
        chunk.setMaterial(texturedMaterial());
        final var reader = readerOf(List.of(chunk), w -> deliverTexture(w, texture()));
        final var writer = new OBJWriter(reader.reader, new ByteArrayOutputStream(), listener);
        reader.holder.set(writer);

        writer.write();

        verify(listener).onTextureRequested(eq(writer), any(), eq(TEXTURE_IMAGE));
        assertTrue(library.toString(StandardCharsets.UTF_8).contains("map_Kd " + TEXTURE_IMAGE));
        assertTrue(writer.getLostFeatures().isEmpty());
    }

    /**
     * Checks that a stream without a listener of OBJ has no library, and that the stream is flushed but not closed.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenStreamWithoutListener_losesMaterialsAndKeepsStreamOpen() throws Exception {
        final var obj = spy(new ByteArrayOutputStream());
        final var chunk = triangle();
        chunk.setMaterial(material());
        final var reader = readerOf(List.of(chunk), null);
        final var writer = new OBJWriter(reader.reader, obj);
        reader.holder.set(writer);

        writer.write();

        assertEquals(EnumSet.of(GeometryFeature.MATERIALS, GeometryFeature.MATERIAL_NAMES), writer.getLostFeatures());
        assertTrue(obj.toString(StandardCharsets.UTF_8).startsWith(TRIANGLE_VERTICES_TEXT));
        verify(obj, never()).close();
    }

    /**
     * Checks that a PBR material is approximated and reported as lost.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenPbrMaterial_reportsPbrLost() throws Exception {
        final var chunk = triangle();
        final var material = new Material();
        material.setBaseColor(1.0f, 0.0f, 0.0f, 1.0f);
        chunk.setMaterial(material);
        final var out = out();
        final var writer = createWriter(out, List.of(chunk), null);

        writer.write();

        assertTrue(writer.getLostFeatures().contains(GeometryFeature.PBR_MATERIALS));
        assertTrue(Files.readString(folder.resolve("out.mtl")).contains("Kd "));
    }

    /**
     * Checks that a failure writing the library leaves the writer unlocked.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenLibraryStreamFails_throwsIoExceptionAndUnlocks() throws Exception {
        final var failing = mock(OutputStream.class);
        doAnswer(invocation -> {
            throw new IOException("failure");
        }).when(failing).write(any(byte[].class));
        final var listener = mock(OBJWriterListener.class);
        doReturn(failing).when(listener).onMaterialLibraryRequested(any(), anyString());
        final var chunk = triangle();
        chunk.setMaterial(material());
        final var reader = readerOf(List.of(chunk), null);
        final var writer = new OBJWriter(reader.reader, new ByteArrayOutputStream(), listener);
        reader.holder.set(writer);

        assertThrows(IOException.class, writer::write);

        assertFalse(writer.isLocked());
        verify(failing).close();
    }

    /**
     * Checks that a transform that reflects is applied (an additional case of the transform baked into indices).
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenReflection_writesReversedWinding() throws Exception {
        final var chunk = triangle();
        chunk.setTransform(TestTransformations.transformation(new double[]{-1, 0, 0, 0,
                0, 1, 0, 0,
                0, 0, 1, 0,
                0, 0, 0, 1}));
        final var out = out();

        createWriter(out, List.of(chunk), null).write();

        final var text = read(out);
        assertTrue(text.startsWith("v 0.0 0.0 0.0\nv -1.0 0.0 0.0\nv 0.0 1.0 0.0\n"));
        assertTrue(text.endsWith("f 1 3 2\n"));
    }

    /**
     * Checks that a simplifier reduces the triangles written.
     *
     * @throws Exception if writing or reading fails.
     */
    @Test
    void write_whenSimplifierIsSet_writesFewerTriangles() throws Exception {
        final var file = folder.resolve("simplified.obj").toFile();
        try (var output = Files.newOutputStream(file.toPath())) {
            final var writer = new OBJWriter(SimplifierTestData.reader(SimplifierTestData.grid(0.0f)), output);
            writer.setSimplifier(SimplifierTestData.simplifier());
            writer.write();
        }

        final var triangles = SimplifierTestData.triangles(new OBJReader(file));
        assertTrue(triangles > 0 && triangles < SimplifierTestData.GRID_TRIANGLES, String.valueOf(triangles));
    }

    /**
     * Checks that the vertex animations of a scene are reported once and the rest pose is written.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenSceneHasVertexAnimations_reportsThemOnceAndWritesRestPose() throws Exception {
        final var animation = VertexAnimationSamples.animation();
        final var scene = VertexAnimationSamples.scene(animation);
        final var chunks = List.of(VertexAnimationSamples.bind(VertexAnimationSamples.triangle(), animation),
                VertexAnimationSamples.bind(VertexAnimationSamples.triangle(), animation));
        final var output = new ByteArrayOutputStream();
        final var writerListener = mock(GeometryWriterListener.class);
        final var vertexWriter = new OBJWriter(SceneTestSources.source(null, chunks), output);
        vertexWriter.setListener(writerListener);
        vertexWriter.setScene(scene);

        vertexWriter.write();

        assertEquals(EnumSet.of(GeometryFeature.ANIMATIONS, GeometryFeature.VERTEX_ANIMATIONS),
                vertexWriter.getLostFeatures());
        verify(writerListener).onFeatureLost(vertexWriter, GeometryFeature.VERTEX_ANIMATIONS);
        assertTrue(output.size() > 0);
    }

    /**
     * Checks that the vertex animation of a chunk that the scene did not declare is reported.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenSceneDidNotDeclareVertexAnimation_reportsIt() throws Exception {
        final var chunk = VertexAnimationSamples.bind(VertexAnimationSamples.triangle(),
                VertexAnimationSamples.animation());
        final var output = new ByteArrayOutputStream();
        final var vertexWriter = new OBJWriter(SceneTestSources.source(null, List.of(chunk)), output);
        vertexWriter.setScene(new Scene.Builder().build());

        vertexWriter.write();

        assertEquals(EnumSet.of(GeometryFeature.VERTEX_ANIMATIONS), vertexWriter.getLostFeatures());
    }

    /**
     * Checks that a strict writer fails if the scene has vertex animations.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenStrictAndSceneHasVertexAnimations_throwsLostDataException() throws Exception {
        final var builder = new Scene.Builder();
        builder.addVertexAnimation(VertexAnimationSamples.animation());
        final var scene = builder.build();
        final var chunk = VertexAnimationSamples.triangle();
        final var output = new ByteArrayOutputStream();
        final var vertexWriter = new OBJWriter(SceneTestSources.source(null, List.of(chunk)), output);
        vertexWriter.setScene(scene);
        vertexWriter.setStrict(true);

        final var exception = assertThrows(LostDataException.class, vertexWriter::write);

        assertEquals(GeometryFeature.VERTEX_ANIMATIONS, exception.getFeature());
    }

    /**
     * Gets the file where the output is written.
     *
     * @return output file in the temporary folder.
     */
    private File out() {
        return folder.resolve(OUT_OBJ).toFile();
    }

    /**
     * Creates an OBJ in the temporary folder with a triangle whose material has an image in another folder. The library
     * also has a material that is not used.
     *
     * @return created OBJ file.
     * @throws IOException if an I/O error occurs.
     */
    private File createNestedSource() throws IOException {
        Files.createDirectory(folder.resolve("textures"));
        Files.writeString(folder.resolve(NESTED_IMAGE), IMAGE_CONTENTS);
        Files.writeString(folder.resolve("spare.png"), IMAGE_CONTENTS);
        Files.writeString(folder.resolve("nested.mtl"),
                "newmtl used\nmap_Kd " + NESTED_IMAGE + "\nnewmtl unused\nmap_Kd spare.png\n");
        return Files.writeString(folder.resolve("nested.obj"), "mtllib nested.mtl\nv 0 0 0\nv 1 0 0\nv 0 1 0\n"
                + "vt 0 0\nvt 1 0\nvt 0 1\nusemtl used\nf 1/1 2/2 3/3\n").toFile();
    }

    /**
     * Reads a file as text.
     *
     * @param file file to be read.
     * @return text.
     * @throws IOException if an I/O error occurs.
     */
    private static String read(final File file) throws IOException {
        return Files.readString(file.toPath());
    }

    /**
     * Copies the OBJ with materials and textures, its library and its image to the temporary folder.
     *
     * @return copied OBJ file.
     * @throws IOException if an I/O error occurs.
     */
    private File copySourceFiles() throws IOException {
        for (final var name : List.of("obj/" + TEXTURED_MTL, "obj/" + TEXTURE_IMAGE)) {
            final var source = TestFiles.get(name);
            Files.copy(source.toPath(), folder.resolve(source.getName()), StandardCopyOption.REPLACE_EXISTING);
        }
        final var obj = folder.resolve(TEXTURED_OBJ);
        Files.copy(TestFiles.get("obj/" + TEXTURED_OBJ).toPath(), obj, StandardCopyOption.REPLACE_EXISTING);
        return obj.toFile();
    }

    /**
     * Reads every chunk of a mesh file.
     *
     * @param file mesh file.
     * @return chunks.
     * @throws Exception if any unexpected error occurs.
     */
    private static List<DataChunk> chunksOf(final File file) throws Exception {
        final var result = new ArrayList<DataChunk>();
        try (var reader = GeometryReader.create(file)) {
            final var iterator = reader.read();
            while (iterator.hasNext()) {
                result.add(iterator.next());
            }
        }
        return result;
    }

    /**
     * Counts the triangles of some chunks.
     *
     * @param chunks chunks.
     * @return number of triangles.
     */
    private static int totalTriangles(final List<DataChunk> chunks) {
        var total = 0;
        for (final var chunk : chunks) {
            total += (chunk.isIndicesDataAvailable() ? chunk.getIndicesData().length
                    : chunk.getVerticesCoordinatesData().length / TRIANGLE_VERTICES) / TRIANGLE_VERTICES;
        }
        return total;
    }

    /**
     * Creates a chunk with a triangle.
     *
     * @return created chunk.
     */
    private static DataChunk triangle() {
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(new float[]{0.0f, 0.0f, 0.0f, 1.0f, 0.0f, 0.0f, 0.0f, 1.0f, 0.0f});
        chunk.setIndicesData(new int[]{0, 1, 2});
        return chunk;
    }

    /**
     * Creates a triangle with a color for each vertex.
     *
     * @param components number of color components.
     * @return created chunk.
     */
    private static DataChunk coloredTriangle(final int components) {
        final var chunk = triangle();
        final var colors = new short[TRIANGLE_VERTICES * components];
        for (var i = 0; i < TRIANGLE_VERTICES; i++) {
            colors[i * components] = COLOR;
            colors[i * components + 1] = LOW_COLOR;
            colors[i * components + 2] = MAX_COLOR;
        }
        chunk.setColorData(colors);
        chunk.setColorComponents(components);
        return chunk;
    }

    /**
     * Creates a named material with a diffuse color.
     *
     * @return created material.
     */
    private static OBJMaterial material() {
        final var material = new OBJMaterial(MATERIAL_NAME);
        material.setDiffuseColor(COLOR, LOW_COLOR, MAX_COLOR);
        return material;
    }

    /**
     * Creates a material with a diffuse texture.
     *
     * @return created material.
     */
    private static Material texturedMaterial() {
        final var material = new Material();
        material.setDiffuseColor(COLOR, LOW_COLOR, MAX_COLOR);
        material.setDiffuseTextureMap(texture());
        return material;
    }

    /**
     * Creates a valid texture.
     *
     * @return created texture.
     */
    private static Texture texture() {
        final var texture = new Texture(TEXTURE_IMAGE, TEXTURE_ID);
        texture.setValid(true);
        return texture;
    }

    /**
     * Delivers a texture to the writer, as a reader does while reading.
     *
     * @param writer  writer receiving the texture.
     * @param texture texture to be delivered.
     */
    private static void deliverTexture(final OBJWriter writer, final Texture texture) {
        ((MaterialReaderListener) writer.getInternalListeners()).onValidateTexture(null, texture);
    }

    /**
     * Creates a writer to a file whose reader returns some chunks.
     *
     * @param out    output file.
     * @param chunks chunks returned by the reader.
     * @param action action executed when the reader starts reading, which can be null.
     * @return created writer.
     * @throws Exception if any unexpected error occurs.
     */
    private static OBJWriter createWriter(final File out, final List<DataChunk> chunks, final ReadAction action)
            throws Exception {
        final var reader = readerOf(chunks, action);
        final var writer = new OBJWriter(reader.reader, out);
        reader.holder.set(writer);
        return writer;
    }

    /**
     * Creates a mocked reader that returns some chunks.
     *
     * @param chunks chunks returned by the reader.
     * @param action action executed when the reader starts reading, which can be null.
     * @return reader and holder of the writer that uses it.
     * @throws Exception if any unexpected error occurs.
     */
    private static MockedReader readerOf(final List<DataChunk> chunks, final ReadAction action) throws Exception {
        final var holder = new AtomicReference<OBJWriter>();
        final var reader = mock(GeometryReader.class);
        doAnswer(invocation -> {
            if (action != null) {
                action.run(holder.get());
            }
            final var iterator = chunks.iterator();
            return new DataChunkIterator() {
                @Override
                public boolean hasNext() {
                    return iterator.hasNext();
                }

                @Override
                public DataChunk next() {
                    return iterator.next();
                }
            };
        }).when(reader).read();
        return new MockedReader(reader, holder);
    }

    /**
     * Mocked reader and holder of the writer that uses it.
     *
     * @param reader mocked reader.
     * @param holder holder of the writer.
     */
    private record MockedReader(GeometryReader reader, AtomicReference<OBJWriter> holder) {
    }

    /**
     * Action executed by the reader of a test when it starts reading.
     */
    @FunctionalInterface
    private interface ReadAction {

        /**
         * Runs the action.
         *
         * @param writer writer using the reader.
         * @throws IOException if an I/O error occurs.
         */
        void run(OBJWriter writer) throws IOException;
    }
}
