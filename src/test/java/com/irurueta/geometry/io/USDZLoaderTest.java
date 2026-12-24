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
 * Unit tests for {@link USDZLoader}.
 */
class USDZLoaderTest {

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
     * Folder for the files that tests create.
     */
    @TempDir
    Path tempDir;

    /**
     * Checks the default state of the loader.
     *
     * @throws Exception never happens.
     */
    @Test
    void constructor_whenCreated_hasDefaultState() throws Exception {
        final var listener = mock(GeometryLoaderListener.class);
        final var file = layer("a.usda", START + HAND_TRIANGLE);

        try (var empty = new USDZLoader();
             var withFile = new USDZLoader(file);
             var withListener = new USDZLoader(listener);
             var both = new USDZLoader(file, listener)) {
            assertFalse(empty.isReady());
            assertFalse(withListener.isReady());
            assertTrue(withFile.isReady());
            assertTrue(both.isReady());
            assertSame(listener, both.getListener());
            assertNull(empty.getMetersPerUnit());
            assertNull(withFile.getUpAxis());
            assertEquals(GeometryFormat.USDZ, empty.getGeometryFormat());
            assertEquals(GeometryLoader.DEFAULT_MAX_VERTICES_IN_CHUNK, empty.getMaxVerticesInChunk());
            assertFalse(withFile.hasTemporaryFiles());
            assertFalse(withFile.isPackaged());
            assertNull(withFile.getTextureFileName());
        }
    }

    /**
     * Checks that text layers and packages with a text layer are valid and that other files are not, without locking
     * the loader.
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
            try (var loader = new USDZLoader(expected)) {
                assertTrue(loader.isValidFile());
                assertFalse(loader.isLocked());
            }
        }
        for (final var rejected : List.of(crate, packagedCrate, text, notLayer)) {
            try (var loader = new USDZLoader(rejected)) {
                assertFalse(loader.isValidFile());
            }
        }
    }

    /**
     * Checks that validating needs a file and that a locked loader cannot validate.
     *
     * @throws Exception never happens.
     */
    @Test
    void isValidFile_whenNoFileOrLocked_throws() throws Exception {
        try (var empty = new USDZLoader();
             var loader = new USDZLoader(layer("a.usda", START + HAND_TRIANGLE))) {
            assertThrows(IOException.class, empty::isValidFile);

            loader.load();

            assertThrows(LockedException.class, loader::isValidFile);
        }
    }

    /**
     * Checks that loading needs a file and cannot be started twice.
     *
     * @throws Exception never happens.
     */
    @Test
    void load_whenNotReadyOrLocked_throws() throws Exception {
        try (var empty = new USDZLoader();
             var loader = new USDZLoader(layer("a.usda", START + HAND_TRIANGLE))) {
            assertThrows(NotReadyException.class, empty::load);

            loader.load();

            assertTrue(loader.isLocked());
            assertThrows(LockedException.class, loader::load);
            assertThrows(LockedException.class, () -> loader.setMaxVerticesInChunk(TRIANGLE_VERTICES));
        }
    }

    /**
     * Checks that a file that is not valid throws, unlocks the loader and leaves no temporary files.
     *
     * @throws Exception never happens.
     */
    @Test
    void load_whenInvalidFile_throwsGeometryDataExceptionAndUnlocks() throws Exception {
        final var before = temporaryFiles();
        final var broken = layer("broken.usda", START + "def Mesh \"m\" {\n int[] faceVertexCounts = [4]\n"
                + " int[] faceVertexIndices = [0, 1, 2, 3]\n point3f[] points = [(0, 0, 0)]\n}\n");
        final var garbage = layer("garbage.usda", "#usda 1.0\n((((");
        final var notPackage = zip("none.usdz", "readme.txt", "hello");

        for (final var file : List.of(broken, garbage, notPackage)) {
            try (var loader = new USDZLoader(file)) {
                assertThrows(GeometryDataException.class, loader::load);

                assertFalse(loader.isLocked());
                assertFalse(loader.hasTemporaryFiles());
                assertFalse(loader.isPackaged());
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
    void load_whenUsdcLayer_failsSayingItCannotBeRead() throws Exception {
        final var before = temporaryFiles();

        for (final var file : List.of(write(triangleSource(), "a.usdc", USDLayerEncoding.USDC, false),
                write(triangleSource(), "a.usdz", USDLayerEncoding.USDC, true))) {
            assertEquals(GeometryFormat.USDZ, GeometryFormatDetector.detect(file));
            try (var loader = GeometryLoader.create(file, null)) {
                assertTrue(loader instanceof USDZLoader);
                assertFalse(loader.isValidFile());

                final var e = assertThrows(GeometryDataException.class, loader::load);

                assertTrue(e.getMessage().contains("USDC"));
                assertFalse(loader.isLocked());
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
    void load_whenNoPrims_endsAtOnce() throws Exception {
        final var listener = mock(GeometryLoaderListener.class);
        try (var loader = new USDZLoader(layer("empty.usda", START), listener)) {
            final var iterator = loader.load();

            assertFalse(iterator.hasNext());
            assertThrows(NotAvailableException.class, iterator::next);
            assertFalse(loader.isLocked());
            assertFalse(loader.hasTemporaryFiles());
            verify(listener).onLoadEnd(loader);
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
            try (var loader = new USDZLoader(file)) {
                final var chunks = loadAll(loader);

                assertEquals(Double.valueOf(METERS_PER_UNIT), loader.getMetersPerUnit());
                assertEquals(USDUpAxis.Z, loader.getUpAxis());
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

        try (var loader = new USDZLoader(file)) {
            final var chunks = loadAll(loader);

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

        try (var loader = new USDZLoader(file)) {
            final var chunks = loadAll(loader);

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

        try (var loader = new USDZLoader(file)) {
            final var chunks = loadAll(loader);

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

        try (var loader = new USDZLoader(file)) {
            final var chunks = loadAll(loader);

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

        try (var loader = new USDZLoader(file)) {
            loader.setMaxVerticesInChunk(TRIANGLE_VERTICES * TRIANGLE_VERTICES);
            final var chunks = loadAll(loader);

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
            assertFalse(loader.hasTemporaryFiles());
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
    void load_whenTexturesWithListener_deliversEachImageOnce() throws Exception {
        for (final var packaged : List.of(true, false)) {
            final var file = texturedFile(packaged);
            final var delivered = tempDir.resolve("delivered" + packaged + ".jpg").toFile();
            final var names = new ArrayList<String>();
            final var listener = mock(USDZLoaderListener.class);
            doAnswer(invocation -> {
                names.add(invocation.<USDZLoader>getArgument(0).getTextureFileName());
                return delivered;
            }).when(listener).onTextureReceived(any(), anyInt(), anyInt(), anyInt());
            doReturn(true).when(listener).onTextureDataAvailable(any(), any(), anyInt(), anyInt(), anyInt());

            try (var loader = new USDZLoader(file, listener)) {
                final var chunks = loadAll(loader);

                assertFalse(chunks.isEmpty());
                verify(listener, times(1)).onTextureReceived(eq(loader), eq(0), anyInt(), anyInt());
                verify(listener, times(1)).onTextureDataAvailable(eq(loader), eq(delivered), eq(0), anyInt(),
                        anyInt());
                assertEquals(1, names.size());
                assertNotNull(names.get(0));
                assertNull(loader.getTextureFileName());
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
     * image is missing or outside the folder, and that a listener that rejects an image makes loading fail.
     *
     * @throws Exception never happens.
     */
    @Test
    void load_whenNoImageListenerSkipsOrRejects_behavesAsExpected() throws Exception {
        final var file = texturedFile(true);
        final var plain = mock(GeometryLoaderListener.class);
        final var skipping = mock(USDZLoaderListener.class);
        final var rejecting = mock(USDZLoaderListener.class);
        doReturn(tempDir.resolve("rejected.jpg").toFile()).when(rejecting)
                .onTextureReceived(any(), anyInt(), anyInt(), anyInt());
        doReturn(false).when(rejecting).onTextureDataAvailable(any(), any(), anyInt(), anyInt(), anyInt());
        final var missing = mock(USDZLoaderListener.class);
        final var textured = textured("missing.usda", "missing.jpg");
        final var outside = textured("sub/outside.usda", "../" + JPEG_IMAGE);
        Files.copy(TestFiles.get("obj/" + JPEG_IMAGE).toPath(), tempDir.resolve(JPEG_IMAGE),
                StandardCopyOption.REPLACE_EXISTING);

        try (var withoutImages = new USDZLoader(file, plain);
             var skip = new USDZLoader(file, skipping);
             var reject = new USDZLoader(file, rejecting);
             var absent = new USDZLoader(textured, missing);
             var escaping = new USDZLoader(outside, missing)) {
            assertFalse(loadAll(withoutImages).isEmpty());
            assertFalse(loadAll(skip).isEmpty());
            verify(skipping).onTextureReceived(eq(skip), eq(0), anyInt(), anyInt());
            verify(skipping, never()).onTextureDataAvailable(any(), any(), anyInt(), anyInt(), anyInt());
            assertFalse(loadAll(absent).isEmpty());
            assertFalse(loadAll(escaping).isEmpty());
            verify(missing, never()).onTextureReceived(any(), anyInt(), anyInt(), anyInt());

            assertThrows(GeometryDataException.class, reject::load);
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
    void load_whenIterated_notifiesProgress() throws Exception {
        final var progress = new ArrayList<Float>();
        final var listener = mock(GeometryLoaderListener.class);
        doAnswer(invocation -> {
            progress.add(invocation.getArgument(1));
            return null;
        }).when(listener).onLoadProgressChange(any(), any(Float.class));
        try (var loader = new USDZLoader(trianglesFile(), listener)) {
            loader.setMaxVerticesInChunk(TRIANGLE_VERTICES);
            loadAll(loader);
        }

        assertFalse(progress.isEmpty());
        for (var i = 1; i < progress.size(); i++) {
            assertTrue(progress.get(i) >= progress.get(i - 1));
        }
        assertEquals(1.0f, progress.getLast(), 0.0f);
        assertTrue(progress.size() > TRIANGLE_VERTICES);
        verify(listener).onLoadStart(any());
        verify(listener).onLoadEnd(any());
    }

    /**
     * Checks that abandoning or closing a loading in progress releases the temporary files and the package, and that
     * the loader can load again.
     *
     * @throws Exception never happens.
     */
    @Test
    void abandonLoading_whenLoadingInProgress_releasesTemporaryFilesAndLoadsAgain() throws Exception {
        final var file = write(trianglesSource(), "many.usdz", USDLayerEncoding.USDA, true);
        final var before = temporaryFiles();
        final var loader = new USDZLoader(file);
        loader.setMaxVerticesInChunk(TRIANGLE_VERTICES);
        final var iterator = loader.load();
        iterator.next();
        assertTrue(loader.hasTemporaryFiles());
        assertTrue(loader.isPackaged());
        assertTrue(temporaryFiles().size() > before.size());

        loader.abandonLoading();

        assertFalse(loader.hasTemporaryFiles());
        assertFalse(loader.isPackaged());
        assertFalse(loader.isLocked());
        assertEquals(before, temporaryFiles());
        final var again = loader.load();
        assertTrue(again.hasNext());
        again.next();
        assertTrue(loader.hasTemporaryFiles());

        loader.close();

        assertFalse(loader.hasTemporaryFiles());
        assertEquals(before, temporaryFiles());
        assertFalse(loader.hasFile());
    }

    /**
     * Checks that the loader can be used again after a loading ends, and that nothing is left behind.
     *
     * @throws Exception never happens.
     */
    @Test
    void load_whenLoadedTwice_returnsSameChunksAndLeavesNoTemporaryFiles() throws Exception {
        final var before = temporaryFiles();

        try (var loader = new USDZLoader(trianglesFile())) {
            final var first = loadAll(loader);
            assertFalse(loader.hasTemporaryFiles());
            final var second = loadAll(loader);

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

        try (var loader = new USDZLoader(layer("a.usda", START + HAND_TRIANGLE))) {
            loader.setMaxVerticesInChunk(1);
            final var iterator = loader.load();

            assertThrows(GeometryDataException.class, iterator::next);

            assertFalse(loader.isLocked());
            assertFalse(loader.hasTemporaryFiles());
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

        try (var loader = new USDZLoader(file)) {
            final var chunks = loadAll(loader);

            assertEquals(1, chunks.size());
            assertEquals("m", chunks.get(0).getName());
            assertEquals(Double.valueOf(USDASceneReader.FALLBACK_METERS_PER_UNIT), loader.getMetersPerUnit());
            assertEquals(USDUpAxis.Y, loader.getUpAxis());
        }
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
     * Loads all the chunks.
     *
     * @param loader loader.
     * @return chunks.
     * @throws Exception if loading fails.
     */
    private static List<DataChunk> loadAll(final GeometryLoader loader) throws Exception {
        final var result = new ArrayList<DataChunk>();
        final var iterator = loader.load();
        while (iterator.hasNext()) {
            result.add(iterator.next());
        }
        return result;
    }

    /**
     * Creates a loader that returns chunks, to be written.
     *
     * @param chunks chunks to be returned.
     * @return loader.
     * @throws Exception never happens.
     */
    private static GeometryLoader sourceOf(final DataChunk... chunks) throws Exception {
        final var source = mock(GeometryLoader.class);
        final var iterator = mock(DataChunkIterator.class);
        final var remaining = Arrays.asList(chunks).iterator();
        doAnswer(invocation -> remaining.hasNext()).when(iterator).hasNext();
        doAnswer(invocation -> remaining.next()).when(iterator).next();
        doReturn(iterator).when(source).load();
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
    private static GeometryLoader triangleSource() throws Exception {
        return sourceOf(triangle(0.0f));
    }

    /**
     * Creates a source with several triangles, which is returned in several chunks with a small limit.
     *
     * @return source.
     * @throws Exception never happens.
     */
    private static GeometryLoader trianglesSource() throws Exception {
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
     * Writes a source with {@link USDZWriter} and the default unit and up axis.
     *
     * @param source   source.
     * @param name     name of the file.
     * @param encoding encoding of the layer.
     * @param packaged true to write a package.
     * @return the file.
     * @throws Exception if writing fails.
     */
    private File write(final GeometryLoader source, final String name, final USDLayerEncoding encoding,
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
    private File write(final GeometryLoader source, final String name, final USDLayerEncoding encoding,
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
        try (var loader = new OBJLoader(obj)) {
            final var writer = new USDZWriter(loader, target);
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
