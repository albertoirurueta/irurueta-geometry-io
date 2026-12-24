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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyFloat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * Tests for {@link COLLADAReader}.
 */
class COLLADAReaderTest {

    /**
     * Tolerance used to compare floats.
     */
    private static final double ABSOLUTE_ERROR = 1e-9;

    /**
     * Number of indices of a triangle.
     */
    private static final int CORNERS = 3;

    /**
     * Number of triangles of the committed samples.
     */
    private static final int SAMPLE_TRIANGLES = 12;

    /**
     * Maximum number of vertices of a chunk used to split chunks.
     */
    private static final int SMALL_CHUNK = 3;

    /**
     * Meters in a centimeter.
     */
    private static final double CENTIMETER = 0.01;

    /**
     * Meters in an inch.
     */
    private static final double INCH = 0.0254;

    /**
     * Meters per unit declared by the generated document.
     */
    private static final double GENERATED_UNIT = 0.5;

    /**
     * Texture file names of the sample with textures.
     */
    private static final List<String> SAMPLE_TEXTURES = List.of("top.tga", "bottom.tga", "updown.tga");

    /**
     * Texture file name of the generated document.
     */
    private static final String TEXTURE = "wood.png";

    /**
     * Minimal PNG image (a signature and an empty header), enough to be recognised by its signature.
     */
    private static final byte[] PNG_IMAGE = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1a, '\n', 0, 0, 0, 0};

    /**
     * Document with a square made of two triangles, in meters 0.5 and with Z up.
     */
    private static final String SQUARE = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
            + "<COLLADA xmlns=\"http://www.collada.org/2005/11/COLLADASchema\" version=\"1.4.1\">"
            + "<asset><unit name=\"half\" meter=\"0.5\"/><up_axis>Z_UP</up_axis></asset>"
            + "<library_images><image id=\"img\"><init_from>wood.png</init_from></image></library_images>"
            + "<library_effects><effect id=\"fx\"><profile_COMMON><newparam sid=\"s\"><sampler2D>"
            + "<instance_image url=\"#img\"/></sampler2D></newparam><technique sid=\"t\"><lambert><diffuse>"
            + "<texture texture=\"s\" texcoord=\"UV\"/></diffuse></lambert></technique></profile_COMMON>"
            + "</effect></library_effects><library_materials><material id=\"mat\"><instance_effect url=\"#fx\"/>"
            + "</material></library_materials>"
            + "<library_geometries><geometry id=\"g\" name=\"Square\"><mesh><source id=\"pos\">"
            + "<float_array id=\"pos-array\" count=\"12\">0 0 0 1 0 0 1 1 0 0 1 0</float_array>"
            + "<technique_common><accessor source=\"#pos-array\" count=\"4\" stride=\"3\">"
            + "<param name=\"X\" type=\"float\"/><param name=\"Y\" type=\"float\"/><param name=\"Z\" type=\"float\"/>"
            + "</accessor></technique_common></source><source id=\"uv\">"
            + "<float_array id=\"uv-array\" count=\"8\">0 0 1 0 1 1 0 1</float_array>"
            + "<technique_common><accessor source=\"#uv-array\" count=\"4\" stride=\"2\">"
            + "<param name=\"S\" type=\"float\"/><param name=\"T\" type=\"float\"/>"
            + "</accessor></technique_common></source><vertices id=\"vtx\"><input semantic=\"POSITION\" "
            + "source=\"#pos\"/></vertices><triangles count=\"2\" material=\"m\">"
            + "<input semantic=\"VERTEX\" source=\"#vtx\" offset=\"0\"/>"
            + "<input semantic=\"TEXCOORD\" source=\"#uv\" offset=\"0\" set=\"0\"/>"
            + "<p>0 1 2 0 2 3</p></triangles></mesh>"
            + "</geometry></library_geometries><library_visual_scenes><visual_scene id=\"vs\">"
            + "<node id=\"n\" name=\"N\"><instance_geometry url=\"#g\"><bind_material><technique_common>"
            + "<instance_material symbol=\"m\" target=\"#mat\"/></technique_common></bind_material>"
            + "</instance_geometry></node></visual_scene></library_visual_scenes>"
            + "<scene><instance_visual_scene url=\"#vs\"/></scene></COLLADA>";

    /**
     * Temporary folder.
     */
    @TempDir
    Path tempDir;

    /**
     * Checks that the default constructor makes a loader that is not ready.
     */
    @Test
    void constructor_whenDefault_isNotReady() {
        final var reader = new COLLADAReader();

        assertFalse(reader.isReady());
        assertFalse(reader.hasFile());
        assertEquals(GeometryFormat.COLLADA, reader.getGeometryFormat());
        assertEquals(GeometryReader.DEFAULT_MAX_VERTICES_IN_CHUNK, reader.getMaxVerticesInChunk());
        assertTrue(reader.getTextureMaterials().isEmpty());
        assertEquals(1.0, reader.getMetersPerUnit(), 0.0);
        assertEquals(COLLADAUpAxis.Y, reader.getUpAxis());
    }

    /**
     * Checks that every constructor stores its arguments.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void constructor_whenArguments_storesThem() throws IOException {
        final var f = write("square.dae", SQUARE);
        final var listener = mock(GeometryReaderListener.class);

        try (final var a = new COLLADAReader(SMALL_CHUNK);
             final var b = new COLLADAReader(f);
             final var c = new COLLADAReader(f, SMALL_CHUNK);
             final var d = new COLLADAReader(listener);
             final var e = new COLLADAReader(listener, SMALL_CHUNK);
             final var g = new COLLADAReader(f, listener);
             final var h = new COLLADAReader(f, listener, SMALL_CHUNK)) {
            assertEquals(SMALL_CHUNK, a.getMaxVerticesInChunk());
            assertFalse(a.isReady());
            assertTrue(b.isReady());
            assertEquals(SMALL_CHUNK, c.getMaxVerticesInChunk());
            assertTrue(c.isReady());
            assertSame(listener, d.getListener());
            assertEquals(SMALL_CHUNK, e.getMaxVerticesInChunk());
            assertSame(listener, e.getListener());
            assertTrue(g.isReady());
            assertSame(listener, g.getListener());
            assertEquals(SMALL_CHUNK, h.getMaxVerticesInChunk());
            assertSame(listener, h.getListener());
        }
    }

    /**
     * Checks that a non positive maximum number of vertices is rejected.
     */
    @Test
    void constructor_whenInvalidMaxVertices_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class, () -> new COLLADAReader(0));
    }

    /**
     * Checks that a COLLADA file is valid and can be loaded after being validated.
     *
     * @throws Exception if something fails.
     */
    @Test
    void isValidFile_whenColladaFile_returnsTrueAndKeepsFileReadable() throws Exception {
        final var f = write("square.dae", SQUARE);

        try (final var reader = new COLLADAReader(f)) {
            assertTrue(reader.isValidFile());
            assertTrue(reader.isValidFile());
            assertEquals(2, countTriangles(readAll(reader)));
        }
    }

    /**
     * Checks that files that are not COLLADA documents are not valid.
     *
     * @param name    name of the case.
     * @param content content of the file.
     * @throws Exception if something fails.
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidFiles")
    void isValidFile_whenNotCollada_returnsFalse(final String name, final String content) throws Exception {
        final var f = write("invalid.dae", content);

        try (final var reader = new COLLADAReader(f)) {
            assertFalse(reader.isValidFile());
        }
    }

    /**
     * Checks that validating without a file fails.
     */
    @Test
    void isValidFile_whenNoFile_throwsIOException() {
        final var reader = new COLLADAReader();

        assertThrows(IOException.class, reader::isValidFile);
    }

    /**
     * Checks that loading without a file fails.
     */
    @Test
    void read_whenNoFile_throwsNotReadyException() {
        final var reader = new COLLADAReader();

        assertThrows(NotReadyException.class, reader::read);
    }

    /**
     * Checks that units, up axis, names and texture materials are exposed once loaded, and that the coordinates are
     * returned as stored.
     *
     * @throws Exception if something fails.
     */
    @Test
    void read_whenDocumentWithAsset_exposesUnitsUpAxisAndTextures() throws Exception {
        final var f = write("square.dae", SQUARE);

        try (final var reader = new COLLADAReader(f)) {
            final var chunks = readAll(reader);

            assertEquals(1, chunks.size());
            assertEquals("N", chunks.getFirst().getName());
            assertEquals(2 * CORNERS, chunks.getFirst().getIndicesData().length);
            assertEquals(4 * CORNERS, chunks.getFirst().getVerticesCoordinatesData().length);
            assertEquals(GENERATED_UNIT, reader.getMetersPerUnit(), ABSOLUTE_ERROR);
            assertEquals(COLLADAUpAxis.Z, reader.getUpAxis());
            assertEquals(1, reader.getTextureMaterials().size());
            assertEquals(TEXTURE,
                    reader.getTextureMaterials().getFirst().getDiffuseTextureMap().getFileName());
        }
    }

    /**
     * Checks that a small maximum number of vertices splits the chunks.
     *
     * @throws Exception if something fails.
     */
    @Test
    void read_whenSmallChunk_splitsChunks() throws Exception {
        final var f = write("square.dae", SQUARE);

        try (final var reader = new COLLADAReader(f, SMALL_CHUNK)) {
            final var chunks = readAll(reader);

            assertTrue(chunks.size() > 1);
            assertEquals(2, countTriangles(chunks));
        }
    }

    /**
     * Checks that progress is notified and the iteration finishes.
     *
     * @throws Exception if something fails.
     */
    @Test
    void read_whenListener_notifiesProgress() throws Exception {
        final var f = write("square.dae", SQUARE);
        final var listener = mock(GeometryReaderListener.class);

        try (final var reader = new COLLADAReader(f, listener)) {
            readAll(reader);

            verify(listener).onReadStart(reader);
            verify(listener, atLeastOnce()).onReadProgressChange(eq(reader), anyFloat());
            verify(listener).onReadEnd(reader);
        }
    }

    /**
     * Checks that asking for a chunk after the last one fails.
     *
     * @throws Exception if something fails.
     */
    @Test
    void next_whenNoMoreChunks_throwsNotAvailableException() throws Exception {
        final var f = write("square.dae", SQUARE);

        try (final var reader = new COLLADAReader(f)) {
            final var iterator = reader.read();
            iterator.next();

            assertFalse(iterator.hasNext());
            assertThrows(NotAvailableException.class, iterator::next);
        }
    }

    /**
     * Checks that a malformed document is a {@link GeometryDataException} and leaves the loader usable.
     *
     * @throws Exception if something fails.
     */
    @Test
    void read_whenMalformedDocument_throwsGeometryDataException() throws Exception {
        final var f = write("bad.dae", "<COLLADA><library_geometries><geometry id=\"g\"><mesh>");

        try (final var reader = new COLLADAReader(f)) {
            assertThrows(GeometryDataException.class, reader::read);
            assertFalse(reader.isLocked());
        }
    }

    /**
     * Checks that the units and up axis of a new load do not keep those of a previous one.
     *
     * @throws Exception if something fails.
     */
    @Test
    void read_whenDocumentWithoutAsset_returnsDefaults() throws Exception {
        final var f = write("square.dae", SQUARE.replaceAll("<asset>.*</asset>", ""));

        try (final var reader = new COLLADAReader(f)) {
            readAll(reader);

            assertEquals(1.0, reader.getMetersPerUnit(), 0.0);
            assertEquals(COLLADAUpAxis.Y, reader.getUpAxis());
        }
    }

    /**
     * Checks that the committed samples have the triangle counts of MeshLab, their units, up axis and the
     * texture file names of {@code scientific-samples.md}.
     *
     * @param fileName name of the sample.
     * @param unit     meters per unit.
     * @param upAxis   up axis.
     * @param textures texture file names.
     * @throws Exception if something fails.
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("samples")
    void read_whenSample_matchesMeshLab(final String fileName, final double unit, final COLLADAUpAxis upAxis,
                                        final List<String> textures) throws Exception {
        try (final var reader = new COLLADAReader(TestFiles.get(fileName))) {
            assertTrue(reader.isValidFile());
            final var chunks = readAll(reader);

            assertEquals(SAMPLE_TRIANGLES, countTriangles(chunks));
            assertEquals(unit, reader.getMetersPerUnit(), ABSOLUTE_ERROR);
            assertEquals(upAxis, reader.getUpAxis());
            final var names = reader.getTextureMaterials().stream()
                    .map(m -> m.getDiffuseTextureMap().getFileName()).toList();
            for (final var texture : textures) {
                assertTrue(names.stream().anyMatch(n -> n.endsWith(texture)), texture);
            }
            assertEquals(textures.isEmpty(), names.isEmpty());
        }
    }

    /**
     * Checks that a texture of a COLLADA file reaches the glTF file written from it. glTF only holds PNG and JPEG
     * images, so the textured sample (TGA) is not used.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenTexturedDocumentToGltf_declaresTextureFileName() throws Exception {
        final var source = write("square.dae", SQUARE);
        final var sourceFolder = Files.createDirectory(tempDir.resolve("images"));
        Files.write(sourceFolder.resolve(TEXTURE), PNG_IMAGE);
        final var listener = mock(GeometryWriterListener.class);
        doAnswer(invocation -> new File(sourceFolder.toFile(),
                new File(invocation.<String>getArgument(1)).getName()))
                .when(listener).onMaterialFileRequested(any(), anyString());
        doAnswer(invocation -> {
            final Texture texture = invocation.getArgument(1);
            texture.setValid(true);
            return new File(sourceFolder.toFile(), new File(texture.getFileName()).getName());
        }).when(listener).onValidateTexture(any(), any());
        final var gltf = tempDir.resolve("out.gltf").toFile();

        try (final var reader = new COLLADAReader(source)) {
            new GLTFWriter(reader, gltf, listener).write();
        }

        final var json = Files.readString(gltf.toPath(), StandardCharsets.UTF_8);
        assertTrue(json.contains("\"images\""));
        assertTrue(json.contains(TEXTURE));
    }

    /**
     * Provides files that are not COLLADA documents.
     *
     * @return names and contents.
     */
    private static Stream<Arguments> invalidFiles() {
        return Stream.of(
                Arguments.of("empty", ""),
                Arguments.of("text", "OFF\n0 0 0\n"),
                Arguments.of("other xml", "<?xml version=\"1.0\"?><X3D/>"),
                Arguments.of("binary", "\u0001\u0002\u0003"));
    }

    /**
     * Provides the committed samples.
     *
     * @return names, units, up axes and texture file names.
     */
    private static Stream<Arguments> samples() {
        return Stream.of(
                Arguments.of("collada/assimp-cube_triangulate.dae", CENTIMETER, COLLADAUpAxis.Y, List.<String>of()),
                Arguments.of("collada/assimp-kwxport_test_vcolors.dae", INCH, COLLADAUpAxis.Z, SAMPLE_TEXTURES));
    }

    /**
     * Loads every chunk of a loader.
     *
     * @param reader loader with a file.
     * @return loaded chunks.
     * @throws Exception if something fails.
     */
    private static List<DataChunk> readAll(final COLLADAReader reader) throws Exception {
        final var result = new ArrayList<DataChunk>();
        final var iterator = reader.read();
        while (iterator.hasNext()) {
            result.add(iterator.next());
        }
        return result;
    }

    /**
     * Counts the triangles of some chunks.
     *
     * @param chunks chunks to count.
     * @return number of triangles.
     */
    private static int countTriangles(final List<DataChunk> chunks) {
        return chunks.stream().mapToInt(c -> c.getIndicesData().length / CORNERS).sum();
    }

    /**
     * Writes a text file in the temporary folder.
     *
     * @param name    name of the file.
     * @param content content of the file.
     * @return written file.
     * @throws IOException if an I/O error occurs.
     */
    private File write(final String name, final String content) throws IOException {
        final var f = tempDir.resolve(name).toFile();
        Files.writeString(f.toPath(), content, StandardCharsets.UTF_8);
        return f;
    }
}
