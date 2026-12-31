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
import com.irurueta.geometry.io.internal.core.GeometryFormatDetector;
import com.irurueta.geometry.io.internal.usd.USDASceneReader;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.IntFunction;
import java.util.function.IntUnaryOperator;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;


import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * Unit tests for {@link USDZReader}.
 */
class USDZReaderTest {

    /**
     * Name of the OBJ file with materials and textures.
     */
    private static final String TEXTURED_OBJ = "M1112.obj";

    /**
     * Name of the material library of the OBJ file with materials and textures.
     */
    private static final String TEXTURED_MTL = "M1112.mtl";

    /**
     * Name of the JPEG image used by the OBJ file with materials and textures.
     */
    private static final String JPEG_IMAGE = "hierronegro.jpg";

    /**
     * Number of components of an RGBA colour.
     */
    private static final int RGBA_COMPONENTS = 4;

    /**
     * Number of vertices of a triangle.
     */
    private static final int TRIANGLE_VERTICES = 3;

    /**
     * Number of triangles of the long mesh.
     */
    private static final int LONG_TRIANGLES = 50;

    /**
     * Tolerance to compare floats.
     */
    private static final float DELTA = 1e-5f;

    /**
     * Unit of the files that the tests write.
     */
    private static final double METERS_PER_UNIT = 0.5;

    /**
     * Index of the last row and column of a 4x4 matrix.
     */
    private static final int MATRIX_LAST = 3;

    /**
     * Displacement of the transformed chunk along X.
     */
    private static final float SHIFT = 10.0f;

    /**
     * Prefix of the names of the temporary files of the staged data.
     */
    private static final String TEMPORARY_PREFIX = "irurueta-json-";

    /**
     * Start of a layer written by hand.
     */
    private static final String START = "#usda 1.0\n(\n    metersPerUnit = 1\n    upAxis = \"Z\"\n)\n";

    /**
     * A mesh with a triangle, written by hand.
     */
    private static final String HAND_TRIANGLE = """
            def Mesh "m"
            {
                int[] faceVertexCounts = [3]
                int[] faceVertexIndices = [0, 1, 2]
                point3f[] points = [(0, 0, 0), (1, 0, 0), (0, 1, 0)]
            }
            """;

    /**
     * A mesh with a quad.
     */
    private static final String HAND_QUAD = """
            def Mesh "q"
            {
                int[] faceVertexCounts = [4]
                int[] faceVertexIndices = [0, 1, 2, 3]
                point3f[] points = [(0, 0, 0), (1, 0, 0), (1, 1, 0), (0, 1, 0)]
            }
            """;

    /**
     * Positions of the points of two quads that share an edge.
     */
    private static final float[][] TWO_QUADS_POINTS = {
            {0, 0, 0}, {1, 0, 0}, {1, 1, 0}, {0, 1, 0}, {2, 0, 0}, {2, 1, 0}
    };

    /**
     * Point of each corner of two quads that share an edge.
     */
    private static final int[] TWO_QUADS_CORNERS = {0, 1, 2, 3, 1, 4, 5, 2};

    /**
     * Corner of each corner of the triangles of two quads.
     */
    private static final int[] TWO_QUADS_TRIANGLES = {0, 1, 2, 0, 2, 3, 4, 5, 6, 4, 6, 7};

    /**
     * Number of corners of a quad.
     */
    private static final int QUAD_CORNERS = 4;

    /**
     * Value of the second coordinate of the texture coordinates of the tests.
     */
    private static final float V = 0.5f;

    /**
     * Value of the second coordinate of the second texture coordinates of the tests.
     */
    private static final float SECOND_V = 1.5f;

    /**
     * Value of the green component of the colors of the tests.
     */
    private static final float GREEN = 0.25f;

    /**
     * Divisor that gives the opacity of an element.
     */
    private static final float OPACITY_DIVISOR = 10.0f;

    /**
     * Value of the extra attribute of the first element.
     */
    private static final float EXTRA_BASE = 100.0f;

    /**
     * Number of quads of the strip that is returned in several chunks.
     */
    private static final int STRIP_QUADS = 4;

    /**
     * Number of extra indexed primvars with which a corner needs too many indices.
     */
    private static final int TOO_MANY_PRIMVARS = 32;

    /**
     * Scene written by hand in the form that another tool exports, with Z up and centimeters.
     */
    private static final String OTHER_TOOL_SCENE = "usd/authored-static-scene.usda";

    /**
     * The same scene written as glTF, which has Y up and meters.
     */
    private static final String OTHER_TOOL_GLTF = "gltf/authored-static-scene.gltf";

    /**
     * Unit declared by the scene of another tool.
     */
    private static final double OTHER_TOOL_METERS_PER_UNIT = 0.01;

    /**
     * Triangles of the scene of another tool: two for each of the six faces of a box and of a floor.
     */
    private static final int OTHER_TOOL_TRIANGLES = 14;

    /**
     * Tolerance to compare positions of the scene of another tool, in meters.
     */
    private static final double POSITION_TOLERANCE = 1e-5;

    /**
     * Folder for the files that tests create.
     */
    @TempDir
    Path tempDir;

    /**
     * Checks the default state of the reader.
     *
     * @throws Exception never happens.
     */
    @Test
    void constructor_whenCreated_hasDefaultState() throws Exception {
        final var listener = mock(GeometryReaderListener.class);
        final var file = layer("a.usda", START + HAND_TRIANGLE);

        try (var empty = new USDZReader();
             var withFile = new USDZReader(file);
             var withListener = new USDZReader(listener);
             var both = new USDZReader(file, listener)) {
            assertFalse(empty.isReady());
            assertFalse(withListener.isReady());
            assertTrue(withFile.isReady());
            assertTrue(both.isReady());
            assertSame(listener, both.getListener());
            assertNull(empty.getMetersPerUnit());
            assertNull(withFile.getUpAxis());
            assertEquals(GeometryFormat.USDZ, empty.getGeometryFormat());
            assertEquals(GeometryReader.DEFAULT_MAX_VERTICES_IN_CHUNK, empty.getMaxVerticesInChunk());
            assertFalse(withFile.hasTemporaryFiles());
            assertFalse(withFile.isPackaged());
            assertNull(withFile.getTextureFileName());
        }
    }

    /**
     * Checks that text layers and packages with a text layer are valid and that other files are not, without locking
     * the reader.
     *
     * @throws Exception never happens.
     */
    @Test
    void isValidFile_whenUsdaOrNot_returnsExpectedResult() throws Exception {
        final var plain = layer("a.usda", START + HAND_TRIANGLE);
        final var packaged = write(triangleSource(), "a.usdz", USDLayerEncoding.USDA, true);
        final var crate = write(triangleSource(), "a.usdc", USDLayerEncoding.USDC, false);
        final var packagedCrate = write(triangleSource(), "b.usdz", USDLayerEncoding.USDC, true);
        final var text = layer("a.txt", "hello world");
        final var notLayer = zip("c.usdz", "readme.txt", "hello");

        for (final var expected : List.of(plain, packaged)) {
            try (var reader = new USDZReader(expected)) {
                assertTrue(reader.isValidFile());
                assertFalse(reader.isLocked());
            }
        }
        for (final var rejected : List.of(crate, packagedCrate, text, notLayer)) {
            try (var reader = new USDZReader(rejected)) {
                assertFalse(reader.isValidFile());
            }
        }
    }

    /**
     * Checks that validating needs a file and that a locked reader cannot validate.
     *
     * @throws Exception never happens.
     */
    @Test
    void isValidFile_whenNoFileOrLocked_throws() throws Exception {
        try (var empty = new USDZReader();
             var reader = new USDZReader(layer("a.usda", START + HAND_TRIANGLE))) {
            assertThrows(IOException.class, empty::isValidFile);

            reader.read();

            assertThrows(LockedException.class, reader::isValidFile);
        }
    }

    /**
     * Checks that reading needs a file and cannot be started twice.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenNotReadyOrLocked_throws() throws Exception {
        try (var empty = new USDZReader();
             var reader = new USDZReader(layer("a.usda", START + HAND_TRIANGLE))) {
            assertThrows(NotReadyException.class, empty::read);

            reader.read();

            assertTrue(reader.isLocked());
            assertThrows(LockedException.class, reader::read);
            assertThrows(LockedException.class, () -> reader.setMaxVerticesInChunk(TRIANGLE_VERTICES));
        }
    }

    /**
     * Checks that a file that is not valid throws, unlocks the reader and leaves no temporary files.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenInvalidFile_throwsGeometryDataExceptionAndUnlocks() throws Exception {
        final var before = temporaryFiles();
        final var broken = layer("broken.usda", START + "def Mesh \"m\" {\n int[] faceVertexCounts = [4]\n"
                + " int[] faceVertexIndices = [0, 1, 2, 3]\n point3f[] points = [(0, 0, 0)]\n}\n");
        final var garbage = layer("garbage.usda", "#usda 1.0\n((((");
        final var notPackage = zip("none.usdz", "readme.txt", "hello");

        for (final var file : List.of(broken, garbage, notPackage)) {
            try (var reader = new USDZReader(file)) {
                assertThrows(GeometryDataException.class, reader::read);

                assertFalse(reader.isLocked());
                assertFalse(reader.hasTemporaryFiles());
                assertFalse(reader.isPackaged());
            }
        }
        assertEquals(before, temporaryFiles());
    }

    /**
     * Checks that a USDC layer, plain or in a package, is detected but fails clearly.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenUsdcLayer_failsSayingItCannotBeRead() throws Exception {
        final var before = temporaryFiles();

        for (final var file : List.of(write(triangleSource(), "a.usdc", USDLayerEncoding.USDC, false),
                write(triangleSource(), "a.usdz", USDLayerEncoding.USDC, true))) {
            assertEquals(GeometryFormat.USDZ, GeometryFormatDetector.detect(file));
            try (var reader = GeometryReader.create(file, null)) {
                assertTrue(reader instanceof USDZReader);
                assertFalse(reader.isValidFile());

                final var e = assertThrows(GeometryDataException.class, reader::read);

                assertTrue(e.getMessage().contains("USDC"));
                assertFalse(reader.isLocked());
            }
        }
        assertEquals(before, temporaryFiles());
    }

    /**
     * Checks that a layer without geometry ends at once.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenNoPrims_endsAtOnce() throws Exception {
        final var listener = mock(GeometryReaderListener.class);
        try (var reader = new USDZReader(layer("empty.usda", START), listener)) {
            final var iterator = reader.read();

            assertFalse(iterator.hasNext());
            assertThrows(NotAvailableException.class, iterator::next);
            assertFalse(reader.isLocked());
            assertFalse(reader.hasTemporaryFiles());
            verify(listener).onReadEnd(reader);
        }
    }

    /**
     * Checks that what {@link USDZWriter} writes as USDA, plain or in a package, is read back equal.
     *
     * @throws Exception never happens.
     */
    @Test
    void next_whenWrittenByUSDZWriter_returnsSameData() throws Exception {
        final var first = triangle(0.0f);
        first.setName("first");
        first.setNormalsData(new float[]{0, 0, 1, 0, 0, 1, 0, 0, 1});
        first.setTextureCoordinatesData(new float[]{0, 0, 1, 0, 0, 0.25f});
        first.setSecondTextureCoordinatesData(new float[]{0.5f, 0.5f, 1, 1, 0, 1});
        first.addVertexAttribute(new VertexAttribute("weight", 1, new float[]{1, 2, 3}));
        final var second = triangle(2.0f);
        second.setName("second");
        final var colored = triangle(4.0f);
        colored.setColorComponents(RGBA_COMPONENTS);
        colored.setFloatColorData(new float[]{1, 0, 0, 1, 0, 1, 0, 1, 0, 0, 1, 0.5f});

        for (final var packaged : List.of(false, true)) {
            final var file = write(sourceOf(first, second, colored), packaged ? "r.usdz" : "r.usda",
                    USDLayerEncoding.USDA, packaged, METERS_PER_UNIT, USDUpAxis.Z);
            try (var reader = new USDZReader(file)) {
                final var chunks = readAll(reader);

                assertEquals(Double.valueOf(METERS_PER_UNIT), reader.getMetersPerUnit());
                assertEquals(USDUpAxis.Z, reader.getUpAxis());
                assertEquals(TRIANGLE_VERTICES, chunks.size());
                assertEquals("first", chunks.get(0).getName());
                assertEquals("second", chunks.get(1).getName());
                for (var i = 0; i < chunks.size(); i++) {
                    final var expected = List.of(first, second, colored).get(i);
                    assertEquals(PrimitiveType.TRIANGLES, chunks.get(i).getPrimitiveType());
                    assertArrayEquals(expected.getVerticesCoordinatesData(),
                            chunks.get(i).getVerticesCoordinatesData(), DELTA);
                    assertArrayEquals(expected.getIndicesData(), chunks.get(i).getIndicesData());
                    assertFalse(chunks.get(i).isTransformAvailable());
                    assertEquals(2.0f * i, chunks.get(i).getMinX(), DELTA);
                    assertEquals(2.0f * i + 1.0f, chunks.get(i).getMaxX(), DELTA);
                }
                assertArrayEquals(first.getNormalsData(), chunks.get(0).getNormalsData(), DELTA);
                assertArrayEquals(first.getTextureCoordinatesData(), chunks.get(0).getTextureCoordinatesData(), DELTA);
                assertArrayEquals(first.getSecondTextureCoordinatesData(),
                        chunks.get(0).getSecondTextureCoordinatesData(), DELTA);
                assertEquals(1, chunks.get(0).getVertexAttributes().size());
                assertEquals("weight", chunks.get(0).getVertexAttributes().get(0).getName());
                assertArrayEquals(new float[]{1, 2, 3}, chunks.get(0).getVertexAttributes().get(0).getValues(), DELTA);
                assertTrue(chunks.get(2).isFloatColorDataAvailable());
                assertEquals(RGBA_COMPONENTS, chunks.get(2).getColorComponents());
                assertArrayEquals(colored.getFloatColorData(), chunks.get(2).getFloatColorData(), DELTA);
                assertFalse(chunks.get(0).isFloatColorDataAvailable());
            }
        }
    }

    /**
     * Checks that chunks of points and lines are read back.
     *
     * @throws Exception never happens.
     */
    @Test
    void next_whenPointsAndLines_returnsThem() throws Exception {
        final var points = new DataChunk();
        points.setVerticesCoordinatesData(new float[]{0, 0, 0, 1, 1, 1, 2, 2, 2});
        points.setPrimitiveType(PrimitiveType.POINTS);
        points.setColorComponents(TRIANGLE_VERTICES);
        points.setFloatColorData(new float[]{1, 0, 0, 0, 1, 0, 0, 0, 1});
        final var lines = new DataChunk();
        lines.setVerticesCoordinatesData(new float[]{0, 0, 0, 1, 0, 0, 1, 0, 0, 1, 1, 0});
        lines.setPrimitiveType(PrimitiveType.LINES);
        final var file = write(sourceOf(points, lines), "pl.usda", USDLayerEncoding.USDA, false);

        try (var reader = new USDZReader(file)) {
            final var chunks = readAll(reader);

            assertEquals(2, chunks.size());
            assertEquals(PrimitiveType.POINTS, chunks.get(0).getPrimitiveType());
            assertFalse(chunks.get(0).isIndicesDataAvailable());
            assertArrayEquals(points.getVerticesCoordinatesData(), chunks.get(0).getVerticesCoordinatesData(), DELTA);
            assertArrayEquals(points.getFloatColorData(), chunks.get(0).getFloatColorData(), DELTA);
            assertEquals(TRIANGLE_VERTICES, chunks.get(0).getColorComponents());
            assertEquals(PrimitiveType.LINES, chunks.get(1).getPrimitiveType());
            assertArrayEquals(lines.getVerticesCoordinatesData(), chunks.get(1).getVerticesCoordinatesData(), DELTA);
        }
    }

    /**
     * Checks that constant arrays are expanded to every vertex and that opacities become the fourth component.
     *
     * @throws Exception never happens.
     */
    @Test
    void next_whenConstantArraysAndOpacity_expandsThem() throws Exception {
        final var file = layer("constant.usda", START + """
                def Mesh "m"
                {
                    int[] faceVertexCounts = [3]
                    int[] faceVertexIndices = [0, 1, 2]
                    point3f[] points = [(0, 0, 0), (1, 0, 0), (0, 1, 0)]
                    color3f[] primvars:displayColor = [(1, 0.5, 0)] (interpolation = "constant")
                    float[] primvars:displayOpacity = [0.25] (interpolation = "constant")
                    normal3f[] normals = [(0, 0, 1)] (interpolation = "constant")
                    float[] primvars:weight = [7] (interpolation = "constant")
                }
                def Points "p"
                {
                    point3f[] points = [(0, 0, 0), (1, 0, 0)]
                    float[] primvars:displayOpacity = [0.5, 1] (interpolation = "vertex")
                }
                """);

        try (var reader = new USDZReader(file)) {
            final var chunks = readAll(reader);

            assertEquals(2, chunks.size());
            assertEquals(RGBA_COMPONENTS, chunks.get(0).getColorComponents());
            assertArrayEquals(new float[]{1, 0.5f, 0, 0.25f, 1, 0.5f, 0, 0.25f, 1, 0.5f, 0, 0.25f},
                    chunks.get(0).getFloatColorData(), DELTA);
            assertArrayEquals(new float[]{0, 0, 1, 0, 0, 1, 0, 0, 1}, chunks.get(0).getNormalsData(), DELTA);
            assertArrayEquals(new float[]{7, 7, 7}, chunks.get(0).getVertexAttributes().get(0).getValues(), DELTA);
            assertArrayEquals(new float[]{1, 1, 1, 0.5f, 1, 1, 1, 1}, chunks.get(1).getFloatColorData(), DELTA);
            assertEquals("m", chunks.get(0).getName());
        }
    }

    /**
     * Checks that the transforms of the ancestors are applied to the data, and that a reflection flips the winding.
     *
     * @throws Exception never happens.
     */
    @Test
    void next_whenTransforms_appliesThem() throws Exception {
        final var file = layer("xform.usda", START + """
                def Xform "a"
                {
                    matrix4d xformOp:transform = ( (1, 0, 0, 0), (0, 1, 0, 0), (0, 0, 1, 0), (10, 0, 0, 1) )
                    uniform token[] xformOpOrder = ["xformOp:transform"]
                    def Scope "s"
                    {
                        def Mesh "m"
                        {
                            int[] faceVertexCounts = [3]
                            int[] faceVertexIndices = [0, 1, 2]
                            point3f[] points = [(0, 0, 0), (1, 0, 0), (0, 1, 0)]
                            normal3f[] normals = [(0, 0, 1), (0, 0, 1), (0, 0, 1)]
                        }
                        def Mesh "r"
                        {
                            matrix4d xformOp:transform = ( (-1, 0, 0, 0), (0, 1, 0, 0), (0, 0, 1, 0), (0, 0, 0, 1) )
                            uniform token[] xformOpOrder = ["xformOp:transform"]
                            int[] faceVertexCounts = [3]
                            int[] faceVertexIndices = [0, 1, 2]
                            point3f[] points = [(0, 0, 0), (1, 0, 0), (0, 1, 0)]
                        }
                    }
                }
                """);

        try (var reader = new USDZReader(file)) {
            final var chunks = readAll(reader);

            assertEquals(2, chunks.size());
            assertArrayEquals(new float[]{SHIFT, 0, 0, SHIFT + 1, 0, 0, SHIFT, 1, 0},
                    chunks.get(0).getVerticesCoordinatesData(), DELTA);
            assertArrayEquals(new int[]{0, 1, 2}, chunks.get(0).getIndicesData());
            assertFalse(chunks.get(0).isTransformAvailable());
            assertArrayEquals(new float[]{SHIFT, 0, 0, SHIFT - 1, 0, 0, SHIFT, 1, 0},
                    chunks.get(1).getVerticesCoordinatesData(), DELTA);
            assertArrayEquals(new int[]{0, 2, 1}, chunks.get(1).getIndicesData());
        }
    }

    /**
     * Checks that a chunk with a transform written by {@link USDZWriter} is read with the transform applied.
     *
     * @throws Exception never happens.
     */
    @Test
    void next_whenWrittenWithTransform_returnsTransformedData() throws Exception {
        final var chunk = triangle(0.0f);
        final var matrix = Matrix.identity(4, 4);
        matrix.setElementAt(0, MATRIX_LAST, SHIFT);
        chunk.setTransform(new ProjectiveTransformation3D(matrix));
        final var file = write(sourceOf(chunk), "t.usda", USDLayerEncoding.USDA, false);

        try (var reader = new USDZReader(file)) {
            final var chunks = readAll(reader);

            assertEquals(1, chunks.size());
            assertArrayEquals(new float[]{SHIFT, 0, 0, SHIFT + 1, 0, 0, SHIFT, 1, 0},
                    chunks.get(0).getVerticesCoordinatesData(), DELTA);
            assertFalse(chunks.get(0).isTransformAvailable());
        }
    }

    /**
     * Checks that a mesh over the limit is returned in pieces, in any order of the faces, and that temporary files are
     * deleted at the end.
     *
     * @throws Exception never happens.
     */
    @Test
    void next_whenOverLimit_returnsPiecesAndDeletesTemporaryFiles() throws Exception {
        final var vertices = new float[(LONG_TRIANGLES + 2) * TRIANGLE_VERTICES];
        for (var i = 0; i < LONG_TRIANGLES + 2; i++) {
            vertices[i * TRIANGLE_VERTICES] = i;
            vertices[i * TRIANGLE_VERTICES + 1] = i % 2;
        }
        final var indices = new int[LONG_TRIANGLES * TRIANGLE_VERTICES];
        for (var t = 0; t < LONG_TRIANGLES; t++) {
            // faces refer to vertices far from each other and in a scattered order
            final var base = (t * 7) % LONG_TRIANGLES;
            indices[t * TRIANGLE_VERTICES] = base;
            indices[t * TRIANGLE_VERTICES + 1] = base + 1;
            indices[t * TRIANGLE_VERTICES + 2] = base + 2;
        }
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(vertices);
        chunk.setIndicesData(indices);
        chunk.setPrimitiveType(PrimitiveType.TRIANGLES);
        final var file = write(sourceOf(chunk), "long.usda", USDLayerEncoding.USDA, false);
        final var before = temporaryFiles();

        try (var reader = new USDZReader(file)) {
            reader.setMaxVerticesInChunk(TRIANGLE_VERTICES * TRIANGLE_VERTICES);
            final var chunks = readAll(reader);

            var triangles = 0;
            for (final var piece : chunks) {
                assertTrue(piece.getVerticesCoordinatesData().length / TRIANGLE_VERTICES
                        <= TRIANGLE_VERTICES * TRIANGLE_VERTICES);
                final var data = piece.getVerticesCoordinatesData();
                for (var i = 0; i < piece.getIndicesData().length; i++) {
                    final var corner = piece.getIndicesData()[i];
                    // the x coordinate is the stored index of the vertex
                    final var original = (int) data[corner * TRIANGLE_VERTICES];
                    assertEquals(indices[triangles * TRIANGLE_VERTICES + i], original);
                }
                triangles += piece.getIndicesData().length / TRIANGLE_VERTICES;
            }
            assertTrue(chunks.size() > 1);
            assertEquals(LONG_TRIANGLES, triangles);
            assertFalse(reader.hasTemporaryFiles());
        }
        assertEquals(before, temporaryFiles());
    }

    /**
     * Checks that every image used is delivered once, with its asset path, bytes and size, both from a package and
     * from next to a plain layer.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenTexturesWithListener_deliversEachImageOnce() throws Exception {
        for (final var packaged : List.of(true, false)) {
            final var file = texturedFile(packaged);
            final var delivered = tempDir.resolve("delivered" + packaged + ".jpg").toFile();
            final var names = new ArrayList<String>();
            final var listener = mock(USDZReaderListener.class);
            doAnswer(invocation -> {
                names.add(invocation.<USDZReader>getArgument(0).getTextureFileName());
                return delivered;
            }).when(listener).onTextureReceived(any(), anyInt(), anyInt(), anyInt());
            doReturn(true).when(listener).onTextureDataAvailable(any(), any(), anyInt(), anyInt(), anyInt());

            try (var reader = new USDZReader(file, listener)) {
                final var chunks = readAll(reader);

                assertFalse(chunks.isEmpty());
                verify(listener, times(1)).onTextureReceived(eq(reader), eq(0), anyInt(), anyInt());
                verify(listener, times(1)).onTextureDataAvailable(eq(reader), eq(delivered), eq(0), anyInt(),
                        anyInt());
                assertEquals(1, names.size());
                assertNotNull(names.get(0));
                assertNull(reader.getTextureFileName());
                assertArrayEquals(Files.readAllBytes(TestFiles.get("obj/" + JPEG_IMAGE).toPath()),
                        Files.readAllBytes(delivered.toPath()));
                final var material = chunks.stream().map(DataChunk::getMaterial).filter(m -> m != null
                        && m.isBaseColorTextureMapAvailable()).findFirst().orElseThrow();
                assertEquals(names.get(0), material.getBaseColorTextureMap().getFileName());
            }
        }
    }

    /**
     * Checks that images are not delivered when there is no suitable listener, when the listener skips them, when the
     * image is missing or outside the folder, and that a listener that rejects an image makes reading fail.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenNoImageListenerSkipsOrRejects_behavesAsExpected() throws Exception {
        final var file = texturedFile(true);
        final var plain = mock(GeometryReaderListener.class);
        final var skipping = mock(USDZReaderListener.class);
        final var rejecting = mock(USDZReaderListener.class);
        doReturn(tempDir.resolve("rejected.jpg").toFile()).when(rejecting)
                .onTextureReceived(any(), anyInt(), anyInt(), anyInt());
        doReturn(false).when(rejecting).onTextureDataAvailable(any(), any(), anyInt(), anyInt(), anyInt());
        final var missing = mock(USDZReaderListener.class);
        final var textured = textured("missing.usda", "missing.jpg");
        final var outside = textured("sub/outside.usda", "../" + JPEG_IMAGE);
        Files.copy(TestFiles.get("obj/" + JPEG_IMAGE).toPath(), tempDir.resolve(JPEG_IMAGE),
                StandardCopyOption.REPLACE_EXISTING);

        try (var withoutImages = new USDZReader(file, plain);
             var skip = new USDZReader(file, skipping);
             var reject = new USDZReader(file, rejecting);
             var absent = new USDZReader(textured, missing);
             var escaping = new USDZReader(outside, missing)) {
            assertFalse(readAll(withoutImages).isEmpty());
            assertFalse(readAll(skip).isEmpty());
            verify(skipping).onTextureReceived(eq(skip), eq(0), anyInt(), anyInt());
            verify(skipping, never()).onTextureDataAvailable(any(), any(), anyInt(), anyInt(), anyInt());
            assertFalse(readAll(absent).isEmpty());
            assertFalse(readAll(escaping).isEmpty());
            verify(missing, never()).onTextureReceived(any(), anyInt(), anyInt(), anyInt());

            assertThrows(GeometryDataException.class, reject::read);
            assertFalse(reject.isLocked());
            assertFalse(reject.hasTemporaryFiles());
            assertNull(reject.getTextureFileName());
        }
    }

    /**
     * Checks that progress never goes back and ends at 1.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenIterated_notifiesProgress() throws Exception {
        final var progress = new ArrayList<Float>();
        final var listener = mock(GeometryReaderListener.class);
        doAnswer(invocation -> {
            progress.add(invocation.getArgument(1));
            return null;
        }).when(listener).onReadProgressChange(any(), any(Float.class));
        try (var reader = new USDZReader(trianglesFile(), listener)) {
            reader.setMaxVerticesInChunk(TRIANGLE_VERTICES);
            readAll(reader);
        }

        assertFalse(progress.isEmpty());
        for (var i = 1; i < progress.size(); i++) {
            assertTrue(progress.get(i) >= progress.get(i - 1));
        }
        assertEquals(1.0f, progress.getLast(), 0.0f);
        assertTrue(progress.size() > TRIANGLE_VERTICES);
        verify(listener).onReadStart(any());
        verify(listener).onReadEnd(any());
    }

    /**
     * Checks that abandoning or closing a reading in progress releases the temporary files and the package, and that
     * the reader can read again.
     *
     * @throws Exception never happens.
     */
    @Test
    void abandonReading_whenReadingInProgress_releasesTemporaryFilesAndReadsAgain() throws Exception {
        final var file = write(trianglesSource(), "many.usdz", USDLayerEncoding.USDA, true);
        final var before = temporaryFiles();
        final var reader = new USDZReader(file);
        reader.setMaxVerticesInChunk(TRIANGLE_VERTICES);
        final var iterator = reader.read();
        iterator.next();
        assertTrue(reader.hasTemporaryFiles());
        assertTrue(reader.isPackaged());
        assertTrue(temporaryFiles().size() > before.size());

        reader.abandonReading();

        assertFalse(reader.hasTemporaryFiles());
        assertFalse(reader.isPackaged());
        assertFalse(reader.isLocked());
        assertEquals(before, temporaryFiles());
        final var again = reader.read();
        assertTrue(again.hasNext());
        again.next();
        assertTrue(reader.hasTemporaryFiles());

        reader.close();

        assertFalse(reader.hasTemporaryFiles());
        assertEquals(before, temporaryFiles());
        assertFalse(reader.hasFile());
    }

    /**
     * Checks that the reader can be used again after a reading ends, and that nothing is left behind.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenReadTwice_returnsSameChunksAndLeavesNoTemporaryFiles() throws Exception {
        final var before = temporaryFiles();

        try (var reader = new USDZReader(trianglesFile())) {
            final var first = readAll(reader);
            assertFalse(reader.hasTemporaryFiles());
            final var second = readAll(reader);

            assertEquals(first.size(), second.size());
            for (var i = 0; i < first.size(); i++) {
                assertArrayEquals(first.get(i).getVerticesCoordinatesData(), second.get(i).getVerticesCoordinatesData(),
                        DELTA);
            }
        }
        assertEquals(before, temporaryFiles());
    }

    /**
     * Checks that a limit of vertices that cannot hold a triangle fails, unlocks and releases everything.
     *
     * @throws Exception never happens.
     */
    @Test
    void next_whenLimitCannotHoldTriangle_throwsAndReleasesFiles() throws Exception {
        final var before = temporaryFiles();

        try (var reader = new USDZReader(layer("a.usda", START + HAND_TRIANGLE))) {
            reader.setMaxVerticesInChunk(1);
            final var iterator = reader.read();

            assertThrows(GeometryDataException.class, iterator::next);

            assertFalse(reader.isLocked());
            assertFalse(reader.hasTemporaryFiles());
            assertFalse(iterator.hasNext());
        }
        assertEquals(before, temporaryFiles());
    }

    /**
     * Checks that meshes without vertices or without faces are skipped, and that a layer without declared units uses
     * the defaults of USD.
     *
     * @throws Exception never happens.
     */
    @Test
    void next_whenEmptyPrimsAndNoMetadata_skipsThemAndUsesDefaults() throws Exception {
        final var file = layer("defaults.usda", "#usda 1.0\n" + """
                def Mesh "empty"
                {
                    int[] faceVertexCounts = []
                    int[] faceVertexIndices = []
                    point3f[] points = [(0, 0, 0)]
                }
                def Points "none"
                {
                    point3f[] points = []
                }
                """ + HAND_TRIANGLE);

        try (var reader = new USDZReader(file)) {
            final var chunks = readAll(reader);

            assertEquals(1, chunks.size());
            assertEquals("m", chunks.get(0).getName());
            assertEquals(Double.valueOf(USDASceneReader.FALLBACK_METERS_PER_UNIT), reader.getMetersPerUnit());
            assertEquals(USDUpAxis.Y, reader.getUpAxis());
        }
    }

    /**
     * Checks that a quad and a pentagon are triangulated.
     *
     * @throws Exception never happens.
     */
    @Test
    void next_whenQuadAndPentagon_returnsTriangles() throws Exception {
        final var file = layer("polygons.usda", START + """
                def Mesh "m"
                {
                    int[] faceVertexCounts = [4, 5]
                    int[] faceVertexIndices = [0, 1, 2, 3, 4, 5, 6, 7, 8]
                    point3f[] points = [(0, 0, 0), (1, 0, 0), (1, 1, 0), (0, 1, 0), (2, 0, 0), (3, 0, 0), (3.5, 1, 0),
                        (2.5, 2, 0), (1.5, 1, 0)]
                }
                """);

        try (var reader = new USDZReader(file)) {
            final var chunks = readAll(reader);

            assertEquals(1, chunks.size());
            assertEquals("m", chunks.getFirst().getName());
            assertEquals(PrimitiveType.TRIANGLES, chunks.getFirst().getPrimitiveType());
            assertArrayEquals(new int[]{0, 1, 2, 0, 2, 3, 4, 5, 6, 4, 6, 7, 4, 7, 8},
                    chunks.getFirst().getIndicesData());
            assertArrayEquals(new float[]{0, 0, 0, 1, 0, 0, 1, 1, 0, 0, 1, 0, 2, 0, 0, 3, 0, 0, 3.5f, 1, 0,
                    2.5f, 2, 0, 1.5f, 1, 0}, chunks.getFirst().getVerticesCoordinatesData(), DELTA);
            assertFalse(reader.hasTemporaryFiles());
        }
    }

    /**
     * Checks the data of arrays with one element for each point.
     *
     * @throws Exception never happens.
     */
    @Test
    void next_whenVertexInterpolation_returnsElementOfEachPoint() throws Exception {
        assertInterpolation("vertex", TWO_QUADS_POINTS.length, TWO_QUADS_POINTS.length, c -> TWO_QUADS_CORNERS[c]);
    }

    /**
     * Checks that varying arrays are read as vertex ones.
     *
     * @throws Exception never happens.
     */
    @Test
    void next_whenVaryingInterpolation_returnsElementOfEachPoint() throws Exception {
        assertInterpolation("varying", TWO_QUADS_POINTS.length, TWO_QUADS_POINTS.length, c -> TWO_QUADS_CORNERS[c]);
    }

    /**
     * Checks the data of arrays with one element for each corner, whose corners are not shared.
     *
     * @throws Exception never happens.
     */
    @Test
    void next_whenFaceVaryingInterpolation_returnsElementOfEachCorner() throws Exception {
        assertInterpolation("faceVarying", TWO_QUADS_CORNERS.length, TWO_QUADS_CORNERS.length, c -> c);
    }

    /**
     * Checks the data of arrays with one element for each face, whose shared points become two vertices.
     *
     * @throws Exception never happens.
     */
    @Test
    void next_whenUniformInterpolation_returnsElementOfEachFace() throws Exception {
        assertInterpolation("uniform", 2, TWO_QUADS_CORNERS.length, c -> c / QUAD_CORNERS);
    }

    /**
     * Checks the data of arrays with one element for the whole mesh.
     *
     * @throws Exception never happens.
     */
    @Test
    void next_whenConstantInterpolation_returnsSameElementEverywhere() throws Exception {
        assertInterpolation("constant", 1, TWO_QUADS_POINTS.length, c -> 0);
    }

    /**
     * Checks that the faces of each subset have its material.
     *
     * @throws Exception never happens.
     */
    @Test
    void next_whenTwoSubsets_returnsChunkForEachMaterial() throws Exception {
        final var file = layer("subsets.usda", START + """
                def Mesh "m"
                {
                    int[] faceVertexCounts = [4, 4]
                    int[] faceVertexIndices = [0, 1, 2, 3, 1, 4, 5, 2]
                    point3f[] points = [(0, 0, 0), (1, 0, 0), (1, 1, 0), (0, 1, 0), (2, 0, 0), (2, 1, 0)]
                    def GeomSubset "first"
                    {
                        uniform token elementType = "face"
                        uniform token familyName = "materialBind"
                        int[] indices = [0]
                        rel material:binding = </red>
                    }
                    def GeomSubset "second"
                    {
                        uniform token elementType = "face"
                        uniform token familyName = "materialBind"
                        int[] indices = [1]
                        rel material:binding = </blue>
                    }
                }
                """ + material("red", "(1, 0, 0)") + material("blue", "(0, 0, 1)"));

        try (var reader = new USDZReader(file)) {
            final var chunks = readAll(reader);

            assertEquals(2, chunks.size());
            assertEquals(1.0f, chunks.get(0).getMaterial().getBaseColorRed(), DELTA);
            assertEquals(1.0f, chunks.get(1).getMaterial().getBaseColorBlue(), DELTA);
            assertArrayEquals(new float[]{0, 0, 0, 1, 0, 0, 1, 1, 0, 0, 1, 0},
                    chunks.get(0).getVerticesCoordinatesData(), DELTA);
            assertArrayEquals(new float[]{1, 0, 0, 2, 0, 0, 2, 1, 0, 1, 1, 0},
                    chunks.get(1).getVerticesCoordinatesData(), DELTA);
            assertArrayEquals(new int[]{0, 1, 2, 0, 2, 3}, chunks.get(1).getIndicesData());
            assertEquals("m", chunks.get(1).getName());
        }
    }

    /**
     * Checks that a left-handed face is returned right-handed.
     *
     * @throws Exception never happens.
     */
    @Test
    void next_whenLeftHanded_returnsReversedFaces() throws Exception {
        final var file = layer("left.usda", START + leftHandedQuad(""));

        try (var reader = new USDZReader(file)) {
            final var chunk = readAll(reader).getFirst();

            assertArrayEquals(new float[]{0, 0, 0, 0, 1, 0, 1, 1, 0, 1, 0, 0}, chunk.getVerticesCoordinatesData(),
                    DELTA);
            assertArrayEquals(new int[]{0, 1, 2, 0, 2, 3}, chunk.getIndicesData());
            assertFrontTowardsNegativeZ(chunk);
        }
    }

    /**
     * Checks that a left-handed face that is also mirrored keeps the side that it had.
     *
     * @throws Exception never happens.
     */
    @Test
    void next_whenLeftHandedAndMirrored_keepsFrontSide() throws Exception {
        final var file = layer("mirrored.usda", START + leftHandedQuad("""
                float3 xformOp:scale = (-1, 1, 1)
                uniform token[] xformOpOrder = ["xformOp:scale"]
                """));

        try (var reader = new USDZReader(file)) {
            final var chunk = readAll(reader).getFirst();

            assertArrayEquals(new float[]{0, 0, 0, 0, 1, 0, -1, 1, 0, -1, 0, 0},
                    chunk.getVerticesCoordinatesData(), DELTA);
            assertFrontTowardsNegativeZ(chunk);
        }
    }

    /**
     * Checks that the transforms of the ancestors are composed until a prim resets the stack.
     *
     * @throws Exception never happens.
     */
    @Test
    void next_whenTransformChainWithReset_appliesIt() throws Exception {
        final var file = layer("chain.usda", START + """
                def Xform "a"
                {
                    double3 xformOp:translate = (10, 0, 0)
                    uniform token[] xformOpOrder = ["xformOp:translate"]
                    def Xform "b"
                    {
                        float3 xformOp:scale = (2, 2, 2)
                        uniform token[] xformOpOrder = ["xformOp:scale"]
                        def Mesh "m"
                        {
                            double3 xformOp:translate = (0, 1, 0)
                            uniform token[] xformOpOrder = ["xformOp:translate"]
                            int[] faceVertexCounts = [4]
                            int[] faceVertexIndices = [0, 1, 2, 3]
                            point3f[] points = [(0, 0, 0), (1, 0, 0), (1, 1, 0), (0, 1, 0)]
                        }
                        def Mesh "r"
                        {
                            double3 xformOp:translate = (0, 0, 5)
                            uniform token[] xformOpOrder = ["!resetXformStack!", "xformOp:translate"]
                            int[] faceVertexCounts = [4]
                            int[] faceVertexIndices = [0, 1, 2, 3]
                            point3f[] points = [(0, 0, 0), (1, 0, 0), (1, 1, 0), (0, 1, 0)]
                        }
                    }
                }
                """);

        try (var reader = new USDZReader(file)) {
            final var chunks = readAll(reader);

            assertEquals(2, chunks.size());
            assertArrayEquals(new float[]{10, 2, 0, 12, 2, 0, 12, 4, 0, 10, 4, 0},
                    chunks.get(0).getVerticesCoordinatesData(), DELTA);
            assertArrayEquals(new float[]{0, 0, 5, 1, 0, 5, 1, 1, 5, 0, 1, 5},
                    chunks.get(1).getVerticesCoordinatesData(), DELTA);
            assertFalse(chunks.get(0).isTransformAvailable());
        }
    }

    /**
     * Checks that a subdivision surface is read as its control mesh.
     *
     * @throws Exception never happens.
     */
    @Test
    void next_whenSubdivisionSurface_returnsControlMesh() throws Exception {
        final var file = layer("subdivision.usda", START + """
                def Mesh "m"
                {
                    uniform token subdivisionScheme = "catmullClark"
                    int[] faceVertexCounts = [4]
                    int[] faceVertexIndices = [0, 1, 2, 3]
                    point3f[] points = [(0, 0, 0), (1, 0, 0), (1, 1, 0), (0, 1, 0)]
                }
                """);

        try (var reader = new USDZReader(file)) {
            final var chunks = readAll(reader);

            assertEquals(1, chunks.size());
            assertArrayEquals(new float[]{0, 0, 0, 1, 0, 0, 1, 1, 0, 0, 1, 0},
                    chunks.getFirst().getVerticesCoordinatesData(), DELTA);
        }
    }

    /**
     * Checks that a general prim over the limit of vertices is returned in pieces.
     *
     * @throws Exception never happens.
     */
    @Test
    void next_whenPolygonsOverLimit_returnsPieces() throws Exception {
        try (var reader = new USDZReader(layer("strip.usda", START + strip("s")))) {
            reader.setMaxVerticesInChunk(QUAD_CORNERS);
            final var chunks = readAll(reader);

            var triangles = 0;
            for (final var chunk : chunks) {
                assertTrue(chunk.getVerticesCoordinatesData().length / TRIANGLE_VERTICES <= QUAD_CORNERS);
                triangles += chunk.getIndicesData().length / TRIANGLE_VERTICES;
            }
            assertTrue(chunks.size() > 1);
            assertEquals(2 * STRIP_QUADS, triangles);
            assertFalse(reader.hasTemporaryFiles());
        }
    }

    /**
     * Checks that only the temporary files of one prim exist at a time.
     *
     * @throws Exception never happens.
     */
    @Test
    void next_whenSeveralGeneralPrims_keepsFilesOfOnePrim() throws Exception {
        final var before = temporaryFiles().size();
        try (var reader = new USDZReader(layer("two.usda", START + strip("a") + strip("b")))) {
            reader.setMaxVerticesInChunk(2 * QUAD_CORNERS + 1);
            final var iterator = reader.read();
            final var layerFiles = temporaryFiles().size();
            final var counts = new ArrayList<Integer>();
            while (iterator.hasNext()) {
                iterator.next();
                counts.add(temporaryFiles().size());
            }

            assertEquals(QUAD_CORNERS, counts.size());
            assertTrue(counts.get(0) > layerFiles);
            assertEquals(layerFiles, counts.get(1));
            assertEquals(counts.get(0), counts.get(2));
            assertEquals(before, counts.getLast());
        }
    }

    /**
     * Checks that a mesh without faces of 3 or more corners is skipped.
     *
     * @throws Exception never happens.
     */
    @Test
    void next_whenMeshWithoutTriangles_skipsIt() throws Exception {
        final var degenerate = """
                def Mesh "d"
                {
                    int[] faceVertexCounts = [2]
                    int[] faceVertexIndices = [0, 1]
                    point3f[] points = [(0, 0, 0), (1, 0, 0)]
                }
                """;
        final var before = temporaryFiles();

        try (var alone = new USDZReader(layer("alone.usda", START + degenerate));
             var followed = new USDZReader(layer("followed.usda", START + degenerate + HAND_QUAD))) {
            assertFalse(alone.read().hasNext());
            assertFalse(alone.hasTemporaryFiles());
            final var chunks = readAll(followed);

            assertEquals(1, chunks.size());
            assertEquals("q", chunks.getFirst().getName());
        }
        assertEquals(before, temporaryFiles());
    }

    /**
     * Checks that prims that need polygons and prims that do not can be mixed, and that a layer can be read twice.
     *
     * @throws Exception never happens.
     */
    @Test
    void next_whenPrimsOfBothKindsReadTwice_returnsSameChunks() throws Exception {
        final var before = temporaryFiles();
        final var file = layer("mixed.usda", START + HAND_TRIANGLE + HAND_QUAD
                + HAND_TRIANGLE.replace("\"m\"", "\"n\"") + HAND_QUAD.replace("\"q\"", "\"r\""));

        try (var reader = new USDZReader(file)) {
            for (var read = 0; read < 2; read++) {
                final var chunks = readAll(reader);

                assertEquals(List.of("m", "q", "n", "r"), chunks.stream().map(DataChunk::getName).toList());
                for (var i = 0; i < chunks.size(); i++) {
                    final var quad = i % 2 == 1;
                    assertArrayEquals(quad ? new int[]{0, 1, 2, 0, 2, 3} : new int[]{0, 1, 2},
                            chunks.get(i).getIndicesData());
                    assertArrayEquals(quad ? new float[]{0, 0, 0, 1, 0, 0, 1, 1, 0, 0, 1, 0}
                            : new float[]{0, 0, 0, 1, 0, 0, 0, 1, 0}, chunks.get(i).getVerticesCoordinatesData(),
                            DELTA);
                }
                assertFalse(reader.hasTemporaryFiles());
            }
        }
        assertEquals(before, temporaryFiles());
    }

    /**
     * Checks that lines that need a general topology are returned with indices.
     *
     * @throws Exception never happens.
     */
    @Test
    void next_whenLinesWithColorOfEachSegment_returnsIndexedLines() throws Exception {
        final var file = layer("lines.usda", START + """
                def BasisCurves "l"
                {
                    uniform token type = "linear"
                    int[] curveVertexCounts = [2, 2]
                    point3f[] points = [(0, 0, 0), (1, 0, 0), (1, 0, 0), (1, 1, 0)]
                    color3f[] primvars:displayColor = [(1, 0, 0), (0, 1, 0)] (interpolation = "uniform")
                }
                """);

        try (var reader = new USDZReader(file)) {
            final var chunks = readAll(reader);

            assertEquals(1, chunks.size());
            assertEquals(PrimitiveType.LINES, chunks.getFirst().getPrimitiveType());
            assertArrayEquals(new int[]{0, 1, 2, 3}, chunks.getFirst().getIndicesData());
            assertArrayEquals(new float[]{1, 0, 0, 1, 0, 0, 0, 1, 0, 0, 1, 0},
                    chunks.getFirst().getFloatColorData(), DELTA);
        }
    }

    /**
     * Checks that progress does not go back with prims of both kinds.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenGeneralPrims_progressNeverGoesBack() throws Exception {
        final var progress = new ArrayList<Float>();
        final var listener = mock(GeometryReaderListener.class);
        doAnswer(invocation -> {
            progress.add(invocation.getArgument(1));
            return null;
        }).when(listener).onReadProgressChange(any(), any(Float.class));
        try (var reader = new USDZReader(layer("p.usda", START + strip("a") + HAND_TRIANGLE + strip("b")),
                listener)) {
            reader.setMaxVerticesInChunk(QUAD_CORNERS);
            readAll(reader);
        }

        assertTrue(progress.size() > STRIP_QUADS);
        for (var i = 1; i < progress.size(); i++) {
            assertTrue(progress.get(i) >= progress.get(i - 1));
        }
        assertEquals(1.0f, progress.getLast(), 0.0f);
    }

    /**
     * Checks that abandoning or closing while a general prim is being returned deletes its files.
     *
     * @throws Exception never happens.
     */
    @Test
    void abandonReading_whenGeneralPrimInProgress_releasesTemporaryFiles() throws Exception {
        final var file = layer("strip.usda", START + strip("s"));
        final var before = temporaryFiles();
        final var reader = new USDZReader(file);
        reader.setMaxVerticesInChunk(QUAD_CORNERS);
        reader.read().next();
        assertTrue(reader.hasTemporaryFiles());

        reader.abandonReading();

        assertFalse(reader.hasTemporaryFiles());
        assertEquals(before, temporaryFiles());
        reader.read().next();
        assertTrue(reader.hasTemporaryFiles());

        reader.close();

        assertFalse(reader.hasTemporaryFiles());
        assertEquals(before, temporaryFiles());
    }

    /**
     * Checks that a limit of vertices that cannot hold a triangle of a general prim releases everything.
     *
     * @throws Exception never happens.
     */
    @Test
    void next_whenLimitCannotHoldTriangleOfPolygon_throwsAndReleasesFiles() throws Exception {
        final var before = temporaryFiles();

        try (var reader = new USDZReader(layer("q.usda", START + HAND_QUAD))) {
            reader.setMaxVerticesInChunk(1);
            final var iterator = reader.read();

            assertThrows(GeometryDataException.class, iterator::next);

            assertFalse(reader.isLocked());
            assertFalse(reader.hasTemporaryFiles());
            assertFalse(iterator.hasNext());
        }
        assertEquals(before, temporaryFiles());
    }

    /**
     * Checks that a prim that cannot be staged fails when it is reached, naming it, and releases everything.
     *
     * @throws Exception never happens.
     */
    @Test
    void next_whenPrimCannotBeStaged_throwsAndReleasesFiles() throws Exception {
        final var primvars = new StringBuilder();
        for (var i = 0; i < TOO_MANY_PRIMVARS; i++) {
            primvars.append("float[] primvars:a").append(i).append(" = [1] (interpolation = \"faceVarying\")\n")
                    .append("int[] primvars:a").append(i).append(":indices = [0, 0, 0]\n");
        }
        final var file = layer("many.usda", START + HAND_QUAD + """
                def Mesh "bad"
                {
                    int[] faceVertexCounts = [3]
                    int[] faceVertexIndices = [0, 1, 2]
                    point3f[] points = [(0, 0, 0), (1, 0, 0), (0, 1, 0)]
                """ + primvars + "}\n");
        final var before = temporaryFiles();

        try (var reader = new USDZReader(file)) {
            final var iterator = reader.read();
            iterator.next();

            final var e = assertThrows(GeometryDataException.class, iterator::next);

            assertTrue(e.getMessage().startsWith("Prim /bad: "));
            assertFalse(reader.isLocked());
            assertFalse(reader.hasTemporaryFiles());
            assertFalse(iterator.hasNext());
        }
        assertEquals(before, temporaryFiles());
    }

    /**
     * Checks that a layer of {@link USDZWriter} with every kind of data, an extra attribute named {@code normals}
     * included, has no prim that needs polygons, and is read back equal.
     *
     * @throws Exception never happens.
     */
    @Test
    void next_whenWrittenByUSDZWriterWithEveryKindOfData_usesDirectPath() throws Exception {
        final var mesh = triangle(0.0f);
        mesh.setName("mesh");
        mesh.setNormalsData(new float[]{0, 0, 1, 0, 0, 1, 0, 0, 1});
        mesh.setTextureCoordinatesData(new float[]{0, 0, 1, 0, 0, 1});
        mesh.setSecondTextureCoordinatesData(new float[]{0.5f, 0.5f, 1, 1, 0, 1});
        mesh.setColorComponents(RGBA_COMPONENTS);
        mesh.setFloatColorData(new float[]{1, 0, 0, 1, 0, 1, 0, 1, 0, 0, 1, 0.5f});
        mesh.addVertexAttribute(new VertexAttribute("normals", TRIANGLE_VERTICES,
                new float[]{1, 2, 3, 4, 5, 6, 7, 8, 9}));
        final var material = new Material();
        material.setBaseColor(1.0f, 1.0f, 1.0f, 1.0f);
        mesh.setMaterial(material);
        final var points = new DataChunk();
        points.setVerticesCoordinatesData(new float[]{0, 0, 0, 1, 1, 1});
        points.setPrimitiveType(PrimitiveType.POINTS);
        final var lines = new DataChunk();
        lines.setVerticesCoordinatesData(new float[]{0, 0, 0, 1, 0, 0});
        lines.setPrimitiveType(PrimitiveType.LINES);
        final var file = write(sourceOf(mesh, points, lines), "every.usda", USDLayerEncoding.USDA, false);

        try (var input = Files.newInputStream(file.toPath()); var model = new USDASceneReader().read(input)) {
            assertEquals(TRIANGLE_VERTICES, model.getPrimitives().size());
            for (final var primitive : model.getPrimitives()) {
                assertNull(primitive.topology());
            }
        }
        try (var reader = new USDZReader(file)) {
            final var chunks = readAll(reader);

            assertEquals(TRIANGLE_VERTICES, chunks.size());
            final var chunk = chunks.getFirst();
            assertArrayEquals(mesh.getVerticesCoordinatesData(), chunk.getVerticesCoordinatesData(), DELTA);
            assertArrayEquals(mesh.getIndicesData(), chunk.getIndicesData());
            assertArrayEquals(mesh.getNormalsData(), chunk.getNormalsData(), DELTA);
            assertArrayEquals(mesh.getTextureCoordinatesData(), chunk.getTextureCoordinatesData(), DELTA);
            assertArrayEquals(mesh.getSecondTextureCoordinatesData(), chunk.getSecondTextureCoordinatesData(), DELTA);
            assertArrayEquals(mesh.getFloatColorData(), chunk.getFloatColorData(), DELTA);
            assertEquals("normals", chunk.getVertexAttributes().getFirst().getName());
            assertArrayEquals(mesh.getVertexAttributes().getFirst().getValues(),
                    chunk.getVertexAttributes().getFirst().getValues(), DELTA);
            assertNotNull(chunk.getMaterial());
            assertFalse(chunks.get(2).isIndicesDataAvailable());
        }
    }

    /**
     * A scene in the form that another tool exports gives the same triangles, with the same winding, as its glTF form
     * once its unit is converted to meters and its Z axis is turned into the Y axis of glTF.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void read_whenSceneOfAnotherToolHasGltfForm_givesSameTrianglesAfterUnitAndUpAxis() throws Exception {
        final List<double[][]> actual;
        try (var reader = new USDZReader(TestFiles.get(OTHER_TOOL_SCENE))) {
            final var chunks = readAll(reader);
            assertEquals(OTHER_TOOL_METERS_PER_UNIT, reader.getMetersPerUnit());
            assertEquals(USDUpAxis.Z, reader.getUpAxis());
            actual = trianglesOf(chunks, reader.getMetersPerUnit(), reader.getUpAxis());
        }
        final List<double[][]> expected;
        try (var reader = new GLTFReader(TestFiles.get(OTHER_TOOL_GLTF))) {
            // glTF already has meters and Y up
            expected = new ArrayList<>(trianglesOf(readAll(reader), 1.0, USDUpAxis.Y));
        }

        assertEquals(OTHER_TOOL_TRIANGLES, expected.size());
        assertEquals(OTHER_TOOL_TRIANGLES, actual.size());
        for (final var triangle : actual) {
            final var match = expected.stream().filter(other -> sameTriangle(triangle, other)).findFirst();
            assertTrue(match.isPresent(), () -> Arrays.deepToString(triangle));
            expected.remove(match.get());
        }
    }

    /**
     * Gets the positions of the triangles of some chunks, in meters and with Y up. The transform of each chunk is
     * applied first.
     *
     * @param chunks        chunks of triangles.
     * @param metersPerUnit meters for each unit of the chunks.
     * @param upAxis        up axis of the chunks.
     * @return the three positions of each triangle.
     */
    private static List<double[][]> trianglesOf(final List<DataChunk> chunks, final double metersPerUnit,
                                                final USDUpAxis upAxis) {
        final var result = new ArrayList<double[][]>();
        for (final var chunk : chunks) {
            chunk.applyTransform();
            final var coords = chunk.getVerticesCoordinatesData();
            final var indices = chunk.getIndicesData();
            final var corners = indices != null ? indices.length : coords.length / TRIANGLE_VERTICES;
            for (var first = 0; first < corners; first += TRIANGLE_VERTICES) {
                final var triangle = new double[TRIANGLE_VERTICES][];
                for (var corner = 0; corner < TRIANGLE_VERTICES; corner++) {
                    final var vertex = indices != null ? indices[first + corner] : first + corner;
                    final var x = coords[TRIANGLE_VERTICES * vertex] * metersPerUnit;
                    final var y = coords[TRIANGLE_VERTICES * vertex + 1] * metersPerUnit;
                    final var z = coords[TRIANGLE_VERTICES * vertex + 2] * metersPerUnit;
                    triangle[corner] = upAxis == USDUpAxis.Z ? new double[]{x, z, -y} : new double[]{x, y, z};
                }
                result.add(triangle);
            }
        }
        return result;
    }

    /**
     * Tells whether two triangles have the same positions and winding, whatever their first corner.
     *
     * @param first  positions of a triangle.
     * @param second positions of another one.
     * @return true if they are the same within the tolerance.
     */
    private static boolean sameTriangle(final double[][] first, final double[][] second) {
        return IntStream.range(0, TRIANGLE_VERTICES).anyMatch(shift -> IntStream.range(0, TRIANGLE_VERTICES)
                .allMatch(corner -> samePosition(first[corner], second[(corner + shift) % TRIANGLE_VERTICES])));
    }

    /**
     * Tells whether two positions are the same.
     *
     * @param first  a position.
     * @param second another one.
     * @return true if every coordinate is within the tolerance.
     */
    private static boolean samePosition(final double[] first, final double[] second) {
        return IntStream.range(0, first.length)
                .allMatch(i -> Math.abs(first[i] - second[i]) <= POSITION_TOLERANCE);
    }

    /**
     * Gets the temporary files of the staged data that exist.
     *
     * @return names of the files.
     * @throws IOException if the folder cannot be listed.
     */
    private static List<String> temporaryFiles() throws IOException {
        try (Stream<Path> files = Files.list(Path.of(System.getProperty("java.io.tmpdir")))) {
            return files.map(path -> path.getFileName().toString())
                    .filter(name -> name.startsWith(TEMPORARY_PREFIX)).sorted().toList();
        }
    }

    /**
     * Reads all the chunks.
     *
     * @param reader reader.
     * @return chunks.
     * @throws Exception if reading fails.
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
     * Creates a reader that returns chunks, to be written.
     *
     * @param chunks chunks to be returned.
     * @return reader.
     * @throws Exception never happens.
     */
    private static GeometryReader sourceOf(final DataChunk... chunks) throws Exception {
        final var source = mock(GeometryReader.class);
        final var iterator = mock(DataChunkIterator.class);
        final var remaining = Arrays.asList(chunks).iterator();
        doAnswer(invocation -> remaining.hasNext()).when(iterator).hasNext();
        doAnswer(invocation -> remaining.next()).when(iterator).next();
        doReturn(iterator).when(source).read();
        return source;
    }

    /**
     * Creates a triangle chunk.
     *
     * @param dx displacement along X.
     * @return chunk with one triangle.
     */
    private static DataChunk triangle(final float dx) {
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(new float[]{dx, 0, 0, dx + 1, 0, 0, dx, 1, 0});
        chunk.setIndicesData(new int[]{0, 1, 2});
        chunk.setPrimitiveType(PrimitiveType.TRIANGLES);
        return chunk;
    }

    /**
     * Creates a source with a triangle.
     *
     * @return source.
     * @throws Exception never happens.
     */
    private static GeometryReader triangleSource() throws Exception {
        return sourceOf(triangle(0.0f));
    }

    /**
     * Creates a source with several triangles, which is returned in several chunks with a small limit.
     *
     * @return source.
     * @throws Exception never happens.
     */
    private static GeometryReader trianglesSource() throws Exception {
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(new float[]{0, 0, 0, 1, 0, 0, 0, 1, 0, 1, 1, 0, 2, 0, 0, 2, 1, 0});
        chunk.setIndicesData(new int[]{0, 1, 2, 1, 3, 2, 1, 4, 3, 4, 5, 3});
        chunk.setPrimitiveType(PrimitiveType.TRIANGLES);
        return sourceOf(chunk);
    }

    /**
     * Writes a layer with several triangles.
     *
     * @return file.
     * @throws Exception if writing fails.
     */
    private File trianglesFile() throws Exception {
        return write(trianglesSource(), "triangles.usda", USDLayerEncoding.USDA, false);
    }

    /**
     * Writes a material with a base color.
     *
     * @param name  name of the prim.
     * @param color base color.
     * @return text of the prim.
     */
    private static String material(final String name, final String color) {
        return """
                def Material "%1$s"
                {
                    token outputs:surface.connect = </%1$s/s.outputs:surface>
                    def Shader "s"
                    {
                        uniform token info:id = "UsdPreviewSurface"
                        color3f inputs:diffuseColor = %2$s
                        token outputs:surface
                    }
                }
                """.formatted(name, color);
    }

    /**
     * Writes a left-handed quad.
     *
     * @param transform lines of the transform.
     * @return text of the prim.
     */
    private static String leftHandedQuad(final String transform) {
        return """
                def Mesh "m"
                {
                    uniform token orientation = "leftHanded"
                    int[] faceVertexCounts = [4]
                    int[] faceVertexIndices = [0, 1, 2, 3]
                    point3f[] points = [(0, 0, 0), (1, 0, 0), (1, 1, 0), (0, 1, 0)]
                """ + transform + "}\n";
    }

    /**
     * Writes a mesh with a strip of quads.
     *
     * @param name name of the prim.
     * @return text of the prim.
     */
    private static String strip(final String name) {
        final var points = new StringBuilder();
        for (var i = 0; i <= STRIP_QUADS; i++) {
            points.append(i > 0 ? ", " : "").append('(').append(i).append(", 0, 0), (").append(i).append(", 1, 0)");
        }
        final var counts = new ArrayList<Integer>();
        final var indices = new ArrayList<Integer>();
        for (var i = 0; i < STRIP_QUADS; i++) {
            counts.add(QUAD_CORNERS);
            indices.addAll(List.of(2 * i, 2 * i + 2, 2 * i + 3, 2 * i + 1));
        }
        return "def Mesh \"" + name + "\"\n{\nint[] faceVertexCounts = " + counts
                + "\nint[] faceVertexIndices = " + indices + "\npoint3f[] points = [" + points + "]\n}\n";
    }

    /**
     * Checks that all the triangles of a chunk in the XY plane turn clockwise seen from positive Z.
     *
     * @param chunk chunk.
     */
    private static void assertFrontTowardsNegativeZ(final DataChunk chunk) {
        final var data = chunk.getVerticesCoordinatesData();
        final var indices = chunk.getIndicesData();
        for (var t = 0; t < indices.length; t += TRIANGLE_VERTICES) {
            final var a = indices[t] * TRIANGLE_VERTICES;
            final var b = indices[t + 1] * TRIANGLE_VERTICES;
            final var c = indices[t + 2] * TRIANGLE_VERTICES;
            final var z = (data[b] - data[a]) * (data[c + 1] - data[a + 1])
                    - (data[b + 1] - data[a + 1]) * (data[c] - data[a]);
            assertTrue(z < 0.0f);
        }
    }

    /**
     * Writes a primvar, indexed or not, whose element {@code e} has the value of {@code e}. The values of an indexed
     * one are stored in reverse order.
     *
     * @param declaration   type and name of the primvar.
     * @param interpolation interpolation.
     * @param elements      number of elements.
     * @param indexed       true to write indices.
     * @param value         text of the value of an element.
     * @return text of the attributes.
     */
    private static String primvar(final String declaration, final String interpolation, final int elements,
                                  final boolean indexed, final IntFunction<String> value) {
        final var values = new ArrayList<String>();
        final var indices = new ArrayList<Integer>();
        for (var e = 0; e < elements; e++) {
            values.add(value.apply(indexed ? elements - 1 - e : e));
            indices.add(elements - 1 - e);
        }
        final var name = declaration.substring(declaration.indexOf(' ') + 1);
        return declaration + " = [" + String.join(", ", values) + "] (interpolation = \"" + interpolation + "\")\n"
                + (indexed ? "int[] " + name + ":indices = " + indices + "\n" : "");
    }

    /**
     * Reads two quads whose arrays have an interpolation, with and without indices, and checks the data of every
     * corner of the triangles.
     *
     * @param interpolation interpolation.
     * @param elements      number of elements of each array.
     * @param vertices      expected number of vertices.
     * @param elementOf     element of a corner of the faces.
     * @throws Exception if reading fails.
     */
    private void assertInterpolation(final String interpolation, final int elements, final int vertices,
                                     final IntUnaryOperator elementOf) throws Exception {
        for (final var indexed : List.of(false, true)) {
            final var text = """
                    def Mesh "m"
                    {
                        int[] faceVertexCounts = [4, 4]
                        int[] faceVertexIndices = [0, 1, 2, 3, 1, 4, 5, 2]
                        point3f[] points = [(0, 0, 0), (1, 0, 0), (1, 1, 0), (0, 1, 0), (2, 0, 0), (2, 1, 0)]
                    """
                    + primvar("normal3f[] primvars:normals", interpolation, elements, indexed,
                    e -> "(" + e + ", 0, 1)")
                    + primvar("texCoord2f[] primvars:st", interpolation, elements, indexed,
                    e -> "(" + e + ", " + V + ")")
                    + primvar("texCoord2f[] primvars:st1", interpolation, elements, indexed,
                    e -> "(" + e + ", " + SECOND_V + ")")
                    + primvar("color3f[] primvars:displayColor", interpolation, elements, indexed,
                    e -> "(" + e + ", " + GREEN + ", 0)")
                    + primvar("float[] primvars:displayOpacity", interpolation, elements, indexed,
                    e -> Float.toString(e / OPACITY_DIVISOR))
                    + primvar("float[] primvars:weight", interpolation, elements, indexed,
                    e -> Float.toString(e + EXTRA_BASE))
                    + "}\n";
            try (var reader = new USDZReader(layer(interpolation + indexed + ".usda", START + text))) {
                final var chunks = readAll(reader);

                assertEquals(1, chunks.size());
                final var chunk = chunks.getFirst();
                assertEquals(vertices, chunk.getVerticesCoordinatesData().length / TRIANGLE_VERTICES);
                assertEquals(RGBA_COMPONENTS, chunk.getColorComponents());
                final var indices = chunk.getIndicesData();
                assertEquals(TWO_QUADS_TRIANGLES.length, indices.length);
                for (var i = 0; i < indices.length; i++) {
                    final var corner = TWO_QUADS_TRIANGLES[i];
                    final var e = elementOf.applyAsInt(corner);
                    final var v = indices[i];
                    assertArrayEquals(TWO_QUADS_POINTS[TWO_QUADS_CORNERS[corner]],
                            tuple(chunk.getVerticesCoordinatesData(), v, TRIANGLE_VERTICES), DELTA);
                    assertArrayEquals(new float[]{e, 0, 1}, tuple(chunk.getNormalsData(), v, TRIANGLE_VERTICES),
                            DELTA);
                    assertArrayEquals(new float[]{e, V}, tuple(chunk.getTextureCoordinatesData(), v, 2), DELTA);
                    assertArrayEquals(new float[]{e, SECOND_V},
                            tuple(chunk.getSecondTextureCoordinatesData(), v, 2), DELTA);
                    assertArrayEquals(new float[]{e, GREEN, 0, e / OPACITY_DIVISOR},
                            tuple(chunk.getFloatColorData(), v, RGBA_COMPONENTS), DELTA);
                    final var weight = chunk.getVertexAttributes().getFirst();
                    assertEquals("weight", weight.getName());
                    assertEquals(e + EXTRA_BASE, weight.getValues()[v], DELTA);
                }
            }
        }
    }

    /**
     * Gets a tuple of an array.
     *
     * @param data       array.
     * @param index      number of the tuple.
     * @param components values of each tuple.
     * @return the tuple.
     */
    private static float[] tuple(final float[] data, final int index, final int components) {
        return Arrays.copyOfRange(data, index * components, (index + 1) * components);
    }

    /**
     * Writes a source with {@link USDZWriter} and the default unit and up axis.
     *
     * @param source   source.
     * @param name     name of the file.
     * @param encoding encoding of the layer.
     * @param packaged true to write a package.
     * @return the file.
     * @throws Exception if writing fails.
     */
    private File write(final GeometryReader source, final String name, final USDLayerEncoding encoding,
                       final boolean packaged) throws Exception {
        return write(source, name, encoding, packaged, 1.0, USDUpAxis.Y);
    }

    /**
     * Writes a source with {@link USDZWriter}.
     *
     * @param source        source.
     * @param name          name of the file.
     * @param encoding      encoding of the layer.
     * @param packaged      true to write a package.
     * @param metersPerUnit unit.
     * @param upAxis        up axis.
     * @return the file.
     * @throws Exception if writing fails.
     */
    private File write(final GeometryReader source, final String name, final USDLayerEncoding encoding,
                       final boolean packaged, final double metersPerUnit, final USDUpAxis upAxis) throws Exception {
        final var file = tempDir.resolve(name).toFile();
        final var writer = new USDZWriter(source, file);
        writer.setLayerEncoding(encoding);
        writer.setPackaged(packaged);
        writer.setMetersPerUnit(metersPerUnit);
        writer.setUpAxis(upAxis);
        writer.write();
        return file;
    }

    /**
     * Writes the OBJ file with materials and textures with {@link USDZWriter}.
     *
     * @param packaged true to write a package, false to write a plain layer with the image next to it.
     * @return file.
     * @throws Exception if writing fails.
     */
    private File texturedFile(final boolean packaged) throws Exception {
        final var folder = Files.createDirectories(tempDir.resolve("textured" + packaged));
        Files.copy(TestFiles.get("obj/" + TEXTURED_MTL).toPath(), folder.resolve(TEXTURED_MTL),
                StandardCopyOption.REPLACE_EXISTING);
        Files.copy(TestFiles.get("obj/" + JPEG_IMAGE).toPath(), folder.resolve(JPEG_IMAGE),
                StandardCopyOption.REPLACE_EXISTING);
        final var obj = Files.copy(TestFiles.get("obj/" + TEXTURED_OBJ).toPath(), folder.resolve(TEXTURED_OBJ),
                StandardCopyOption.REPLACE_EXISTING).toFile();
        final var out = Files.createDirectories(tempDir.resolve("out" + packaged));
        final var target = out.resolve(packaged ? "textured.usdz" : "textured.usda").toFile();
        try (var reader = new OBJReader(obj)) {
            final var writer = new USDZWriter(reader, target);
            writer.setLayerEncoding(USDLayerEncoding.USDA);
            writer.setPackaged(packaged);
            writer.write();
        }
        return target;
    }

    /**
     * Writes a layer by hand with a textured material.
     *
     * @param name  name of the file, relative to the temporary folder.
     * @param asset asset path of the image.
     * @return file.
     * @throws IOException if the file cannot be written.
     */
    private File textured(final String name, final String asset) throws IOException {
        return layer(name, START + """
                def Mesh "m"
                {
                    int[] faceVertexCounts = [3]
                    int[] faceVertexIndices = [0, 1, 2]
                    point3f[] points = [(0, 0, 0), (1, 0, 0), (0, 1, 0)]
                    rel material:binding = </Mat>
                }
                def Material "Mat"
                {
                    token outputs:surface.connect = </Mat/Surface.outputs:surface>
                    def Shader "Surface"
                    {
                        uniform token info:id = "UsdPreviewSurface"
                        color3f inputs:diffuseColor.connect = </Mat/Tex.outputs:rgb>
                        token outputs:surface
                    }
                    def Shader "Tex"
                    {
                        uniform token info:id = "UsdUVTexture"
                        asset inputs:file = @%s@
                        float3 outputs:rgb
                    }
                }
                """.formatted(asset));
    }

    /**
     * Writes a text file in the temporary folder.
     *
     * @param name name of the file, relative to the temporary folder.
     * @param text content.
     * @return file.
     * @throws IOException if the file cannot be written.
     */
    private File layer(final String name, final String text) throws IOException {
        final var file = tempDir.resolve(name).toFile();
        Files.createDirectories(file.toPath().getParent());
        Files.writeString(file.toPath(), text, StandardCharsets.UTF_8);
        return file;
    }

    /**
     * Writes a ZIP file with one entry.
     *
     * @param name  name of the file.
     * @param entry name of the entry.
     * @param text  content of the entry.
     * @return file.
     * @throws IOException if the file cannot be written.
     */
    private File zip(final String name, final String entry, final String text) throws IOException {
        final var file = tempDir.resolve(name).toFile();
        try (var out = new ZipOutputStream(Files.newOutputStream(file.toPath()))) {
            out.putNextEntry(new ZipEntry(entry));
            out.write(text.getBytes(StandardCharsets.UTF_8));
            out.closeEntry();
        }
        return file;
    }
}
