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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link LoaderBinary}.
 */
class LoaderBinaryTest {

    /**
     * Size of the buffers used to compare texture data.
     */
    private static final int BUFFER_SIZE = 1024;

    /**
     * Folder containing the input meshes used by the tests.
     */
    private static final String INPUT_FOLDER = "./src/test/java/com/irurueta/geometry/io/";

    /**
     * Name of the PLY file converted to binary format by several tests.
     */
    private static final String RANDOM_BIG_PLY = "randomBig.ply";

    /**
     * Name of the binary file generated from {@link #RANDOM_BIG_PLY}.
     */
    private static final String RANDOM_BIG_BIN = "randomBig.bin";

    /**
     * Binary format version supported by the loader.
     */
    private static final byte SUPPORTED_VERSION = 2;

    /**
     * Identifier of the textures declared in crafted files.
     */
    private static final int TEXTURE_ID = 5;

    /**
     * Width and height of the textures declared in crafted files.
     */
    private static final int TEXTURE_SIZE = 4;

    /**
     * Maximum value of the progress notified by the loader.
     */
    private static final float MAX_PROGRESS = 1.0f;

    /**
     * Maximum X coordinate of the bounding box built by {@link #bbox()}.
     */
    private static final float BBOX_MAX_X = 4.0f;

    /**
     * Minimum X coordinate of the bounding box built by {@link #bbox()}.
     */
    private static final float BBOX_MIN_X = -1.0f;

    /**
     * Minimum Y coordinate of the bounding box built by {@link #bbox()}.
     */
    private static final float BBOX_MIN_Y = -2.0f;

    /**
     * Minimum Z coordinate of the bounding box built by {@link #bbox()}.
     */
    private static final float BBOX_MIN_Z = -3.0f;

    /**
     * Maximum Y coordinate of the bounding box built by {@link #bbox()}.
     */
    private static final float BBOX_MAX_Y = 5.0f;

    /**
     * Maximum Z coordinate of the bounding box built by {@link #bbox()}.
     */
    private static final float BBOX_MAX_Z = 6.0f;

    /**
     * Number of chunks written by the test that reads several chunks.
     */
    private static final int CHUNK_COUNT = 3;

    /**
     * Identifier of the material that has no optional data.
     */
    private static final int EMPTY_MATERIAL_ID = 3;

    /**
     * Number of bytes used by the vertices coordinates of the chunk built by {@link #fullPayload(boolean)}.
     */
    private static final int COORDS_BYTES = 12;

    /**
     * Third vertex coordinate of the chunk built by {@link #fullPayload(boolean)}.
     */
    private static final float COORD_Z = 3.0f;

    /**
     * Number of color components of the chunk built by {@link #fullPayload(boolean)}.
     */
    private static final int COLOR_COMPONENTS = 3;

    /**
     * Red component of the color of the chunk built by {@link #fullPayload(boolean)}.
     */
    private static final int COLOR_RED = 255;

    /**
     * Green component of the color of the chunk built by {@link #fullPayload(boolean)}.
     */
    private static final int COLOR_GREEN = 128;

    /**
     * Number of bytes used by the indices of the chunk built by {@link #fullPayload(boolean)}.
     */
    private static final int INDICES_BYTES = 4;

    /**
     * Second index of the chunk built by {@link #fullPayload(boolean)}.
     */
    private static final int SECOND_INDEX = 258;

    /**
     * Number of bytes used by the texture coordinates of the chunk built by {@link #fullPayload(boolean)}.
     */
    private static final int TEXTURE_COORDS_BYTES = 8;

    /**
     * First texture coordinate of the chunk built by {@link #fullPayload(boolean)}.
     */
    private static final float TEXTURE_COORD_U = 0.5f;

    /**
     * Second texture coordinate of the chunk built by {@link #fullPayload(boolean)}.
     */
    private static final float TEXTURE_COORD_V = 0.25f;

    /**
     * Number of bytes used by the normals of the chunk built by {@link #fullPayload(boolean)}.
     */
    private static final int NORMALS_BYTES = 12;

    /**
     * Identifier of the material built by {@link #fullPayload(boolean)}.
     */
    private static final int MATERIAL_ID = 7;

    /**
     * Ambient red color of the material.
     */
    private static final int AMBIENT_RED = 200;

    /**
     * Ambient green color of the material.
     */
    private static final int AMBIENT_GREEN = 100;

    /**
     * Ambient blue color of the material.
     */
    private static final int AMBIENT_BLUE = 50;

    /**
     * Diffuse red color of the material.
     */
    private static final int DIFFUSE_RED = 201;

    /**
     * Diffuse green color of the material.
     */
    private static final int DIFFUSE_GREEN = 101;

    /**
     * Diffuse blue color of the material.
     */
    private static final int DIFFUSE_BLUE = 51;

    /**
     * Specular red color of the material.
     */
    private static final int SPECULAR_RED = 202;

    /**
     * Specular green color of the material.
     */
    private static final int SPECULAR_GREEN = 102;

    /**
     * Specular blue color of the material.
     */
    private static final int SPECULAR_BLUE = 52;

    /**
     * Specular coefficient of the material.
     */
    private static final float SPECULAR_COEFFICIENT = 0.75f;

    /**
     * Identifier of the ambient texture map of the material.
     */
    private static final int AMBIENT_MAP_ID = 10;

    /**
     * Identifier of the diffuse texture map of the material.
     */
    private static final int DIFFUSE_MAP_ID = 11;

    /**
     * Identifier of the specular texture map of the material.
     */
    private static final int SPECULAR_MAP_ID = 12;

    /**
     * Identifier of the alpha texture map of the material.
     */
    private static final int ALPHA_MAP_ID = 13;

    /**
     * Identifier of the bump texture map of the material.
     */
    private static final int BUMP_MAP_ID = 14;

    /**
     * Width of the bump texture map of the material.
     */
    private static final int BUMP_MAP_WIDTH = 640;

    /**
     * Height of the bump texture map of the material.
     */
    private static final int BUMP_MAP_HEIGHT = 480;

    /**
     * Width of the texture maps that are not checked.
     */
    private static final int MAP_WIDTH = 3;

    /**
     * Height of the texture maps that are not checked.
     */
    private static final int MAP_HEIGHT = 4;

    /**
     * Transparency of the material.
     */
    private static final int TRANSPARENCY = 220;

    /**
     * Declared length of a texture that is longer than the file.
     */
    private static final long HUGE_TEXTURE_LENGTH = 1000L;

    /**
     * Declared size of a chunk that is longer than the file.
     */
    private static final int HUGE_CHUNK_SIZE = 1000;

    /**
     * Declared size of a negative chunk.
     */
    private static final int NEGATIVE_CHUNK_SIZE = -5;

    /**
     * Number of filler bytes used to build crafted payloads.
     */
    private static final int FILLER_LENGTH = 8;

    /**
     * Declared negative size of floating point data.
     */
    private static final int NEGATIVE_FLOAT_SIZE = -4;

    /**
     * Declared negative size of indices data.
     */
    private static final int NEGATIVE_INDICES_SIZE = -2;

    /**
     * Declared size that is not a multiple of the element size.
     */
    private static final int ODD_SIZE = 3;

    /**
     * Declared size of floating point data that exceeds the chunk.
     */
    private static final int EXCEEDING_FLOAT_SIZE = 400;

    /**
     * Declared size of colors or indices data that exceeds the chunk.
     */
    private static final int EXCEEDING_SIZE = 100;

    /**
     * Folder where generated files are stored. It is removed once each test finishes.
     */
    @TempDir
    private Path tempDir;

    /**
     * True while all start notifications received so far are valid.
     */
    private boolean startValid = true;

    /**
     * True while all end notifications received so far are valid.
     */
    private boolean endValid = true;

    /**
     * True while all progress notifications received so far are valid.
     */
    private boolean progressValid = true;

    /**
     * True while the loader was locked in all notifications received so far.
     */
    private boolean lockedValid = true;

    /**
     * Number of start notifications received.
     */
    private int startCounter = 0;

    /**
     * Number of end notifications received.
     */
    private int endCounter = 0;

    /**
     * Last progress notified.
     */
    private float previousProgress = 0.0f;

    /**
     * Textures generated by the OBJ loader, indexed by identifier.
     */
    private final Map<Integer, File> objTextures = new HashMap<>();

    /**
     * Textures generated by the binary loader, indexed by identifier.
     */
    private final Map<Integer, File> binTextures = new HashMap<>();

    /**
     * Checks that the empty constructor creates a loader that is not ready.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void constructor_whenNoArguments_createsLoaderNotReady() throws Exception {
        try (final var loader = new LoaderBinary()) {
            assertFalse(loader.isReady());
            assertEquals(MeshFormat.MESH_FORMAT_BINARY2, loader.getMeshFormat());
            assertFalse(loader.isLocked());
            assertNull(loader.getListener());
            assertThrows(IOException.class, loader::isValidFile);
            assertThrows(NotReadyException.class, loader::load);
        }
    }

    /**
     * Checks that the constructor with a file creates a ready loader.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void constructor_whenFile_createsLoaderReady() throws Exception {
        final var outputFile = convertRandomBigToBin();

        try (final var loader = new LoaderBinary(outputFile)) {
            assertTrue(loader.isReady());
            assertEquals(MeshFormat.MESH_FORMAT_BINARY2, loader.getMeshFormat());
            assertFalse(loader.isLocked());
            assertNull(loader.getListener());
        }
    }

    /**
     * Checks that the constructor with a file that does not exist fails.
     */
    @Test
    void constructor_whenFileDoesNotExist_throwsIOException() {
        final var badFile = new File("./non-existing");
        assertFalse(badFile.exists());

        assertThrows(IOException.class, () -> new LoaderBinary(badFile));
    }

    /**
     * Checks that the constructor with a listener creates a loader that is not ready.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void constructor_whenListener_createsLoaderNotReadyWithListener() throws Exception {
        final var listener = mock(LoaderListener.class);

        try (final var loader = new LoaderBinary(listener)) {
            assertFalse(loader.isReady());
            assertEquals(MeshFormat.MESH_FORMAT_BINARY2, loader.getMeshFormat());
            assertFalse(loader.isLocked());
            assertEquals(listener, loader.getListener());
            assertThrows(IOException.class, loader::isValidFile);
            assertThrows(NotReadyException.class, loader::load);
        }
    }

    /**
     * Checks that the constructor with a file and a listener creates a ready loader.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void constructor_whenFileAndListener_createsLoaderReadyWithListener() throws Exception {
        final var outputFile = convertRandomBigToBin();
        final var listener = mock(LoaderListener.class);

        try (final var loader = new LoaderBinary(outputFile, listener)) {
            assertTrue(loader.isReady());
            assertEquals(MeshFormat.MESH_FORMAT_BINARY2, loader.getMeshFormat());
            assertFalse(loader.isLocked());
            assertEquals(listener, loader.getListener());
        }
    }

    /**
     * Checks that the constructor with a file that does not exist and a listener fails.
     */
    @Test
    void constructor_whenFileDoesNotExistAndListener_throwsIOException() {
        final var badFile = new File("./non-existing");
        final var listener = mock(LoaderListener.class);
        assertFalse(badFile.exists());

        assertThrows(IOException.class, () -> new LoaderBinary(badFile, listener));
    }

    /**
     * Checks that setting a file makes the loader ready.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void setFile_whenFileProvided_loaderHasFileAndIsReady() throws Exception {
        final var outputFile = convertRandomBigToBin();

        try (final var loader = new LoaderBinary()) {
            assertFalse(loader.hasFile());
            assertFalse(loader.isReady());

            loader.setFile(outputFile);

            assertTrue(loader.hasFile());
            assertTrue(loader.isReady());
        }
    }

    /**
     * Checks that a listener can be set and retrieved.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void setListener_whenListenerProvided_getListenerReturnsListener() throws Exception {
        try (final var loader = new LoaderBinary()) {
            assertNull(loader.getListener());

            final var listener = mock(LoaderListener.class);
            loader.setListener(listener);

            assertEquals(listener, loader.getListener());
        }
    }

    /**
     * Checks that a file generated by the binary mesh writer is valid.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void isValidFile_whenFileIsGeneratedBinary_returnsTrue() throws Exception {
        final var outputFile = convertRandomBigToBin();

        try (final var loader = new LoaderBinary(outputFile)) {
            assertTrue(loader.isValidFile());
        }
    }

    /**
     * Checks that loading notifies the listener while the loader is locked.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void load_whenListenerSet_notifiesListenerOnceWhileLocked() throws Exception {
        final var outputFile = convertRandomBigToBin();
        final var listener = createObservingListener();

        try (final var loader = new LoaderBinary(outputFile)) {
            loader.setListener(listener);
            final var it = loader.load();
            while (it.hasNext()) {
                it.next();
            }
        }

        verify(listener).onLoadStart(any());
        verify(listener).onLoadEnd(any());
        assertTrue(isEndValid());
        assertTrue(isLockedValid());
        assertTrue(isStartValid());
    }

    /**
     * Checks that a binary file generated from a PLY file contains the same chunks as the PLY file.
     *
     * @param inputFile name of the PLY file.
     * @param binFile   name of the generated binary file.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest(name = "{index} => inputFile={0}, binFile={1}")
    @CsvSource({RANDOM_BIG_PLY + "," + RANDOM_BIG_BIN,
            "pilarBigEndian.ply,pilarBigEndian.bin",
            "booksBinary.ply,booksBinary.bin"})
    void next_whenConvertedFromPly_returnsSameChunksAsPlyLoader(final String inputFile, final String binFile)
            throws Exception {
        final var filePly = new File(INPUT_FOLDER, inputFile);
        final var fileBin = tempDir.resolve(binFile).toFile();
        convertToBin(filePly, fileBin, MeshFormat.MESH_FORMAT_PLY);
        final var listener = createObservingListener();

        try (final var loaderBin = new LoaderBinary(fileBin);
             final var loaderPly = new LoaderPLY(filePly)) {
            loaderBin.setListener(listener);

            final var binIt = loaderBin.load();
            final var plyIt = loaderPly.load();

            while (binIt.hasNext() && plyIt.hasNext()) {
                checkChunkEqualness(binIt.next(), plyIt.next());
            }

            assertTrue(isEndValid());
            assertTrue(isLockedValid());
            assertTrue(isProgressValid());
            assertTrue(isStartValid());
            assertFalse(binIt.hasNext(), "Wrong number of chunks for binary loader");
            assertFalse(plyIt.hasNext(), "Wrong number of chunks for ply loader");
        }
    }

    /**
     * Checks that a binary file generated from an OBJ file with normals contains the same chunks as the OBJ file.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenConvertedFromObjWithNormals_returnsSameChunksAsObjLoader() throws Exception {
        final var fileObj = new File(INPUT_FOLDER, "pitcher.obj");
        final var fileBin = tempDir.resolve("pitcherObj.bin").toFile();
        convertToBin(fileObj, fileBin, MeshFormat.MESH_FORMAT_OBJ);
        final var listener = createObservingListener();

        try (final var loaderBin = new LoaderBinary(fileBin);
             final var loaderObj = new LoaderOBJ(fileObj)) {
            loaderBin.setListener(listener);
            loaderObj.setListener(createObjListener());

            final var binIt = loaderBin.load();
            final var objIt = loaderObj.load();

            while (binIt.hasNext() && objIt.hasNext()) {
                checkChunkEqualness(binIt.next(), objIt.next());
            }

            assertTrue(isEndValid());
            assertTrue(isLockedValid());
            assertTrue(isProgressValid());
            assertTrue(isStartValid());
            assertFalse(binIt.hasNext(), "Wrong number of chunks for binary loader");
            assertFalse(objIt.hasNext(), "Wrong number of chunks for obj loader");
        }
    }

    /**
     * Checks that a binary file generated from an OBJ file with textures contains the same chunks and textures as the
     * chunks that were written when converting the OBJ file.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenConvertedFromObjWithTextures_returnsSameChunksAndTextures() throws Exception {
        // obj loader might return different results after consecutive executions in this file, mostly because of the
        // triangulation algorithm, for that reason the original chunks loaded when doing the conversion to binary are
        // stored
        final var savedChunks = new ArrayList<DataChunk>();
        final var fileObj = new File(INPUT_FOLDER, "potro.obj");
        final var fileBin = tempDir.resolve("potroObj.bin").toFile();
        convertToBin(fileObj, fileBin, MeshFormat.MESH_FORMAT_OBJ, savedChunks);
        final var listener = createObservingListener();
        stubTextureStorage(listener);
        doReturn(true).when(listener).onTextureDataAvailable(any(), any(File.class), anyInt(),
                anyInt(), anyInt());

        try (final var loaderBin = new LoaderBinary(fileBin);
             final var loaderObj = new LoaderOBJ(fileObj)) {
            loaderBin.setListener(listener);
            loaderObj.setListener(createObjListener());

            final var binIt = loaderBin.load();
            final var objIt = loaderObj.load();

            var counter = 0;
            while (binIt.hasNext() && objIt.hasNext()) {
                final var binChunk = binIt.next();
                objIt.next();
                checkChunkEqualness(binChunk, savedChunks.get(counter));
                counter++;
            }

            assertTrue(isEndValid());
            assertTrue(isLockedValid());
            assertTrue(isProgressValid());
            assertTrue(isStartValid());
            assertFalse(binIt.hasNext(), "Wrong number of chunks for binary loader");
            assertFalse(objIt.hasNext(), "Wrong number of chunks for obj loader");
        }

        // compare texture files between the original obj file and the converted binary file
        assertFalse(binTextures.isEmpty());
        assertEquals(objTextures.keySet(), binTextures.keySet());
        for (final var key : binTextures.keySet()) {
            assertEquals(-1L, Files.mismatch(objTextures.get(key).toPath(), binTextures.get(key).toPath()));
        }
    }

    /**
     * Checks that a chunk containing every kind of data is loaded correctly.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenChunkContainsAllData_returnsAllData() throws Exception {
        final var f = writeFile(fullPayload(false));

        final var listener = createObservingListener();

        try (var loader = new LoaderBinary(f)) {
            loader.setListener(listener);
            final var it = loader.load();
            assertTrue(it.hasNext());
            final var chunk = it.next();
            assertFalse(it.hasNext());
            assertThrows(NotAvailableException.class, it::next);

            assertNull(chunk.getMaterial());
            assertArrayEquals(new float[]{1.0f, 2.0f, 3.0f}, chunk.getVerticesCoordinatesData());
            assertArrayEquals(new short[]{255, 128, 0}, chunk.getColorData());
            assertEquals(COLOR_COMPONENTS, chunk.getColorComponents());
            assertArrayEquals(new int[]{1, 258}, chunk.getIndicesData());
            assertArrayEquals(new float[]{0.5f, 0.25f}, chunk.getTextureCoordinatesData());
            assertArrayEquals(new float[]{0.0f, 1.0f, 0.0f}, chunk.getNormalsData());
            assertEquals(BBOX_MIN_X, chunk.getMinX());
            assertEquals(BBOX_MIN_Y, chunk.getMinY());
            assertEquals(BBOX_MIN_Z, chunk.getMinZ());
            assertEquals(BBOX_MAX_X, chunk.getMaxX());
            assertEquals(BBOX_MAX_Y, chunk.getMaxY());
            assertEquals(BBOX_MAX_Z, chunk.getMaxZ());
            assertTrue(isEndValid());
            assertTrue(isStartValid());
            assertTrue(isProgressValid());
            assertTrue(isLockedValid());
        }
    }

    /**
     * Checks that a chunk containing a material with every property is loaded correctly.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenChunkContainsFullMaterial_returnsMaterial() throws Exception {
        final var f = writeFile(fullPayload(true));

        try (var loader = new LoaderBinary(f)) {
            final var chunk = loader.load().next();
            final var material = chunk.getMaterial();
            assertNotNull(material);
            assertEquals(MATERIAL_ID, material.getId());
            assertEquals(AMBIENT_RED, material.getAmbientRedColor());
            assertEquals(AMBIENT_GREEN, material.getAmbientGreenColor());
            assertEquals(AMBIENT_BLUE, material.getAmbientBlueColor());
            assertEquals(DIFFUSE_RED, material.getDiffuseRedColor());
            assertEquals(DIFFUSE_GREEN, material.getDiffuseGreenColor());
            assertEquals(DIFFUSE_BLUE, material.getDiffuseBlueColor());
            assertEquals(SPECULAR_RED, material.getSpecularRedColor());
            assertEquals(SPECULAR_GREEN, material.getSpecularGreenColor());
            assertEquals(SPECULAR_BLUE, material.getSpecularBlueColor());
            assertEquals(SPECULAR_COEFFICIENT, material.getSpecularCoefficient());
            assertEquals(AMBIENT_MAP_ID, material.getAmbientTextureMap().getId());
            assertEquals(DIFFUSE_MAP_ID, material.getDiffuseTextureMap().getId());
            assertEquals(SPECULAR_MAP_ID, material.getSpecularTextureMap().getId());
            assertEquals(ALPHA_MAP_ID, material.getAlphaTextureMap().getId());
            assertEquals(BUMP_MAP_ID, material.getBumpTextureMap().getId());
            assertEquals(BUMP_MAP_WIDTH, material.getBumpTextureMap().getWidth());
            assertEquals(BUMP_MAP_HEIGHT, material.getBumpTextureMap().getHeight());
            assertEquals(TRANSPARENCY, material.getTransparency());
            assertEquals(Illumination.HIGHLIGHT_ON, material.getIllumination());
            assertEquals(BBOX_MAX_X, chunk.getMaxX());
        }
    }

    /**
     * Checks that a material with no optional properties is loaded.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenMaterialHasNoOptionalData_returnsMaterialWithOnlyId() throws Exception {
        final var f = writeFile(bytes(true, EMPTY_MATERIAL_ID, false, false, false, false, false, false, false, false,
                false, false, false, 0, 0, 0, 0, 0, bbox()));

        try (var loader = new LoaderBinary(f)) {
            final var chunk = loader.load().next();
            assertEquals(EMPTY_MATERIAL_ID, chunk.getMaterial().getId());
            assertNull(chunk.getVerticesCoordinatesData());
            assertNull(chunk.getColorData());
            assertNull(chunk.getIndicesData());
            assertNull(chunk.getTextureCoordinatesData());
            assertNull(chunk.getNormalsData());
        }
    }

    /**
     * Checks that several chunks are returned sequentially.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenSeveralChunks_returnsEachChunk() throws Exception {
        final var onlyBox = bytes(false, 0, 0, 0, 0, 0, bbox());
        final var f = writeFile(onlyBox, fullPayload(false), onlyBox);

        try (var loader = new LoaderBinary(f)) {
            final var it = loader.load();
            var count = 0;
            while (it.hasNext()) {
                it.next();
                count++;
            }
            assertEquals(CHUNK_COUNT, count);
            assertFalse(loader.isLocked());
        }
    }

    /**
     * Checks that a file with an unsupported version is not valid and cannot be loaded.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void load_whenVersionIsNotSupported_throwsLoaderException() throws Exception {
        final var f = tempDir.resolve("version.bin").toFile();
        Files.write(f.toPath(), bytes((byte) 1, false));

        try (var loader = new LoaderBinary(f)) {
            assertFalse(loader.isValidFile());
            assertThrows(LoaderException.class, loader::load);
            assertFalse(loader.isLocked());
        }
    }

    /**
     * Checks that a file without chunks has nothing to iterate.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void hasNext_whenNoChunks_returnsFalse() throws Exception {
        final var f = tempDir.resolve("nochunks.bin").toFile();
        Files.write(f.toPath(), bytes(SUPPORTED_VERSION, false));

        try (var loader = new LoaderBinary(f)) {
            final var it = loader.load();
            assertFalse(it.hasNext());
            assertThrows(NotAvailableException.class, it::next);
        }
    }

    /**
     * Checks that textures are skipped when the listener is not a binary listener.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void load_whenTextureAndNoListener_skipsTexture() throws Exception {
        final var f = writeFileWithTexture(new byte[]{1, 2, 3, 4, 5}, bytes(false, 0, 0, 0, 0, 0, bbox()));

        try (var loader = new LoaderBinary(f)) {
            final var it = loader.load();
            assertTrue(it.hasNext());
            assertEquals(BBOX_MAX_X, it.next().getMaxX());
        }
    }

    /**
     * Checks that textures are stored in the file provided by the listener.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void load_whenTextureAndListenerProvidesFile_storesTextureData() throws Exception {
        final var data = new byte[BUFFER_SIZE * 2 + 17];
        for (var i = 0; i < data.length; i++) {
            data[i] = (byte) i;
        }
        final var f = writeFileWithTexture(data, bytes(false, 0, 0, 0, 0, 0, bbox()));
        final var listener = mock(LoaderListenerBinary.class);
        stubTextureStorage(listener);
        doReturn(true).when(listener).onTextureDataAvailable(any(), any(File.class), anyInt(), anyInt(), anyInt());

        try (var loader = new LoaderBinary(f)) {
            loader.setListener(listener);
            final var it = loader.load();
            it.next();
            final var texFile = binTextures.get(TEXTURE_ID);
            assertNotNull(texFile);
            assertArrayEquals(data, Files.readAllBytes(texFile.toPath()));
        }
    }

    /**
     * Checks that texture data is skipped when the listener does not provide a file.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void load_whenTextureAndListenerProvidesNoFile_skipsTexture() throws Exception {
        final var f = writeFileWithTexture(new byte[]{1, 2, 3}, bytes(false, 0, 0, 0, 0, 0, bbox()));
        final var listener = mock(LoaderListenerBinary.class);

        try (var loader = new LoaderBinary(f)) {
            loader.setListener(listener);
            final var it = loader.load();
            assertEquals(BBOX_MAX_X, it.next().getMaxX());
            assertTrue(binTextures.isEmpty());
            verify(listener).onTextureReceived(any(), eq(TEXTURE_ID), anyInt(), anyInt());
            verify(listener, never()).onTextureDataAvailable(any(), any(), anyInt(), anyInt(), anyInt());
        }
    }

    /**
     * Checks that an invalid texture reported by the listener makes loading fail.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void load_whenTextureIsRejectedByListener_throwsLoaderException() throws Exception {
        final var f = writeFileWithTexture(new byte[]{1, 2, 3}, bytes(false, 0, 0, 0, 0, 0, bbox()));
        final var listener = mock(LoaderListenerBinary.class);
        stubTextureStorage(listener);

        try (var loader = new LoaderBinary(f)) {
            loader.setListener(listener);
            assertThrows(LoaderException.class, loader::load);
        }
    }

    /**
     * Checks that a texture longer than the file makes loading fail.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void load_whenTextureLengthExceedsFile_throwsLoaderException() throws Exception {
        final var f = tempDir.resolve("textrunc.bin").toFile();
        Files.write(f.toPath(), bytes(SUPPORTED_VERSION, true, TEXTURE_ID, TEXTURE_SIZE, TEXTURE_SIZE,
                HUGE_TEXTURE_LENGTH, new byte[]{1, 2}));

        try (var loader = new LoaderBinary(f)) {
            assertThrows(LoaderException.class, loader::load);
        }
    }

    /**
     * Checks that a negative chunk size is detected.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenChunkSizeIsNegative_throwsLoaderException() throws Exception {
        final var f = tempDir.resolve("negchunk.bin").toFile();
        Files.write(f.toPath(), bytes(SUPPORTED_VERSION, false, NEGATIVE_CHUNK_SIZE, new byte[FILLER_LENGTH]));

        try (var loader = new LoaderBinary(f)) {
            final var it = loader.load();
            assertThrows(LoaderException.class, it::next);
        }
    }

    /**
     * Checks that a chunk size beyond the end of file is detected.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenChunkSizeExceedsFile_throwsLoaderException() throws Exception {
        final var f = tempDir.resolve("bigchunk.bin").toFile();
        Files.write(f.toPath(), bytes(SUPPORTED_VERSION, false, HUGE_CHUNK_SIZE, new byte[FILLER_LENGTH]));

        try (var loader = new LoaderBinary(f)) {
            final var it = loader.load();
            assertThrows(LoaderException.class, it::next);
        }
    }

    /**
     * Checks that corrupted chunk contents are reported as loader exceptions.
     *
     * @param payload corrupted chunk payload.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("corruptedPayloads")
    void next_whenChunkContentIsCorrupted_throwsLoaderException(final byte[] payload) throws Exception {
        final var f = writeFile(payload);

        try (var loader = new LoaderBinary(f)) {
            final var it = loader.load();
            assertThrows(LoaderException.class, it::next);
        }
    }

    /**
     * Checks that texture lengths that are negative or overflow when added to the position are rejected.
     *
     * @param length crafted texture length.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @ValueSource(longs = {Long.MAX_VALUE, Long.MAX_VALUE - 1, Long.MIN_VALUE, -1L, Integer.MAX_VALUE})
    void load_whenTextureLengthIsHostile_throwsLoaderException(final long length) throws Exception {
        final var f = tempDir.resolve("hostiletex" + length + ".bin").toFile();
        Files.write(f.toPath(), bytes(SUPPORTED_VERSION, true, TEXTURE_ID, TEXTURE_SIZE, TEXTURE_SIZE,
                length, new byte[]{1, 2}));

        try (var loader = new LoaderBinary(f)) {
            assertThrows(LoaderException.class, loader::load);
        }
    }

    /**
     * Checks that chunk sizes near the integer limit are rejected without allocating memory.
     *
     * @param size crafted chunk size.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @ValueSource(ints = {Integer.MAX_VALUE, Integer.MAX_VALUE - 1, Integer.MAX_VALUE - 3, Integer.MIN_VALUE})
    void next_whenChunkSizeIsNearIntegerLimit_throwsLoaderException(final int size) throws Exception {
        final var f = tempDir.resolve("hugechunk" + size + ".bin").toFile();
        Files.write(f.toPath(), bytes(SUPPORTED_VERSION, false, size, new byte[FILLER_LENGTH]));

        try (var loader = new LoaderBinary(f)) {
            final var it = loader.load();
            assertThrows(LoaderException.class, it::next);
        }
    }

    /**
     * Checks that data sizes near the integer limit declared inside a chunk are rejected without allocating memory.
     *
     * @param payload crafted chunk payload.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("hostileSizePayloads")
    void next_whenDataSizeIsNearIntegerLimit_throwsLoaderException(final byte[] payload) throws Exception {
        final var f = writeFile(payload);

        try (var loader = new LoaderBinary(f)) {
            final var it = loader.load();
            assertThrows(LoaderException.class, it::next);
        }
    }

    /**
     * Checks that a chunk is rejected when reading it from a file with no body after the size.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenChunkDeclaresDataButFileEnds_throwsLoaderException() throws Exception {
        final var f = tempDir.resolve("endsearly.bin").toFile();
        Files.write(f.toPath(), bytes(SUPPORTED_VERSION, false, 0));

        try (var loader = new LoaderBinary(f)) {
            final var it = loader.load();
            assertThrows(LoaderException.class, it::next);
        }
    }

    /**
     * Checks that files truncated while reading textures are reported as loader exceptions.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void load_whenFileEndsInsideTextureHeader_throwsLoaderException() throws Exception {
        final var f = tempDir.resolve("textheader.bin").toFile();
        Files.write(f.toPath(), bytes(SUPPORTED_VERSION, true, TEXTURE_ID));

        try (var loader = new LoaderBinary(f)) {
            assertThrows(LoaderException.class, loader::load);
        }

        final var f2 = tempDir.resolve("notextflag.bin").toFile();
        Files.write(f2.toPath(), bytes(SUPPORTED_VERSION));

        try (var loader = new LoaderBinary(f2)) {
            assertThrows(LoaderException.class, loader::load);
        }
    }

    /**
     * Checks that the loader is unlocked when a texture declares more bytes
     * than the file contains, so that it can be reused.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void load_whenTextureLengthExceedsFile_throwsLoaderExceptionAndUnlocks() throws Exception {
        final var f = tempDir.resolve("bigtexture.bin").toFile();
        Files.write(f.toPath(), bytes(SUPPORTED_VERSION, true, TEXTURE_ID, TEXTURE_SIZE, TEXTURE_SIZE,
                HUGE_TEXTURE_LENGTH, new byte[TEXTURE_SIZE]));

        try (var loader = new LoaderBinary(f)) {
            assertThrows(LoaderException.class, loader::load);
            assertFalse(loader.isLocked());

            // loader can be reused after the failure
            assertThrows(LoaderException.class, loader::load);
            assertFalse(loader.isLocked());
        }
    }

    /**
     * Checks that the loader is unlocked when a chunk cannot be read while
     * iterating, so that it can be reused.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenChunkIsCorrupted_throwsLoaderExceptionAndUnlocks() throws Exception {
        final var f = tempDir.resolve("corruptedchunk.bin").toFile();
        Files.write(f.toPath(), bytes(SUPPORTED_VERSION, false, 0));

        try (var loader = new LoaderBinary(f)) {
            final var it = loader.load();
            assertTrue(loader.isLocked());
            assertThrows(LoaderException.class, it::next);
            assertFalse(loader.isLocked());
        }
    }

    /**
     * Converts the random big PLY file into a binary file and checks that it has been created.
     *
     * @return generated binary file.
     * @throws Exception if any unexpected error occurs.
     */
    private File convertRandomBigToBin() throws Exception {
        final var inputFile = new File(INPUT_FOLDER, RANDOM_BIG_PLY);
        final var outputFile = tempDir.resolve(RANDOM_BIG_BIN).toFile();
        convertToBin(inputFile, outputFile, MeshFormat.MESH_FORMAT_PLY);

        assertTrue(outputFile.exists());
        assertTrue(outputFile.isFile());
        return outputFile;
    }

    /**
     * Converts a mesh file into a binary file.
     *
     * @param inputFile   file to be converted.
     * @param outputFile  file where binary data is written.
     * @param inputFormat format of the input file.
     * @throws IOException       if an I/O error occurs.
     * @throws LockedException   if the loader is locked.
     * @throws LoaderException   if the input file cannot be loaded.
     * @throws NotReadyException if the loader is not ready.
     */
    private void convertToBin(
            final File inputFile, final File outputFile, final MeshFormat inputFormat) throws IOException,
            LockedException, LoaderException, NotReadyException {
        convertToBin(inputFile, outputFile, inputFormat, new ArrayList<>());
    }

    /**
     * Converts a mesh file into a binary file, keeping the chunks that have been written.
     *
     * @param inputFile   file to be converted.
     * @param outputFile  file where binary data is written.
     * @param inputFormat format of the input file.
     * @param savedChunks list where written chunks are added.
     * @throws IOException       if an I/O error occurs.
     * @throws LockedException   if the loader is locked.
     * @throws LoaderException   if the input file cannot be loaded.
     * @throws NotReadyException if the loader is not ready.
     */
    private void convertToBin(
            final File inputFile, final File outputFile, final MeshFormat inputFormat,
            final List<DataChunk> savedChunks) throws IOException, LockedException, LoaderException,
            NotReadyException {

        final Loader loader = switch (inputFormat) {
            case MESH_FORMAT_PLY -> new LoaderPLY(inputFile);
            case MESH_FORMAT_STL -> new LoaderSTL(inputFile);
            case MESH_FORMAT_OBJ -> new LoaderOBJ(inputFile);
            default -> throw new IOException();
        };

        try (final var outStream = Files.newOutputStream(outputFile.toPath())) {
            final var writer = new MeshWriterBinary(loader, outStream);
            writer.setListener(createWriterListener(savedChunks));
            writer.write();
        }
    }

    /**
     * Creates a mesh writer listener that provides materials and textures from the input folder.
     *
     * @param savedChunks list where chunks notified by the writer are added.
     * @return mocked listener.
     * @throws IOException if an I/O error occurs.
     */
    private MeshWriterListener createWriterListener(final List<DataChunk> savedChunks) throws IOException {
        final var listener = mock(MeshWriterListener.class);

        doAnswer(invocation -> savedChunks.add(invocation.getArgument(1, DataChunk.class)))
                .when(listener).onChunkAvailable(any(), any());
        when(listener.onMaterialFileRequested(any(), anyString())).thenAnswer(invocation -> {
            final var materialFile = new File(INPUT_FOLDER, invocation.getArgument(1, String.class));
            return materialFile.isFile() ? materialFile : null;
        });
        when(listener.onValidateTexture(any(), any())).thenAnswer(invocation -> {
            final var texture = invocation.getArgument(1, Texture.class);
            final var inputTextureFile = new File(INPUT_FOLDER, new File(texture.getFileName()).getName());
            // images must be in jpg format, otherwise this would be the place to convert them
            texture.setValid(true);
            return inputTextureFile.isFile() ? inputTextureFile : null;
        });
        when(listener.onTextureReceived(any(), anyInt(), anyInt())).thenAnswer(
                invocation -> Files.createTempFile(tempDir, "tex", ".jpg").toFile());
        // textures are already in jpg format, so no conversion is needed
        when(listener.onTextureDataAvailable(any(), any(), anyInt(), anyInt())).thenAnswer(
                invocation -> invocation.getArgument(1, File.class));
        doAnswer(invocation -> Files.deleteIfExists(invocation.getArgument(1, File.class).toPath()))
                .when(listener).onTextureDataProcessed(any(), any(), anyInt(), anyInt());
        return listener;
    }

    /**
     * Creates a binary loader listener that records whether notifications are received correctly and while the
     * loader is locked.
     *
     * @return mocked listener.
     */
    private LoaderListenerBinary createObservingListener() {
        final var listener = mock(LoaderListenerBinary.class);

        doAnswer(invocation -> {
            if (startCounter != 0) {
                startValid = false;
            }
            startCounter++;

            checkLocked(invocation.getArgument(0, LoaderBinary.class));
            return null;
        }).when(listener).onLoadStart(any());
        doAnswer(invocation -> {
            if (endCounter != 0) {
                endValid = false;
            }
            endCounter++;

            checkLocked(invocation.getArgument(0, LoaderBinary.class));
            return null;
        }).when(listener).onLoadEnd(any());
        doAnswer(invocation -> {
            final float progress = invocation.getArgument(1);
            if (progress < 0.0f || progress > MAX_PROGRESS || progress < previousProgress) {
                progressValid = false;
            }
            previousProgress = progress;

            checkLocked(invocation.getArgument(0, LoaderBinary.class));
            return null;
        }).when(listener).onLoadProgressChange(any(), anyFloat());
        return listener;
    }

    /**
     * Creates an OBJ loader listener that loads materials from the input folder and records the textures they
     * declare.
     *
     * @return mocked listener.
     */
    private LoaderListenerOBJ createObjListener() {
        final var listener = mock(LoaderListenerOBJ.class);
        final var materialListener = mock(MaterialLoaderListener.class);

        doAnswer(invocation -> {
            final var texture = invocation.getArgument(1, Texture.class);
            objTextures.put(texture.getId(), new File(INPUT_FOLDER, texture.getFileName()));
            return true;
        }).when(materialListener).onValidateTexture(any(), any());
        when(listener.onMaterialLoaderRequested(any(), anyString())).thenAnswer(invocation -> {
            final var materialFile = new File(INPUT_FOLDER, invocation.getArgument(1, String.class));
            if (!materialFile.isFile()) {
                return null;
            }
            try {
                return new MaterialLoaderOBJ(materialFile, materialListener);
            } catch (final IOException ex) {
                // if file does not exist
                return null;
            }
        });
        return listener;
    }

    /**
     * Makes a binary loader listener store received textures in temporary files, which are recorded in
     * {@link #binTextures}.
     *
     * @param listener listener to be stubbed.
     */
    private void stubTextureStorage(final LoaderListenerBinary listener) {
        when(listener.onTextureReceived(any(), anyInt(), anyInt(), anyInt())).thenAnswer(invocation -> {
            final var textureId = invocation.getArgument(1, Integer.class);
            final var file = Files.createTempFile(tempDir, "id" + textureId + "-", ".jpg").toFile();
            binTextures.put(textureId, file);
            return file;
        });
    }

    /**
     * Checks that a loader is locked and rejects changes while it is notifying its listener.
     *
     * @param loader loader to be checked.
     */
    private void checkLocked(final LoaderBinary loader) {
        if (!loader.isLocked()) {
            lockedValid = false;
        }

        assertThrows(LockedException.class, () -> loader.setListener(null));
        assertThrows(LockedException.class, loader::load);
    }

    /**
     * Checks that two chunks contain the same data.
     *
     * @param chunk      chunk to be checked.
     * @param otherChunk expected chunk.
     */
    private static void checkChunkEqualness(final DataChunk chunk, final DataChunk otherChunk) {
        assertEquals(chunk.getVerticesCoordinatesData() == null, otherChunk.getVerticesCoordinatesData() == null);
        if (chunk.getVerticesCoordinatesData() != null) {
            // vertices coordinates available
            assertArrayEquals(chunk.getVerticesCoordinatesData(), otherChunk.getVerticesCoordinatesData(), 0.0f);
        }

        assertEquals(chunk.getColorData() == null, otherChunk.getColorData() == null);
        if (chunk.getColorData() != null) {
            // color available
            assertArrayEquals(chunk.getColorData(), otherChunk.getColorData());
            assertEquals(chunk.getColorComponents(), otherChunk.getColorComponents());
        }

        assertEquals(chunk.getIndicesData() == null, otherChunk.getIndicesData() == null);
        if (chunk.getIndicesData() != null) {
            // indices available
            assertArrayEquals(chunk.getIndicesData(), otherChunk.getIndicesData());
        }

        assertEquals(chunk.getNormalsData() == null, otherChunk.getNormalsData() == null);
        if (chunk.getNormalsData() != null) {
            // normals available
            assertArrayEquals(chunk.getNormalsData(), otherChunk.getNormalsData(), 0.0f);
        }

        assertEquals(chunk.getTextureCoordinatesData() == null, otherChunk.getTextureCoordinatesData() == null);
        if (chunk.getTextureCoordinatesData() != null) {
            // texture coordinates available
            assertArrayEquals(chunk.getTextureCoordinatesData(), otherChunk.getTextureCoordinatesData(), 0.0f);
        }

        // check chunk boundaries
        assertEquals(chunk.getMinX(), otherChunk.getMinX(), 0.0);
        assertEquals(chunk.getMinY(), otherChunk.getMinY(), 0.0);
        assertEquals(chunk.getMinZ(), otherChunk.getMinZ(), 0.0);
        assertEquals(chunk.getMaxX(), otherChunk.getMaxX(), 0.0);
        assertEquals(chunk.getMaxY(), otherChunk.getMaxY(), 0.0);
        assertEquals(chunk.getMaxZ(), otherChunk.getMaxZ(), 0.0);
    }

    /**
     * Indicates whether all start notifications were valid.
     *
     * @return true if valid.
     */
    private boolean isStartValid() {
        return startValid;
    }

    /**
     * Indicates whether all end notifications were valid.
     *
     * @return true if valid.
     */
    private boolean isEndValid() {
        return endValid;
    }

    /**
     * Indicates whether all progress notifications were valid.
     *
     * @return true if valid.
     */
    private boolean isProgressValid() {
        return progressValid;
    }

    /**
     * Indicates whether the loader was locked in all notifications.
     *
     * @return true if locked.
     */
    private boolean isLockedValid() {
        return lockedValid;
    }

    /**
     * Gets payloads declaring huge data sizes.
     *
     * @return stream of payloads.
     */
    private static Stream<byte[]> hostileSizePayloads() {
        final var max = Integer.MAX_VALUE;
        final var maxMultipleOf4 = Integer.MAX_VALUE - 3;
        final var maxMultipleOf2 = Integer.MAX_VALUE - 1;
        return Stream.of(
                // coords
                bytes(false, max, new byte[FILLER_LENGTH]),
                bytes(false, maxMultipleOf4, new byte[FILLER_LENGTH]),
                bytes(false, Integer.MIN_VALUE),
                // colors
                bytes(false, 0, max, new byte[FILLER_LENGTH]),
                bytes(false, 0, Integer.MIN_VALUE),
                // indices
                bytes(false, 0, 0, max, new byte[FILLER_LENGTH]),
                bytes(false, 0, 0, maxMultipleOf2, new byte[FILLER_LENGTH]),
                // texture coords
                bytes(false, 0, 0, 0, max, new byte[FILLER_LENGTH]),
                bytes(false, 0, 0, 0, maxMultipleOf4, new byte[FILLER_LENGTH]),
                // normals
                bytes(false, 0, 0, 0, 0, max, new byte[FILLER_LENGTH]),
                bytes(false, 0, 0, 0, 0, maxMultipleOf4, new byte[FILLER_LENGTH]));
    }

    /**
     * Gets corrupted chunk payloads.
     *
     * @return stream of payloads.
     */
    private static Stream<byte[]> corruptedPayloads() {
        return Stream.of(
                // coords: negative, not multiple of float size, exceeding chunk
                bytes(false, NEGATIVE_FLOAT_SIZE),
                bytes(false, ODD_SIZE, new byte[ODD_SIZE]),
                bytes(false, EXCEEDING_FLOAT_SIZE, new byte[FILLER_LENGTH]),
                // colors: negative, exceeding chunk
                bytes(false, 0, -1),
                bytes(false, 0, EXCEEDING_SIZE, new byte[FILLER_LENGTH]),
                // indices: negative, odd, exceeding chunk
                bytes(false, 0, 0, NEGATIVE_INDICES_SIZE),
                bytes(false, 0, 0, ODD_SIZE, new byte[ODD_SIZE]),
                bytes(false, 0, 0, EXCEEDING_SIZE, new byte[FILLER_LENGTH]),
                // texture coords: negative, odd, exceeding chunk
                bytes(false, 0, 0, 0, NEGATIVE_FLOAT_SIZE),
                bytes(false, 0, 0, 0, ODD_SIZE, new byte[ODD_SIZE]),
                bytes(false, 0, 0, 0, EXCEEDING_FLOAT_SIZE, new byte[FILLER_LENGTH]),
                // normals: negative, odd, exceeding chunk
                bytes(false, 0, 0, 0, 0, NEGATIVE_FLOAT_SIZE),
                bytes(false, 0, 0, 0, 0, ODD_SIZE, new byte[ODD_SIZE]),
                bytes(false, 0, 0, 0, 0, EXCEEDING_FLOAT_SIZE, new byte[FILLER_LENGTH]),
                // bounding box does not fit in chunk
                bytes(false, 0, 0, 0, 0, 0, 1.0f, 2.0f));
    }

    /**
     * Builds a payload with every kind of data.
     *
     * @param withMaterial true to include a full material.
     * @return chunk payload.
     */
    private static byte[] fullPayload(final boolean withMaterial) {
        final var material = withMaterial
                ? bytes(true, MATERIAL_ID,
                true, (byte) AMBIENT_RED, (byte) AMBIENT_GREEN, (byte) AMBIENT_BLUE,
                true, (byte) DIFFUSE_RED, (byte) DIFFUSE_GREEN, (byte) DIFFUSE_BLUE,
                true, (byte) SPECULAR_RED, (byte) SPECULAR_GREEN, (byte) SPECULAR_BLUE,
                true, SPECULAR_COEFFICIENT,
                true, AMBIENT_MAP_ID, 1, 2,
                true, DIFFUSE_MAP_ID, MAP_WIDTH, MAP_HEIGHT,
                true, SPECULAR_MAP_ID, MAP_WIDTH, MAP_HEIGHT,
                true, ALPHA_MAP_ID, MAP_WIDTH, MAP_HEIGHT,
                true, BUMP_MAP_ID, BUMP_MAP_WIDTH, BUMP_MAP_HEIGHT,
                true, (byte) TRANSPARENCY,
                true, 2)
                : bytes(false);
        return bytes(material,
                COORDS_BYTES, 1.0f, 2.0f, COORD_Z,
                COLOR_COMPONENTS, (byte) COLOR_RED, (byte) COLOR_GREEN, (byte) 0, COLOR_COMPONENTS,
                INDICES_BYTES, (short) 1, (short) SECOND_INDEX,
                TEXTURE_COORDS_BYTES, TEXTURE_COORD_U, TEXTURE_COORD_V,
                NORMALS_BYTES, 0.0f, 1.0f, 0.0f,
                bbox());
    }

    /**
     * Gets bounding box bytes.
     *
     * @return bounding box bytes.
     */
    private static byte[] bbox() {
        return bytes(BBOX_MIN_X, BBOX_MIN_Y, BBOX_MIN_Z, BBOX_MAX_X, BBOX_MAX_Y, BBOX_MAX_Z);
    }

    /**
     * Writes a file with no textures and the provided chunk payloads.
     *
     * @param payloads chunk payloads.
     * @return written file.
     * @throws IOException if an I/O error occurs.
     */
    private File writeFile(final byte[]... payloads) throws IOException {
        final var f = Files.createTempFile(tempDir, "chunks", ".bin").toFile();
        final var content = new ByteArrayOutputStream();
        content.write(bytes(SUPPORTED_VERSION, false));
        for (final var payload : payloads) {
            content.write(bytes(payload.length, payload));
        }
        Files.write(f.toPath(), content.toByteArray());
        return f;
    }

    /**
     * Writes a file with a single texture followed by the provided chunk payload.
     *
     * @param texture texture data.
     * @param payload chunk payload.
     * @return written file.
     * @throws IOException if an I/O error occurs.
     */
    private File writeFileWithTexture(final byte[] texture, final byte[] payload) throws IOException {
        final var f = Files.createTempFile(tempDir, "texture", ".bin").toFile();
        Files.write(f.toPath(), bytes(SUPPORTED_VERSION, true, TEXTURE_ID, TEXTURE_SIZE, TEXTURE_SIZE,
                (long) texture.length, texture,
                false, payload.length, payload));
        return f;
    }

    /**
     * Serializes values in big endian order.
     *
     * @param items values (Boolean, Byte, Short, Integer, Long, Float or byte arrays).
     * @return serialized bytes.
     */
    private static byte[] bytes(final Object... items) {
        try {
            final var out = new ByteArrayOutputStream();
            final var data = new DataOutputStream(out);
            for (final var item : items) {
                switch (item) {
                    case Boolean b -> data.writeBoolean(b);
                    case Byte b -> data.writeByte(b);
                    case Short s -> data.writeShort(s);
                    case Integer i -> data.writeInt(i);
                    case Long l -> data.writeLong(l);
                    case Float fl -> data.writeFloat(fl);
                    case byte[] arr -> data.write(arr);
                    default -> throw new IllegalArgumentException();
                }
            }
            data.flush();
            return out.toByteArray();
        } catch (final IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
