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
import org.junit.jupiter.params.provider.ValueSource;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyFloat;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * Tests for {@link OFFLoader}.
 */
class OFFLoaderTest {

    /**
     * Folder containing the fixture files.
     */
    private static final String INPUT_FOLDER = "./src/test/java/com/irurueta/geometry/io/";

    /**
     * Tolerance used to compare floats.
     */
    private static final float ABSOLUTE_ERROR = 1e-4f;

    /**
     * Number of coordinates of a vertex.
     */
    private static final int COORDS = 3;

    /**
     * Number of indices of a triangle.
     */
    private static final int CORNERS = 3;

    /**
     * Number of corners of a polygon larger than the initial buffers of the parser.
     */
    private static final int MANY_CORNERS = 100;

    /**
     * Memory limit that keeps files streamed.
     */
    private static final long STREAMED_LIMIT = 1L;

    /**
     * Memory limit that maps files.
     */
    private static final long MAPPED_LIMIT = Long.MAX_VALUE;

    /**
     * Maximum number of vertices of a chunk used to split chunks.
     */
    private static final int SMALL_CHUNK = 3;

    /**
     * Number of vertices of the cubes.
     */
    private static final int CUBE_VERTICES = 8;

    /**
     * Number of triangles of the cubes (6 quads).
     */
    private static final int CUBE_TRIANGLES = 12;

    /**
     * Number of components of a colour without alpha.
     */
    private static final int RGB = 3;

    /**
     * Number of components of a colour with alpha.
     */
    private static final int RGBA = 4;

    /**
     * Full component of a colour.
     */
    private static final short FULL = 255;

    /**
     * Number of triangles of a quad.
     */
    private static final int QUAD_TRIANGLES = 2;

    /**
     * Number of vertices of a quad.
     */
    private static final int QUAD_VERTICES = 4;

    /**
     * Value of the first coordinate with exponent.
     */
    private static final float EXPONENT_VALUE = 15.0f;

    /**
     * Value of the second coordinate with a sign and exponent.
     */
    private static final float NEGATIVE_VALUE = -2.0f;

    /**
     * Value of the third coordinate without integer part.
     */
    private static final float HALF = 0.5f;

    /**
     * Half of the full component, for a colour of 0.5.
     */
    private static final short HALF_COMPONENT = 128;

    /**
     * Half side of the cube of Assimp.
     */
    private static final float ASSIMP_HALF_SIDE = 0.5f;

    /**
     * Length of a number that is too long.
     */
    private static final int LONG_NUMBER = 1000;

    /**
     * Quad of vertices of the generated files.
     */
    private static final String QUAD = "0 0 0\n1 0 0\n1 1 0\n0 1 0\n";

    /**
     * Folder for the generated files.
     */
    @TempDir
    Path folder;

    /**
     * Checks that the default constructor creates a loader without file.
     */
    @Test
    void constructor_whenNoArguments_createsNotReadyLoader() {
        final var loader = new OFFLoader();

        assertFalse(loader.isReady());
        assertNull(loader.getListener());
        assertEquals(GeometryLoader.DEFAULT_MAX_VERTICES_IN_CHUNK, loader.getMaxVerticesInChunk());
        assertEquals(GeometryFormat.OFF, loader.getGeometryFormat());
    }

    /**
     * Checks the constructors that take a maximum number of vertices.
     *
     * @throws IOException if something fails.
     */
    @Test
    void constructor_whenMaxVertices_setsIt() throws IOException {
        final var file = write("OFF\n0 0 0\n");
        final var listener = mock(GeometryLoaderListener.class);

        assertEquals(SMALL_CHUNK, new OFFLoader(SMALL_CHUNK).getMaxVerticesInChunk());
        assertEquals(SMALL_CHUNK, new OFFLoader(file, SMALL_CHUNK).getMaxVerticesInChunk());
        assertEquals(SMALL_CHUNK, new OFFLoader(listener, SMALL_CHUNK).getMaxVerticesInChunk());
        assertEquals(SMALL_CHUNK, new OFFLoader(file, listener, SMALL_CHUNK).getMaxVerticesInChunk());
    }

    /**
     * Checks the constructors that take a file or a listener.
     *
     * @throws IOException if something fails.
     */
    @Test
    void constructor_whenFileAndListener_setsThem() throws IOException {
        final var file = write("OFF\n0 0 0\n");
        final var listener = mock(GeometryLoaderListener.class);

        assertTrue(new OFFLoader(file).isReady());
        assertEquals(listener, new OFFLoader(listener).getListener());
        final var both = new OFFLoader(file, listener);
        assertTrue(both.isReady());
        assertEquals(listener, both.getListener());
    }

    /**
     * Checks that a maximum number of vertices lower than 1 is rejected.
     *
     * @throws IOException if something fails.
     */
    @Test
    void constructor_whenInvalidMaxVertices_throwsIllegalArgument() throws IOException {
        final var file = write("OFF\n0 0 0\n");
        final var listener = mock(GeometryLoaderListener.class);

        assertThrows(IllegalArgumentException.class, () -> new OFFLoader(0));
        assertThrows(IllegalArgumentException.class, () -> new OFFLoader(file, 0));
        assertThrows(IllegalArgumentException.class, () -> new OFFLoader(listener, 0));
        assertThrows(IllegalArgumentException.class, () -> new OFFLoader(file, listener, 0));
    }

    /**
     * Checks that the keywords of the format are detected.
     *
     * @param head head of a file.
     */
    @ParameterizedTest
    @ValueSource(strings = {"OFF\n", "COFF\n", "NOFF\n", "CNOFF\n", "STOFF\n", "STCNOFF\n", "OFF490 518 0\n",
            "OFF", "OFF # comment\n", "  \n# comment\n\nOFF\n1 2 3\n", "4OFF\n", "nOFF\n", "OFF BINARY\n"})
    void isOffHead_whenKeyword_returnsTrue(final String head) {
        final var bytes = head.getBytes(StandardCharsets.US_ASCII);

        assertTrue(OFFLoader.isOffHead(bytes, bytes.length));
    }

    /**
     * Checks that other heads are not detected.
     *
     * @param head head of a file.
     */
    @ParameterizedTest
    @ValueSource(strings = {"", "# only a comment", "   \n", "OFFSET\n", "v 0 0 0\n", "3 1 0\n", "PLY\nOFF\n", "OF",
            "COF", "STC"})
    void isOffHead_whenNotKeyword_returnsFalse(final String head) {
        final var bytes = head.getBytes(StandardCharsets.US_ASCII);

        assertFalse(OFFLoader.isOffHead(bytes, bytes.length));
    }

    /**
     * Checks that only the valid bytes of the head are examined.
     */
    @Test
    void isOffHead_whenLengthIsShort_ignoresTheRest() {
        final var bytes = "OFF\n".getBytes(StandardCharsets.US_ASCII);

        assertFalse(OFFLoader.isOffHead(bytes, 2));
        assertFalse(OFFLoader.isOffHead(bytes, 0));
    }

    /**
     * Checks that a file with the keyword is valid and that it can be loaded after validating it.
     *
     * @throws Exception if something fails.
     */
    @Test
    void isValidFile_whenKeyword_returnsTrueAndAllowsLoading() throws Exception {
        final var file = write("OFF\n4 1 0\n" + QUAD + "4 0 1 2 3\n");
        try (var loader = new OFFLoader(file)) {
            assertTrue(loader.isValidFile());
            assertTrue(loader.isValidFile());
            assertEquals(QUAD_TRIANGLES, countTriangles(loadAll(loader)));
        }
    }

    /**
     * Checks that a file without keyword is valid only with the extension and the counts.
     *
     * @throws Exception if something fails.
     */
    @Test
    void isValidFile_whenCountsOnly_dependsOnExtension() throws Exception {
        final var content = "# no keyword\n4 1 0\n" + QUAD + "4 0 1 2 3\n";
        try (var loader = new OFFLoader(write(content, "plain.off"))) {
            assertTrue(loader.isValidFile());
        }
        try (var loader = new OFFLoader(write(content, "plain.OFF"))) {
            assertTrue(loader.isValidFile());
        }
        try (var loader = new OFFLoader(write(content, "plain.txt"))) {
            assertFalse(loader.isValidFile());
        }
    }

    /**
     * Checks that files that are not OFF files are not valid.
     *
     * @param content content of a file named {@code x.off}.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @ValueSource(strings = {"", "# comment\n", "1\n", "1 2 3 4\n", "a b\n", "1.5 2\n", "v 1 2 3\n"})
    void isValidFile_whenOtherContent_returnsFalse(final String content) throws Exception {
        try (var loader = new OFFLoader(write(content, "x.off"))) {
            assertFalse(loader.isValidFile());
        }
    }

    /**
     * Checks that validation needs a file.
     */
    @Test
    void isValidFile_whenNoFile_throwsIOException() {
        final var loader = new OFFLoader();

        assertThrows(IOException.class, loader::isValidFile);
    }

    /**
     * Checks that loading needs a file.
     */
    @Test
    void load_whenNoFile_throwsNotReady() {
        final var loader = new OFFLoader();

        assertThrows(NotReadyException.class, loader::load);
    }

    /**
     * Checks that a plain triangle is loaded with its indices.
     *
     * @throws Exception if something fails.
     */
    @Test
    void load_whenPlainTriangle_returnsOneChunk() throws Exception {
        final var chunks = load("OFF\n3 1 0\n0 0 0\n1 0 0\n0 1 0\n3 0 1 2\n");

        assertEquals(1, chunks.size());
        final var chunk = chunks.get(0);
        assertEquals(PrimitiveType.TRIANGLES, chunk.getPrimitiveType());
        assertEquals(CORNERS, chunk.getIndicesData().length);
        assertArrayEquals(new float[]{0, 0, 0, 1, 0, 0, 0, 1, 0}, chunk.getVerticesCoordinatesData(),
                ABSOLUTE_ERROR);
        assertFalse(chunk.isColorDataAvailable());
        assertFalse(chunk.isNormalsDataAvailable());
        assertFalse(chunk.isTextureCoordinatesDataAvailable());
    }

    /**
     * Checks that a quad is triangulated.
     *
     * @throws Exception if something fails.
     */
    @Test
    void load_whenQuad_returnsTwoTriangles() throws Exception {
        final var chunks = load("OFF\n4 1 0\n" + QUAD + "4 0 1 2 3\n");

        assertEquals(QUAD_TRIANGLES, countTriangles(chunks));
        assertEquals(QUAD_VERTICES, chunks.get(0).getVerticesCoordinatesData().length / COORDS);
    }

    /**
     * Checks that a concave polygon is triangulated without losing area.
     *
     * @throws Exception if something fails.
     */
    @Test
    void load_whenConcavePolygon_triangulatesIt() throws Exception {
        final var chunks = load("OFF\n5 1 0\n0 0 0\n4 0 0\n4 4 0\n2 1 0\n0 4 0\n5 0 1 2 3 4\n");

        assertEquals(CORNERS, countTriangles(chunks));
    }

    /**
     * Checks that lines and polygons larger than the initial buffers are read: a vertex with many extra values, a
     * long comment and a polygon with many corners (a regular polygon, which is convex).
     *
     * @throws Exception if something fails.
     */
    @Test
    void load_whenLinesAndPolygonsAreLong_growsBuffers() throws Exception {
        final var vertices = new StringBuilder();
        final var face = new StringBuilder().append(MANY_CORNERS);
        for (var i = 0; i < MANY_CORNERS; i++) {
            final var angle = 2.0 * Math.PI * i / MANY_CORNERS;
            vertices.append(Math.cos(angle)).append(' ').append(Math.sin(angle)).append(" 0");
            if (i == 0) {
                vertices.append(" 1".repeat(MANY_CORNERS));
            }
            vertices.append('\n');
            face.append(' ').append(i);
        }
        final var chunks = load("OFF # " + "c".repeat(MANY_CORNERS * 2) + "\n" + MANY_CORNERS + " 1 0\n" + vertices
                + face + "\n");

        assertEquals(MANY_CORNERS - 2, countTriangles(chunks));
    }

    /**
     * Checks that a sample cut at any character is either read or a {@link LoaderException}, never another
     * exception.
     *
     * @throws Exception if something fails.
     */
    @Test
    void load_whenSampleIsCutAtAnyCharacter_readsItOrThrowsLoaderException() throws Exception {
        final var text = read("authored-cube.off");
        var failures = 0;
        for (var length = 0; length < text.length(); length++) {
            try {
                load(text.substring(0, length));
            } catch (final LoaderException e) {
                failures++;
            }
        }
        assertTrue(failures > 0);
    }

    /**
     * Checks that the counts can be glued to the keyword.
     *
     * @throws Exception if something fails.
     */
    @Test
    void load_whenCountsGluedToKeyword_readsThem() throws Exception {
        final var chunks = load("OFF4 1 0\n" + QUAD + "4 0 1 2 3\n");

        assertEquals(QUAD_TRIANGLES, countTriangles(chunks));
    }

    /**
     * Checks that the counts can follow the keyword on the same line.
     *
     * @throws Exception if something fails.
     */
    @Test
    void load_whenCountsAfterKeyword_readsThem() throws Exception {
        final var chunks = load("OFF 4 1\n" + QUAD + "4 0 1 2 3\n");

        assertEquals(QUAD_TRIANGLES, countTriangles(chunks));
    }

    /**
     * Checks that the keyword is optional.
     *
     * @throws Exception if something fails.
     */
    @Test
    void load_whenNoKeyword_readsCounts() throws Exception {
        final var chunks = load("4 1 0\n" + QUAD + "4 0 1 2 3\n");

        assertEquals(QUAD_TRIANGLES, countTriangles(chunks));
    }

    /**
     * Checks that the count of edges is optional and that data after the faces (the edges) is ignored.
     *
     * @throws Exception if something fails.
     */
    @Test
    void load_whenEdgesMissingOrPresent_ignoresThem() throws Exception {
        assertEquals(QUAD_TRIANGLES, countTriangles(load("OFF\n4 1\n" + QUAD + "4 0 1 2 3\n")));
        assertEquals(QUAD_TRIANGLES, countTriangles(load("OFF\n4 1 5\n" + QUAD + "4 0 1 2 3\n0 1\n1 2\ngarbage\n")));
    }

    /**
     * Checks that comments, blank lines, tabs and CRLF line ends are accepted.
     *
     * @throws Exception if something fails.
     */
    @Test
    void load_whenCommentsAndBlankLines_skipsThem() throws Exception {
        final var content = "# first\r\n\r\nOFF # keyword\r\n   \r\n# counts follow\r\n4\t1\t0 # counts\r\n"
                + "0 0 0 # a vertex\r\n\r\n1 0 0\r\n1 1 0\r\n0 1 0\r\n# faces\r\n4 0 1 2 3 # a face\r\n";
        final var chunks = load(content);

        assertEquals(QUAD_TRIANGLES, countTriangles(chunks));
        assertEquals(QUAD_VERTICES, chunks.get(0).getVerticesCoordinatesData().length / COORDS);
    }

    /**
     * Checks that numbers with exponents and signs are read.
     *
     * @throws Exception if something fails.
     */
    @Test
    void load_whenExponentsAndSigns_readsThem() throws Exception {
        final var chunks = load("OFF\n3 1 0\n+1.5e1 -2E0 .5\n1 0 0\n0 1 0\n3 0 1 2\n");

        assertEquals(EXPONENT_VALUE, chunks.get(0).getVerticesCoordinatesData()[0], ABSOLUTE_ERROR);
        assertEquals(NEGATIVE_VALUE, chunks.get(0).getVerticesCoordinatesData()[1], ABSOLUTE_ERROR);
        assertEquals(HALF, chunks.get(0).getVerticesCoordinatesData()[2], ABSOLUTE_ERROR);
    }

    /**
     * Checks that {@code NOFF} files give normals.
     *
     * @throws Exception if something fails.
     */
    @Test
    void load_whenNormals_returnsThem() throws Exception {
        final var chunks = load("NOFF\n3 1 0\n0 0 0 0 0 1\n1 0 0 0 0 1\n0 1 0 0 0 1\n3 0 1 2\n");

        assertArrayEquals(new float[]{0, 0, 1, 0, 0, 1, 0, 0, 1}, chunks.get(0).getNormalsData(), ABSOLUTE_ERROR);
    }

    /**
     * Checks that {@code STOFF} files give texture coordinates.
     *
     * @throws Exception if something fails.
     */
    @Test
    void load_whenTextureCoordinates_returnsThem() throws Exception {
        final var chunks = load("STOFF\n3 1 0\n0 0 0 0 0\n1 0 0 1 0\n0 1 0 0 1\n3 0 1 2\n");

        assertArrayEquals(new float[]{0, 0, 1, 0, 0, 1}, chunks.get(0).getTextureCoordinatesData(),
                ABSOLUTE_ERROR);
    }

    /**
     * Checks that every optional value can be combined, in the order of the format.
     *
     * @throws Exception if something fails.
     */
    @Test
    void load_whenAllKeywords_returnsEveryArray() throws Exception {
        final var chunks = load("STCNOFF\n3 1 0\n"
                + "0 0 0  0 0 1  255 0 0 255  0 0\n"
                + "1 0 0  0 0 1  0 255 0 255  1 0\n"
                + "0 1 0  0 0 1  0 0 255 255  0 1\n3 0 1 2\n");
        final var chunk = chunks.get(0);

        assertArrayEquals(new float[]{0, 0, 1, 0, 0, 1, 0, 0, 1}, chunk.getNormalsData(), ABSOLUTE_ERROR);
        assertArrayEquals(new float[]{0, 0, 1, 0, 0, 1}, chunk.getTextureCoordinatesData(), ABSOLUTE_ERROR);
        assertEquals(RGBA, chunk.getColorComponents());
        assertArrayEquals(new short[]{FULL, 0, 0, FULL, 0, FULL, 0, FULL, 0, 0, FULL, FULL},
                chunk.getColorData());
    }

    /**
     * Checks colours of 3 values given as whole numbers (0 to 255).
     *
     * @throws Exception if something fails.
     */
    @Test
    void load_whenWholeColors_areFrom0To255() throws Exception {
        final var chunk = load("COFF\n3 1 0\n0 0 0 255 0 0\n1 0 0 0 128 0\n0 1 0 0 0 1\n3 0 1 2\n").get(0);

        assertEquals(RGB, chunk.getColorComponents());
        assertArrayEquals(new short[]{FULL, 0, 0, 0, HALF_COMPONENT, 0, 0, 0, 1}, chunk.getColorData());
    }

    /**
     * Checks colours given as decimals (0 to 1), where one decimal makes all of them fractions.
     *
     * @throws Exception if something fails.
     */
    @Test
    void load_whenDecimalColors_areFrom0To1() throws Exception {
        final var chunk = load("COFF\n3 1 0\n0 0 0 1.0 0 0 0.5\n1 0 0 0 0.5 0 1\n0 1 0 0 0 1.0 1\n3 0 1 2\n").get(0);

        assertEquals(RGBA, chunk.getColorComponents());
        assertArrayEquals(new short[]{FULL, 0, 0, HALF_COMPONENT, 0, HALF_COMPONENT, 0, FULL, 0, 0, FULL, FULL},
                chunk.getColorData());
    }

    /**
     * Checks that colours out of range are clamped.
     *
     * @throws Exception if something fails.
     */
    @Test
    void load_whenColorsOutOfRange_areClamped() throws Exception {
        final var chunk = load("COFF\n3 1 0\n0 0 0 300 -5 0\n1 0 0 0 0 0\n0 1 0 0 0 0\n3 0 1 2\n").get(0);

        assertArrayEquals(new short[]{FULL, 0, 0, 0, 0, 0, 0, 0, 0}, chunk.getColorData());
    }

    /**
     * Checks that a vertex with 3 values in a file whose first colour has alpha gets an opaque colour, and that
     * the alpha of a later colour is dropped when the first one has none.
     *
     * @throws Exception if something fails.
     */
    @Test
    void load_whenMixedColorComponents_followsTheFirstVertex() throws Exception {
        final var withAlpha = load("COFF\n3 1 0\n0 0 0 1 2 3 4\n1 0 0 1 2 3\n0 1 0 1 2 3 4\n3 0 1 2\n").get(0);
        final var withoutAlpha = load("COFF\n3 1 0\n0 0 0 1 2 3\n1 0 0 1 2 3 4\n0 1 0 1 2 3\n3 0 1 2\n").get(0);

        assertEquals(RGBA, withAlpha.getColorComponents());
        assertEquals(FULL, withAlpha.getColorData()[RGBA + RGB]);
        assertEquals(RGB, withoutAlpha.getColorComponents());
        assertEquals(RGB * RGB, withoutAlpha.getColorData().length);
    }

    /**
     * Checks that the colour of a face is given to its corners, splitting the vertices that it shares with faces
     * of another colour, in a file without colours of vertices.
     *
     * @throws Exception if something fails.
     */
    @Test
    void load_whenFaceColorsWithoutVertexColors_splitsVertices() throws Exception {
        final var chunks = load("OFF\n4 2 0\n" + QUAD + "3 0 1 2 255 0 0\n3 0 2 3 0 0 255\n");
        final var chunk = chunks.get(0);

        assertEquals(RGB, chunk.getColorComponents());
        assertEquals(2 * CORNERS, chunk.getVerticesCoordinatesData().length / COORDS);
        assertEquals(QUAD_TRIANGLES, countTriangles(chunks));
        final var colors = chunk.getColorData();
        var red = 0;
        var blue = 0;
        for (var i = 0; i < colors.length; i += RGB) {
            if (colors[i] == FULL) {
                red++;
            } else if (colors[i + 2] == FULL) {
                blue++;
            }
        }
        assertEquals(CORNERS, red);
        assertEquals(CORNERS, blue);
    }

    /**
     * Checks that a face without colour is white when other faces have colour and there are no colours of
     * vertices.
     *
     * @throws Exception if something fails.
     */
    @Test
    void load_whenSomeFacesHaveColor_othersAreWhite() throws Exception {
        final var chunk = load("OFF\n4 2 0\n" + QUAD + "3 0 1 2\n3 0 2 3 1 0 0\n").get(0);

        var white = 0;
        for (var i = 0; i < chunk.getColorData().length; i += RGB) {
            if (chunk.getColorData()[i] == FULL && chunk.getColorData()[i + 1] == FULL) {
                white++;
            }
        }
        assertEquals(CORNERS, white);
    }

    /**
     * Checks face colours with alpha and decimals.
     *
     * @throws Exception if something fails.
     */
    @Test
    void load_whenFaceColorsWithAlpha_returnsFourComponents() throws Exception {
        final var chunk = load("OFF\n3 1 0\n0 0 0\n1 0 0\n0 1 0\n3 0 1 2 1.0 0.0 0.0 0.5\n").get(0);

        assertEquals(RGBA, chunk.getColorComponents());
        assertEquals(FULL, chunk.getColorData()[0]);
        assertEquals(HALF_COMPONENT, chunk.getColorData()[RGB]);
    }

    /**
     * Checks that faces without colour use the colours of their vertices, and faces with colour override them.
     *
     * @throws Exception if something fails.
     */
    @Test
    void load_whenVertexAndFaceColors_faceColorWins() throws Exception {
        final var chunks = load("COFF\n4 2 0\n0 0 0 255 0 0\n1 0 0 255 0 0\n1 1 0 255 0 0\n0 1 0 255 0 0\n"
                + "3 0 1 2\n3 0 2 3 0 0 255\n");
        final var chunk = chunks.get(0);

        assertEquals(QUAD_TRIANGLES, countTriangles(chunks));
        var red = 0;
        var blue = 0;
        for (var i = 0; i < chunk.getColorData().length; i += RGB) {
            if (chunk.getColorData()[i] == FULL) {
                red++;
            } else if (chunk.getColorData()[i + 2] == FULL) {
                blue++;
            }
        }
        assertEquals(CORNERS, red);
        assertEquals(CORNERS, blue);
    }

    /**
     * Checks that a file with the colour keyword and no vertices gives no chunks.
     *
     * @throws Exception if something fails.
     */
    @Test
    void load_whenColorKeywordWithoutVerticesOrFaces_returnsNothing() throws Exception {
        final var chunks = load("COFF\n0 0 0\n");

        assertTrue(chunks.isEmpty());
    }

    /**
     * Checks that a single value after the indices of a face (an index of a colour map) is ignored.
     *
     * @throws Exception if something fails.
     */
    @Test
    void load_whenColorMapIndex_ignoresIt() throws Exception {
        final var chunk = load("OFF\n3 1 0\n0 0 0\n1 0 0\n0 1 0\n3 0 1 2 7\n").get(0);

        assertFalse(chunk.isColorDataAvailable());
        assertEquals(CORNERS, chunk.getIndicesData().length);
    }

    /**
     * Checks that a face of 1 index is a point.
     *
     * @throws Exception if something fails.
     */
    @Test
    void load_whenFaceOfOneIndex_returnsPoints() throws Exception {
        final var chunk = load("OFF\n3 3 0\n0 0 0\n1 0 0\n0 1 0\n1 0\n1 1\n1 2\n").get(0);

        assertEquals(PrimitiveType.POINTS, chunk.getPrimitiveType());
        assertEquals(COORDS, chunk.getVerticesCoordinatesData().length / COORDS);
    }

    /**
     * Checks that a face of 2 indices is a line.
     *
     * @throws Exception if something fails.
     */
    @Test
    void load_whenFaceOfTwoIndices_returnsLines() throws Exception {
        final var chunk = load("OFF\n3 2 0\n0 0 0\n1 0 0\n0 1 0\n2 0 1\n2 1 2\n").get(0);

        assertEquals(PrimitiveType.LINES, chunk.getPrimitiveType());
        assertEquals(QUAD_VERTICES, chunk.getIndicesData().length);
    }

    /**
     * Checks that a file without faces is a point cloud with one point for each vertex.
     *
     * @throws Exception if something fails.
     */
    @Test
    void load_whenNoFaces_returnsPointCloud() throws Exception {
        final var chunks = load("OFF\n4 0 0\n" + QUAD);

        assertEquals(1, chunks.size());
        assertEquals(PrimitiveType.POINTS, chunks.get(0).getPrimitiveType());
        assertEquals(QUAD_VERTICES, chunks.get(0).getVerticesCoordinatesData().length / COORDS);
    }

    /**
     * Checks that a point cloud keeps the colours of its vertices.
     *
     * @throws Exception if something fails.
     */
    @Test
    void load_whenNoFacesAndColors_returnsColoredPoints() throws Exception {
        final var chunk = load("COFF\n2 0 0\n0 0 0 255 0 0\n1 0 0 0 255 0\n").get(0);

        assertEquals(PrimitiveType.POINTS, chunk.getPrimitiveType());
        assertArrayEquals(new short[]{FULL, 0, 0, 0, FULL, 0}, chunk.getColorData());
    }

    /**
     * Checks that a file without vertices and faces gives no chunks.
     *
     * @throws Exception if something fails.
     */
    @Test
    void load_whenNoVerticesAndFaces_returnsNothing() throws Exception {
        assertTrue(load("OFF\n0 0 0\n").isEmpty());
        assertTrue(load("OFF\n0 0\n").isEmpty());
    }

    /**
     * Checks that vertices not used by faces are not returned.
     *
     * @throws Exception if something fails.
     */
    @Test
    void load_whenUnusedVertex_isNotReturned() throws Exception {
        final var chunk = load("OFF\n4 1 0\n0 0 0\n1 0 0\n0 1 0\n5 5 5\n3 0 1 2\n").get(0);

        assertEquals(CORNERS, chunk.getVerticesCoordinatesData().length / COORDS);
    }

    /**
     * Checks that chunks are split when they exceed the maximum number of vertices.
     *
     * @throws Exception if something fails.
     */
    @Test
    void load_whenChunkIsTooBig_splitsIt() throws Exception {
        final var file = write(read("assimp-Cube.off"));
        try (var loader = new OFFLoader(file, SMALL_CHUNK)) {
            final var chunks = loadAll(loader);

            assertTrue(chunks.size() > 1);
            assertEquals(CUBE_TRIANGLES, countTriangles(chunks));
            for (final var chunk : chunks) {
                assertTrue(chunk.getVerticesCoordinatesData().length / COORDS <= SMALL_CHUNK);
            }
        }
    }

    /**
     * Checks the committed sample of Assimp, with both readers.
     *
     * @param limit memory limit that selects the reader.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @ValueSource(longs = {STREAMED_LIMIT, MAPPED_LIMIT})
    void load_whenAssimpCube_returnsReferenceCounts(final long limit) throws Exception {
        final var chunks = loadWithLimit(new File(INPUT_FOLDER + "assimp-Cube.off"), limit);

        assertEquals(1, chunks.size());
        assertEquals(CUBE_TRIANGLES, countTriangles(chunks));
        assertEquals(CUBE_VERTICES, chunks.get(0).getVerticesCoordinatesData().length / COORDS);
        assertBounds(chunks.get(0), -ASSIMP_HALF_SIDE, ASSIMP_HALF_SIDE);
        assertFalse(chunks.get(0).isColorDataAvailable());
    }

    /**
     * Checks the authored colour cube, with both readers.
     *
     * @param limit memory limit that selects the reader.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @ValueSource(longs = {STREAMED_LIMIT, MAPPED_LIMIT})
    void load_whenAuthoredColorCube_returnsReferenceCounts(final long limit) throws Exception {
        final var chunks = loadWithLimit(new File(INPUT_FOLDER + "authored-cube.off"), limit);

        assertEquals(1, chunks.size());
        final var chunk = chunks.get(0);
        assertEquals(CUBE_TRIANGLES, countTriangles(chunks));
        assertEquals(CUBE_VERTICES, chunk.getVerticesCoordinatesData().length / COORDS);
        assertEquals(RGBA, chunk.getColorComponents());
        assertEquals(CUBE_VERTICES * RGBA, chunk.getColorData().length);
        assertBounds(chunk, -1.0f, 1.0f);
        // the first vertex is red
        assertEquals(FULL, chunk.getColorData()[0]);
        assertEquals(0, chunk.getColorData()[1]);
    }

    /**
     * Checks that both readers give the same chunks for a file that is read twice because of its face colours.
     *
     * @throws Exception if something fails.
     */
    @Test
    void load_whenFaceColorsAndBothReaders_returnsTheSame() throws Exception {
        final var file = write("OFF\n4 2 0\n" + QUAD + "3 0 1 2 255 0 0\n3 0 2 3 0 0 255\n");
        final var streamed = loadWithLimit(file, STREAMED_LIMIT).get(0);
        final var mapped = loadWithLimit(file, MAPPED_LIMIT).get(0);

        assertArrayEquals(streamed.getVerticesCoordinatesData(), mapped.getVerticesCoordinatesData(),
                ABSOLUTE_ERROR);
        assertArrayEquals(streamed.getColorData(), mapped.getColorData());
        assertArrayEquals(streamed.getIndicesData(), mapped.getIndicesData());
    }

    /**
     * Checks that progress is notified, never decreases and ends at 1.
     *
     * @throws Exception if something fails.
     */
    @Test
    void load_whenListener_notifiesStartProgressAndEnd() throws Exception {
        final var listener = mock(GeometryLoaderListener.class);
        final var progress = new ArrayList<Float>();
        org.mockito.Mockito.doAnswer(invocation -> {
            progress.add(invocation.getArgument(1, Float.class));
            return null;
        }).when(listener).onLoadProgressChange(any(), anyFloat());
        final var file = write(read("authored-cube.off"));
        try (var loader = new OFFLoader(file, listener)) {
            loadAll(loader);
        }

        verify(listener, times(1)).onLoadStart(any());
        verify(listener, times(1)).onLoadEnd(any());
        verify(listener, atLeastOnce()).onLoadProgressChange(any(), anyFloat());
        assertEquals(1.0f, progress.get(progress.size() - 1), ABSOLUTE_ERROR);
        for (var i = 1; i < progress.size(); i++) {
            assertTrue(progress.get(i) >= progress.get(i - 1));
        }
    }

    /**
     * Checks that a loader can load again after a failure and does not keep temporary files.
     *
     * @throws Exception if something fails.
     */
    @Test
    void load_whenFailure_unlocksAndReleasesFiles() throws Exception {
        final var bad = write("OFF\n3 1 0\n0 0 0\n");
        try (var loader = new OFFLoader(bad)) {
            assertThrows(LoaderException.class, loader::load);

            assertFalse(loader.isLocked());
            assertFalse(loader.hasTemporaryFiles());
            loader.setFile(write("OFF\n4 1 0\n" + QUAD + "4 0 1 2 3\n"));
            assertEquals(QUAD_TRIANGLES, countTriangles(loadAll(loader)));
            assertFalse(loader.hasTemporaryFiles());
        }
    }

    /**
     * Checks that files that cannot be interpreted are a loader exception.
     *
     * @param name    description of the case.
     * @param content content of the file.
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("malformedFiles")
    void load_whenMalformed_throwsLoaderException(final String name, final String content) {
        assertThrows(LoaderException.class, () -> load(content), name);
    }

    /**
     * Checks that variants that are not supported name the problem.
     *
     * @throws Exception if something fails.
     */
    @Test
    void load_whenUnsupportedVariants_explainsWhy() throws Exception {
        final var binary = assertThrows(LoaderException.class, () -> load("OFF BINARY\n"));
        final var fourD = assertThrows(LoaderException.class, () -> load("4OFF\n1 0 0\n0 0 0 1\n"));
        final var nD = assertThrows(LoaderException.class, () -> load("nOFF\n3\n1 0 0\n0 0 0\n"));
        final var stFourD = assertThrows(LoaderException.class, () -> load("STCN4OFF\n1 0 0\n"));

        assertTrue(binary.getMessage().contains("Binary"));
        assertTrue(fourD.getMessage().contains("4OFF"));
        assertTrue(nD.getMessage().contains("nOFF"));
        assertNotNull(stFourD.getMessage());
    }

    /**
     * Provides content that is not a valid OFF file.
     *
     * @return names and contents.
     */
    private static Stream<Arguments> malformedFiles() {
        return Stream.of(
                Arguments.of("empty", ""),
                Arguments.of("only comments", "# nothing\n\n"),
                Arguments.of("not OFF", "v 0 0 0\n"),
                Arguments.of("PLY", "ply\nformat ascii 1.0\n"),
                Arguments.of("keyword without counts", "OFF\n"),
                Arguments.of("one count", "OFF\n3\n"),
                Arguments.of("negative count", "OFF\n-3 1 0\n"),
                Arguments.of("decimal count", "OFF\n3.5 1 0\n"),
                Arguments.of("malformed count", "OFF\n3 x 0\n"),
                Arguments.of("too many vertices", "OFF\n4294967296 0 0\n"),
                Arguments.of("truncated vertices", "OFF\n3 1 0\n0 0 0\n1 0 0\n"),
                Arguments.of("truncated faces", "OFF\n3 2 0\n0 0 0\n1 0 0\n0 1 0\n3 0 1 2\n"),
                Arguments.of("vertex with 2 values", "OFF\n3 1 0\n0 0\n1 0 0\n0 1 0\n3 0 1 2\n"),
                Arguments.of("vertex without normal", "NOFF\n3 1 0\n0 0 0 0 0 1\n1 0 0\n0 1 0 0 0 1\n3 0 1 2\n"),
                Arguments.of("vertex without colour", "COFF\n3 1 0\n0 0 0 1 1\n1 0 0 1 1 1\n0 1 0 1 1 1\n3 0 1 2\n"),
                Arguments.of("vertex without texture", "STOFF\n3 1 0\n0 0 0 1\n1 0 0 1 1\n0 1 0 1 1\n3 0 1 2\n"),
                Arguments.of("malformed vertex", "OFF\n3 1 0\n0 0 a\n1 0 0\n0 1 0\n3 0 1 2\n"),
                Arguments.of("infinite vertex", "OFF\n3 1 0\n0 0 inf\n1 0 0\n0 1 0\n3 0 1 2\n"),
                Arguments.of("NaN vertex", "OFF\n3 1 0\n0 0 nan\n1 0 0\n0 1 0\n3 0 1 2\n"),
                Arguments.of("face without indices", "OFF\n3 1 0\n0 0 0\n1 0 0\n0 1 0\n3 0 1\n"),
                Arguments.of("face of zero corners", "OFF\n3 1 0\n0 0 0\n1 0 0\n0 1 0\n0\n"),
                Arguments.of("face with negative corners", "OFF\n3 1 0\n0 0 0\n1 0 0\n0 1 0\n-3 0 1 2\n"),
                Arguments.of("face with decimal corners", "OFF\n3 1 0\n0 0 0\n1 0 0\n0 1 0\n3.0 0 1 2\n"),
                Arguments.of("index over the vertices", "OFF\n3 1 0\n0 0 0\n1 0 0\n0 1 0\n3 0 1 3\n"),
                Arguments.of("negative index", "OFF\n3 1 0\n0 0 0\n1 0 0\n0 1 0\n3 0 1 -1\n"),
                Arguments.of("decimal index", "OFF\n3 1 0\n0 0 0\n1 0 0\n0 1 0\n3 0 1 2.0\n"),
                Arguments.of("index with faces of colour", "OFF\n3 1 0\n0 0 0\n1 0 0\n0 1 0\n3 0 1 3 1 1 1\n"),
                Arguments.of("malformed face", "OFF\n3 1 0\n0 0 0\n1 0 0\n0 1 0\n3 0 1 b\n"),
                Arguments.of("too long number", "OFF\n3 1 0\n" + "1".repeat(LONG_NUMBER)
                        + " 0 0\n1 0 0\n0 1 0\n3 0 1 2\n"));
    }

    /**
     * Checks the bounds of a chunk, which has the same minimum and maximum in each axis.
     *
     * @param chunk chunk.
     * @param min   expected minimum.
     * @param max   expected maximum.
     */
    private static void assertBounds(final DataChunk chunk, final float min, final float max) {
        assertEquals(min, chunk.getMinX(), ABSOLUTE_ERROR);
        assertEquals(min, chunk.getMinY(), ABSOLUTE_ERROR);
        assertEquals(min, chunk.getMinZ(), ABSOLUTE_ERROR);
        assertEquals(max, chunk.getMaxX(), ABSOLUTE_ERROR);
        assertEquals(max, chunk.getMaxY(), ABSOLUTE_ERROR);
        assertEquals(max, chunk.getMaxZ(), ABSOLUTE_ERROR);
    }

    /**
     * Writes content to a file and loads it.
     *
     * @param content content of the file.
     * @return loaded chunks.
     * @throws Exception if something fails.
     */
    private List<DataChunk> load(final String content) throws Exception {
        return loadWithLimit(write(content), MAPPED_LIMIT);
    }

    /**
     * Reads a fixture file.
     *
     * @param name name of the file.
     * @return its content.
     * @throws IOException if the file cannot be read.
     */
    private static String read(final String name) throws IOException {
        return Files.readString(Path.of(INPUT_FOLDER + name), StandardCharsets.UTF_8);
    }

    /**
     * Writes a file named {@code test.off}.
     *
     * @param content content of the file.
     * @return file.
     * @throws IOException if the file cannot be written.
     */
    private File write(final String content) throws IOException {
        return write(content, "test.off");
    }

    /**
     * Writes a file.
     *
     * @param content content of the file.
     * @param name    name of the file.
     * @return file.
     * @throws IOException if the file cannot be written.
     */
    private File write(final String content, final String name) throws IOException {
        final var file = folder.resolve(name).toFile();
        Files.writeString(file.toPath(), content, StandardCharsets.UTF_8);
        return file;
    }

    /**
     * Loads every chunk of a loader.
     *
     * @param loader loader to load from.
     * @return loaded chunks.
     * @throws Exception if something fails.
     */
    private static List<DataChunk> loadAll(final OFFLoader loader) throws Exception {
        final var result = new ArrayList<DataChunk>();
        final var iterator = loader.load();
        while (iterator.hasNext()) {
            result.add(iterator.next());
        }
        return result;
    }

    /**
     * Loads a file with a memory limit.
     *
     * @param f     file to load.
     * @param limit limit to keep files in memory.
     * @return loaded chunks.
     * @throws Exception if something fails.
     */
    private static List<DataChunk> loadWithLimit(final File f, final long limit) throws Exception {
        try (var loader = new OFFLoader()) {
            loader.setFileSizeLimitToKeepInMemory(limit);
            loader.setFile(f);
            return loadAll(loader);
        }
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
}
