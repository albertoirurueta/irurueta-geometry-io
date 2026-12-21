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
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyFloat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * Tests for {@link ThreeDSLoader}.
 */
class ThreeDSLoaderTest {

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
     * Number of triangles of a quad.
     */
    private static final int QUAD_TRIANGLES = 2;

    /**
     * Maximum number of vertices of a chunk used to split chunks.
     */
    private static final int SMALL_CHUNK = 3;

    /**
     * Size of a chunk header.
     */
    private static final int HEADER = 6;

    /**
     * Value that no chunk identifier uses.
     */
    private static final int UNKNOWN_CHUNK = 0x7777;

    /**
     * Declared size that is larger than any generated file.
     */
    private static final long HUGE_SIZE = 100000L;

    /**
     * Memory limit that keeps files streamed.
     */
    private static final long STREAMED_LIMIT = 1L;

    /**
     * Memory limit that maps files.
     */
    private static final long MAPPED_LIMIT = Long.MAX_VALUE;

    /**
     * Name of the first generated object.
     */
    private static final String FIRST_OBJECT = "First";

    /**
     * Name of the second generated object.
     */
    private static final String SECOND_OBJECT = "Second";

    /**
     * Name of the first generated material.
     */
    private static final String FIRST_MATERIAL = "Red";

    /**
     * Name of the second generated material.
     */
    private static final String SECOND_MATERIAL = "Textured";

    /**
     * Texture file name of the second generated material.
     */
    private static final String TEXTURE = "WOOD.JPG";

    /**
     * Red component of the first material.
     */
    private static final int RED = 200;

    /**
     * Expected triangles of {@code assimp-cube_with_diffuse_texture.3DS} (MeshLab).
     */
    private static final int DIFFUSE_CUBE_TRIANGLES = 12;

    /**
     * Expected triangles of {@code assimp-cube_with_specular_texture.3DS} (MeshLab).
     */
    private static final int SPECULAR_CUBE_TRIANGLES = 12;

    /**
     * Expected triangles of {@code assimp-cubes_with_alpha.3DS} (MeshLab).
     */
    private static final int ALPHA_CUBES_TRIANGLES = 60;

    /**
     * Expected triangles of {@code assimp-RotatingCube.3DS} (MeshLab).
     */
    private static final int ROTATING_CUBE_TRIANGLES = 12;

    /**
     * Expected triangles of {@code assimp-test1.3ds} (MeshLab).
     */
    private static final int TEST1_TRIANGLES = 108;

    /**
     * Positions of a quad.
     */
    private static final float[] QUAD = {0, 0, 0, 1, 0, 0, 1, 1, 0, 0, 1, 0};

    /**
     * Faces of a quad.
     */
    private static final int[] QUAD_FACES = {0, 1, 2, 0, 2, 3};

    /**
     * Texture coordinates of a quad.
     */
    private static final float[] QUAD_UV = {0, 0, 1, 0, 1, 1, 0, 1};

    /**
     * Positions of a single triangle.
     */
    private static final float[] TRIANGLE = {0, 0, 0, 1, 0, 0, 0, 1, 0};

    /**
     * Face of a single triangle.
     */
    private static final int[] TRIANGLE_FACE = {0, 1, 2};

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
        final var loader = new ThreeDSLoader();

        assertFalse(loader.isReady());
        assertFalse(loader.hasFile());
        assertEquals(GeometryFormat.THREE_DS, loader.getGeometryFormat());
        assertEquals(GeometryLoader.DEFAULT_MAX_VERTICES_IN_CHUNK, loader.getMaxVerticesInChunk());
        assertTrue(loader.getTextureMaterials().isEmpty());
    }

    /**
     * Checks that every constructor stores its arguments.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void constructor_whenArguments_storesThem() throws IOException {
        final var f = writeQuad("quad.3ds");
        final var listener = mock(GeometryLoaderListener.class);

        try (final var a = new ThreeDSLoader(SMALL_CHUNK);
             final var b = new ThreeDSLoader(f);
             final var c = new ThreeDSLoader(f, SMALL_CHUNK);
             final var d = new ThreeDSLoader(listener);
             final var e = new ThreeDSLoader(listener, SMALL_CHUNK);
             final var g = new ThreeDSLoader(f, listener);
             final var h = new ThreeDSLoader(f, listener, SMALL_CHUNK)) {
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
        assertThrows(IllegalArgumentException.class, () -> new ThreeDSLoader(0));
    }

    /**
     * Checks that a valid file is valid and can be loaded after being validated.
     *
     * @throws Exception if something fails.
     */
    @Test
    void isValidFile_whenValidFile_returnsTrueAndKeepsFileLoadable() throws Exception {
        final var f = writeQuad("quad.3ds");

        try (final var loader = new ThreeDSLoader(f)) {
            assertTrue(loader.isValidFile());
            assertTrue(loader.isValidFile());
            assertEquals(QUAD_TRIANGLES, countTriangles(loadAll(loader)));
        }
    }

    /**
     * Checks that a file without mesh data is valid.
     *
     * @throws Exception if something fails.
     */
    @Test
    void isValidFile_whenFileWithoutMeshData_returnsTrue() throws Exception {
        final var f = write("empty.3ds", ThreeDSTestFileBuilder.chunk(ThreeDSChunk.M3DMAGIC,
                new byte[0]));

        try (final var loader = new ThreeDSLoader(f)) {
            assertTrue(loader.isValidFile());
        }
    }

    /**
     * Checks that invalid contents are not valid files.
     *
     * @param name    description of the case.
     * @param content content of the file.
     * @throws Exception if something fails.
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidFiles")
    void isValidFile_whenInvalidContent_returnsFalse(final String name, final byte[] content) throws Exception {
        final var f = write("invalid.3ds", content);

        try (final var loader = new ThreeDSLoader(f)) {
            assertFalse(loader.isValidFile());
        }
    }

    /**
     * Checks that a file cannot be validated without file or while locked.
     *
     * @throws Exception if something fails.
     */
    @Test
    void isValidFile_whenNoFileOrLocked_throws() throws Exception {
        assertThrows(IOException.class, () -> new ThreeDSLoader().isValidFile());

        final var f = writeQuad("quad.3ds");
        try (final var loader = new ThreeDSLoader(f)) {
            loader.load();

            assertThrows(LockedException.class, loader::isValidFile);
        }
    }

    /**
     * Checks the detection of the head of a 3DS file.
     */
    @Test
    void isThreeDSHead_whenHeads_detectsOnlyThreeDS() {
        final var valid = new ThreeDSTestFileBuilder().build();
        final var onlyHeader = ThreeDSTestFileBuilder.chunk(ThreeDSChunk.M3DMAGIC, new byte[0]);

        assertTrue(ThreeDSLoader.isThreeDSHead(valid, valid.length, valid.length));
        assertTrue(ThreeDSLoader.isThreeDSHead(onlyHeader, onlyHeader.length, onlyHeader.length));
        assertFalse(ThreeDSLoader.isThreeDSHead(valid, HEADER - 1, valid.length));
        assertFalse(ThreeDSLoader.isThreeDSHead(valid, HEADER, valid.length));
        assertFalse(ThreeDSLoader.isThreeDSHead(valid, valid.length, valid.length - 1));
    }

    /**
     * Checks that a file is loaded in chunks, one for each object and material, with names, materials, normals,
     * texture coordinates and bounds.
     *
     * @throws Exception if something fails.
     */
    @Test
    void load_whenSeveralObjectsAndMaterials_returnsChunksOfEachObjectAndMaterial() throws Exception {
        final var f = write("several.3ds", severalObjects().build());

        try (final var loader = new ThreeDSLoader(f)) {
            final var chunks = loadAll(loader);

            assertEquals(CORNERS, chunks.size());
            final var first = chunks.get(0);
            final var second = chunks.get(1);
            final var third = chunks.get(2);
            assertEquals(FIRST_OBJECT, first.getName());
            assertEquals(FIRST_OBJECT, second.getName());
            assertEquals(SECOND_OBJECT, third.getName());
            assertEquals(FIRST_MATERIAL, ((ThreeDSMaterial) first.getMaterial()).getMaterialName());
            assertEquals(SECOND_MATERIAL, ((ThreeDSMaterial) second.getMaterial()).getMaterialName());
            assertNull(third.getMaterial());
            assertEquals(RED, first.getMaterial().getDiffuseRedColor());
            assertEquals(1, first.getIndicesData().length / CORNERS);
            assertEquals(1, second.getIndicesData().length / CORNERS);
            assertEquals(1, third.getIndicesData().length / CORNERS);
            assertNotNull(first.getTextureCoordinatesData());
            assertNull(third.getTextureCoordinatesData());
            assertEquals(0.0f, first.getMinX(), ABSOLUTE_ERROR);
            assertEquals(1.0f, first.getMaxX(), ABSOLUTE_ERROR);
            assertEquals(1.0f, first.getMaxY(), ABSOLUTE_ERROR);
            assertUnitNormals(chunks);
            assertEquals(1, loader.getTextureMaterials().size());
            assertEquals(TEXTURE, loader.getTextureMaterials().get(0).getDiffuseTextureMap().getFileName());
        }
    }

    /**
     * Checks that the normals follow the smoothing groups.
     *
     * @throws Exception if something fails.
     */
    @Test
    void load_whenFlatQuad_returnsNormalOfThePlane() throws Exception {
        final var f = writeQuad("quad.3ds");

        try (final var loader = new ThreeDSLoader(f)) {
            final var chunks = loadAll(loader);

            assertEquals(1, chunks.size());
            final var normals = chunks.get(0).getNormalsData();
            for (var i = 0; i < normals.length; i += COORDS) {
                assertEquals(0.0f, normals[i], ABSOLUTE_ERROR);
                assertEquals(0.0f, normals[i + 1], ABSOLUTE_ERROR);
                assertEquals(1.0f, normals[i + 2], ABSOLUTE_ERROR);
            }
        }
    }

    /**
     * Checks that materials that come after the objects are used.
     *
     * @throws Exception if something fails.
     */
    @Test
    void load_whenMaterialsAfterObjects_assignsMaterials() throws Exception {
        final var builder = new ThreeDSTestFileBuilder()
                .object(new ThreeDSTestFileBuilder.ObjectSpec(FIRST_OBJECT, TRIANGLE, TRIANGLE_FACE)
                        .materialGroup(FIRST_MATERIAL, 0))
                .material(new ThreeDSTestFileBuilder.MaterialSpec(FIRST_MATERIAL));
        final var f = write("late.3ds", builder.build());

        try (final var loader = new ThreeDSLoader(f)) {
            final var chunks = loadAll(loader);

            assertEquals(1, chunks.size());
            assertEquals(FIRST_MATERIAL, ((ThreeDSMaterial) chunks.get(0).getMaterial()).getMaterialName());
        }
    }

    /**
     * Checks that keyframer, camera and unknown chunks are skipped.
     *
     * @throws Exception if something fails.
     */
    @Test
    void load_whenKeyframerCameraAndUnknownChunks_skipsThem() throws Exception {
        final var builder = new ThreeDSTestFileBuilder()
                .camera("Cam")
                .rawDataChunk(UNKNOWN_CHUNK, ThreeDSTestFileBuilder.COMPUTED_SIZE, new byte[]{1, 2, 3})
                .object(new ThreeDSTestFileBuilder.ObjectSpec(FIRST_OBJECT, QUAD, QUAD_FACES))
                .rawChunk(UNKNOWN_CHUNK, ThreeDSTestFileBuilder.COMPUTED_SIZE, new byte[]{1})
                .keyframer();
        final var f = write("skip.3ds", builder.build());

        try (final var loader = new ThreeDSLoader(f)) {
            assertEquals(QUAD_TRIANGLES, countTriangles(loadAll(loader)));
        }
    }

    /**
     * Checks that a file without objects loads no chunks and finishes loading.
     *
     * @throws Exception if something fails.
     */
    @Test
    void load_whenNoObjects_loadsNoChunksAndUnlocks() throws Exception {
        final var listener = mock(GeometryLoaderListener.class);
        final var f = write("none.3ds", new ThreeDSTestFileBuilder()
                .material(new ThreeDSTestFileBuilder.MaterialSpec(FIRST_MATERIAL)).build());

        try (final var loader = new ThreeDSLoader(f, listener)) {
            assertFalse(loader.load().hasNext());

            assertFalse(loader.isLocked());
            verify(listener).onLoadStart(loader);
            verify(listener).onLoadEnd(loader);
        }
    }

    /**
     * Checks that a file without mesh data loads no chunks.
     *
     * @throws Exception if something fails.
     */
    @Test
    void load_whenNoMeshData_loadsNoChunks() throws Exception {
        final var f = write("nodata.3ds", ThreeDSTestFileBuilder.chunk(ThreeDSChunk.M3DMAGIC, new byte[0]));

        try (final var loader = new ThreeDSLoader(f)) {
            assertFalse(loader.load().hasNext());
            assertFalse(loader.isLocked());
        }
    }

    /**
     * Checks that an object without faces between two with faces is skipped.
     *
     * @throws Exception if something fails.
     */
    @Test
    void load_whenObjectWithoutFacesInTheMiddle_skipsIt() throws Exception {
        final var builder = new ThreeDSTestFileBuilder()
                .object(new ThreeDSTestFileBuilder.ObjectSpec(FIRST_OBJECT, TRIANGLE, TRIANGLE_FACE))
                .object(new ThreeDSTestFileBuilder.ObjectSpec("Empty", new float[0], new int[0]))
                .object(new ThreeDSTestFileBuilder.ObjectSpec(SECOND_OBJECT, TRIANGLE, TRIANGLE_FACE));
        final var f = write("middle.3ds", builder.build());

        try (final var loader = new ThreeDSLoader(f)) {
            final var chunks = loadAll(loader);

            assertEquals(QUAD_TRIANGLES, chunks.size());
            assertEquals(FIRST_OBJECT, chunks.get(0).getName());
            assertEquals(SECOND_OBJECT, chunks.get(1).getName());
        }
    }

    /**
     * Checks that a small maximum number of vertices splits chunks and that unlimited keeps one chunk.
     *
     * @throws Exception if something fails.
     */
    @Test
    void load_whenMaxVerticesInChunk_splitsChunks() throws Exception {
        final var f = writeQuad("quad.3ds");

        try (final var small = new ThreeDSLoader(f, SMALL_CHUNK)) {
            final var chunks = loadAll(small);

            assertEquals(QUAD_TRIANGLES, chunks.size());
            assertEquals(QUAD_TRIANGLES, countTriangles(chunks));
            for (final var chunk : chunks) {
                assertTrue(chunk.getVerticesCoordinatesData().length / COORDS <= SMALL_CHUNK);
            }
        }
        try (final var unlimited = new ThreeDSLoader(f)) {
            unlimited.setMaxVerticesInChunk(GeometryLoader.UNLIMITED_VERTICES);

            assertEquals(1, loadAll(unlimited).size());
        }
    }

    /**
     * Checks the calls to the listener.
     *
     * @throws Exception if something fails.
     */
    @Test
    void load_whenListener_notifiesStartProgressAndEnd() throws Exception {
        final var listener = mock(GeometryLoaderListener.class);
        final var f = write("several.3ds", severalObjects().build());

        try (final var loader = new ThreeDSLoader(f, listener)) {
            final var iterator = loader.load();

            verify(listener).onLoadStart(loader);
            assertTrue(loader.isLocked());
            while (iterator.hasNext()) {
                iterator.next();
            }

            verify(listener, atLeastOnce()).onLoadProgressChange(eq(loader), anyFloat());
            verify(listener).onLoadProgressChange(loader, 1.0f);
            verify(listener, times(1)).onLoadEnd(loader);
            assertFalse(loader.isLocked());
        }
    }

    /**
     * Checks that the file can be loaded again after finishing and after abandoning the load.
     *
     * @throws Exception if something fails.
     */
    @Test
    void load_whenReloaded_returnsSameChunks() throws Exception {
        final var f = write("several.3ds", severalObjects().build());

        try (final var loader = new ThreeDSLoader(f)) {
            final var first = loadAll(loader);
            final var second = loadAll(loader);
            assertEquals(first.size(), second.size());

            loader.load().next();
            loader.abandonLoading();
            assertFalse(loader.isLocked());
            assertEquals(first.size(), loadAll(loader).size());
        }
    }

    /**
     * Checks that truncated and malformed files raise a loader exception and release the lock.
     *
     * @param name    description of the case.
     * @param content content of the file.
     * @throws Exception if something fails.
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("malformedFiles")
    void load_whenMalformedFile_throwsLoaderExceptionAndUnlocks(final String name, final byte[] content)
            throws Exception {
        final var f = write("bad.3ds", content);

        try (final var loader = new ThreeDSLoader(f)) {
            assertThrows(LoaderException.class, () -> loadAll(loader));

            assertFalse(loader.isLocked());
        }
    }

    /**
     * Checks that loading without a file is not allowed.
     */
    @Test
    void load_whenNotReady_throwsNotReadyException() {
        assertThrows(NotReadyException.class, () -> new ThreeDSLoader().load());
    }

    /**
     * Checks that a loader that is loading cannot start again.
     *
     * @throws Exception if something fails.
     */
    @Test
    void load_whenLocked_throwsLockedException() throws Exception {
        final var f = writeQuad("quad.3ds");

        try (final var loader = new ThreeDSLoader(f)) {
            loader.load();

            assertThrows(LockedException.class, loader::load);
        }
    }

    /**
     * Checks that asking for a chunk after the last one fails.
     *
     * @throws Exception if something fails.
     */
    @Test
    void next_whenNoMoreChunks_throwsNotAvailableException() throws Exception {
        final var f = writeQuad("quad.3ds");

        try (final var loader = new ThreeDSLoader(f)) {
            final var iterator = loader.load();
            iterator.next();

            assertFalse(iterator.hasNext());
            assertThrows(NotAvailableException.class, iterator::next);
        }
    }

    /**
     * Checks that both readers load the same chunks.
     *
     * @throws Exception if something fails.
     */
    @Test
    void load_whenStreamedOrMapped_returnsSameChunks() throws Exception {
        final var f = write("several.3ds", severalObjects().build());

        final var streamed = loadWithLimit(f, STREAMED_LIMIT);
        final var mapped = loadWithLimit(f, MAPPED_LIMIT);

        assertEquals(streamed.size(), mapped.size());
        for (var i = 0; i < streamed.size(); i++) {
            assertTrue(Arrays.equals(streamed.get(i).getVerticesCoordinatesData(),
                    mapped.get(i).getVerticesCoordinatesData()));
            assertTrue(Arrays.equals(streamed.get(i).getIndicesData(), mapped.get(i).getIndicesData()));
        }
    }

    /**
     * Checks that the committed samples have the triangle counts of MeshLab, the texture file names of the
     * materials and normals of unit length.
     *
     * @param fileName  name of the sample.
     * @param triangles triangles reported by MeshLab.
     * @param textures  texture file names of {@code 3ds-samples.md}.
     * @throws Exception if something fails.
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("samples")
    void load_whenSample_matchesMeshLab(final String fileName, final int triangles, final String[] textures)
            throws Exception {
        try (final var loader = new ThreeDSLoader(new File(INPUT_FOLDER + fileName))) {
            assertTrue(loader.isValidFile());
            final var chunks = loadAll(loader);

            assertEquals(triangles, countTriangles(chunks));
            assertUnitNormals(chunks);
            final var names = loader.getTextureMaterials().stream()
                    .map(m -> m.getDiffuseTextureMap().getFileName()).toList();
            for (final var texture : textures) {
                assertTrue(names.contains(texture), texture);
            }
        }
    }

    /**
     * Provides invalid files.
     *
     * @return names and contents.
     */
    private static Stream<Arguments> invalidFiles() {
        final var wrongChild = ThreeDSTestFileBuilder.chunk(ThreeDSChunk.M3DMAGIC,
                ThreeDSTestFileBuilder.chunk(UNKNOWN_CHUNK, new byte[0]));
        final var wrongMagic = new ThreeDSTestFileBuilder().build();
        wrongMagic[0] = 'P';
        return Stream.of(
                Arguments.of("empty", new byte[0]),
                Arguments.of("short", new byte[]{'M', 'M', 1}),
                Arguments.of("wrong magic", wrongMagic),
                Arguments.of("wrong first child", wrongChild),
                Arguments.of("declared size over the file", ThreeDSTestFileBuilder.chunk(ThreeDSChunk.M3DMAGIC,
                        HUGE_SIZE, new byte[HEADER])));
    }

    /**
     * Provides truncated and malformed files.
     *
     * @return names and contents.
     */
    private static Stream<Arguments> malformedFiles() {
        final var valid = severalObjects().build();
        final var truncated = Arrays.copyOf(valid, valid.length - 1);
        final var badIndex = new ThreeDSTestFileBuilder()
                .object(new ThreeDSTestFileBuilder.ObjectSpec(FIRST_OBJECT, TRIANGLE, new int[]{0, 1, 2 + 1}))
                .build();
        final var smallChunk = new ThreeDSTestFileBuilder()
                .rawDataChunk(UNKNOWN_CHUNK, 1, new byte[0]).build();
        final var longChunk = new ThreeDSTestFileBuilder()
                .rawDataChunk(UNKNOWN_CHUNK, HUGE_SIZE, new byte[0]).build();
        final var notMain = ThreeDSTestFileBuilder.chunk(UNKNOWN_CHUNK, new byte[HEADER]);
        return Stream.of(
                Arguments.of("truncated", truncated),
                Arguments.of("face index out of range", badIndex),
                Arguments.of("chunk smaller than its header", smallChunk),
                Arguments.of("chunk ends after its parent", longChunk),
                Arguments.of("not a main chunk", notMain));
    }

    /**
     * Provides the committed samples.
     *
     * @return file name, triangles and texture file names.
     */
    private static Stream<Arguments> samples() {
        return Stream.of(
                Arguments.of("assimp-cube_with_diffuse_texture.3DS", DIFFUSE_CUBE_TRIANGLES,
                        new String[]{"TEST.PNG"}),
                Arguments.of("assimp-cube_with_specular_texture.3DS", SPECULAR_CUBE_TRIANGLES, new String[0]),
                Arguments.of("assimp-cubes_with_alpha.3DS", ALPHA_CUBES_TRIANGLES,
                        new String[]{"BERETTA_.JPG"}),
                Arguments.of("assimp-RotatingCube.3DS", ROTATING_CUBE_TRIANGLES, new String[0]),
                Arguments.of("assimp-test1.3ds", TEST1_TRIANGLES,
                        new String[]{"IMAGE1.JPG", "CWALL02.JPG", "IMAGE2.JPG"}));
    }

    /**
     * Builds a file with two objects and two materials, one of them with texture.
     *
     * @return builder of the file.
     */
    private static ThreeDSTestFileBuilder severalObjects() {
        return new ThreeDSTestFileBuilder()
                .material(new ThreeDSTestFileBuilder.MaterialSpec(FIRST_MATERIAL)
                        .color24(ThreeDSChunk.MAT_DIFFUSE, ThreeDSChunk.COLOR_24, RED, 0, 0))
                .material(new ThreeDSTestFileBuilder.MaterialSpec(SECOND_MATERIAL).textureMap(TEXTURE))
                .object(new ThreeDSTestFileBuilder.ObjectSpec(FIRST_OBJECT, QUAD, QUAD_FACES)
                        .texCoords(QUAD_UV)
                        .materialGroup(FIRST_MATERIAL, 0)
                        .materialGroup(SECOND_MATERIAL, 1))
                .object(new ThreeDSTestFileBuilder.ObjectSpec(SECOND_OBJECT, TRIANGLE, TRIANGLE_FACE));
    }

    /**
     * Loads every chunk of a loader.
     *
     * @param loader loader to load from.
     * @return loaded chunks.
     * @throws Exception if something fails.
     */
    private static List<DataChunk> loadAll(final ThreeDSLoader loader) throws Exception {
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
        try (final var loader = new ThreeDSLoader()) {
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

    /**
     * Checks that every normal of some chunks has unit length.
     *
     * @param chunks chunks to check.
     */
    private static void assertUnitNormals(final List<DataChunk> chunks) {
        for (final var chunk : chunks) {
            final var normals = chunk.getNormalsData();
            for (var i = 0; i < normals.length; i += COORDS) {
                final var length = Math.sqrt(normals[i] * normals[i] + normals[i + 1] * normals[i + 1]
                        + normals[i + 2] * normals[i + 2]);
                assertEquals(1.0, length, ABSOLUTE_ERROR);
            }
        }
    }

    /**
     * Writes a file with a single quad.
     *
     * @param name name of the file.
     * @return written file.
     * @throws IOException if an I/O error occurs.
     */
    private File writeQuad(final String name) throws IOException {
        return write(name, new ThreeDSTestFileBuilder()
                .object(new ThreeDSTestFileBuilder.ObjectSpec(FIRST_OBJECT, QUAD, QUAD_FACES)).build());
    }

    /**
     * Writes a file in the temporary folder.
     *
     * @param name    name of the file.
     * @param content content of the file.
     * @return written file.
     * @throws IOException if an I/O error occurs.
     */
    private File write(final String name, final byte[] content) throws IOException {
        final var target = tempDir.resolve(name);
        Files.write(target, content);
        return target.toFile();
    }
}
