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

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyFloat;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * Tests for {@link SPLATLoader}.
 */
class SPLATLoaderTest {

    /**
     * Name of the sample with 150 splats of the SPZ sample {@code hornedlizard}.
     */
    private static final String SAMPLE = "spz-hornedlizard-150.splat";

    /**
     * Name of the 3DGS PLY with the same splats as the sample.
     */
    private static final String SAMPLE_PLY = "spz-hornedlizard-150.ply";

    /**
     * Number of splats of the sample.
     */
    private static final int SAMPLE_SPLATS = 150;

    /**
     * Tolerance of float comparisons.
     */
    private static final float DELTA = 1e-5f;

    /**
     * Tolerance of the comparison with the values of the 3DGS PLY, which come from other encoders.
     */
    private static final float PLY_DELTA = 1e-3f;

    /**
     * Tolerance of the values quantised to a byte (colours and alpha), compared with the 3DGS PLY.
     */
    private static final float QUANTISATION_DELTA = 0.2f;

    /**
     * Bounds of the sample, in x.
     */
    private static final float SAMPLE_MIN_X = -163.582f;

    /**
     * Bounds of the sample, in x.
     */
    private static final float SAMPLE_MAX_X = 128.640f;

    /**
     * Tolerance of the bounds of the sample, which the reference reader prints with 3 decimals.
     */
    private static final float BOUNDS_DELTA = 1e-3f;

    /**
     * Number of splats of the file of known bytes.
     */
    private static final int SPLATS = 5;

    /**
     * Maximum number of splats in a chunk of the tests that split.
     */
    private static final int CHUNK_SPLATS = 2;

    /**
     * Value of the colour and alpha bytes of the first record.
     */
    private static final int[] FIRST_BYTES = {255, 128, 0, 128};

    /**
     * Rotation bytes of an identity quaternion (255 is the largest value and gives w = 127 / 128).
     */
    private static final int[] IDENTITY = {255, 128, 128, 128};

    /**
     * Number of axes, colour channels and scales.
     */
    private static final int AXES = 3;

    /**
     * Number of components of a quaternion.
     */
    private static final int QUATERNION = 4;

    /**
     * Number of attributes of each chunk: f_dc (3), opacity, scale (3) and rot (4).
     */
    private static final int ATTRIBUTES = 11;

    /**
     * Number of chunks of 2 splats that hold 5.
     */
    private static final int CHUNKS = 3;

    /**
     * Largest value of a byte.
     */
    private static final int MAX_BYTE = 255;

    /**
     * Byte of each component of a quaternion of 4 equal components of 0.5.
     */
    private static final int HALF_QUATERNION_BYTE = 192;

    /**
     * Value of the components of a unit quaternion of 4 equal components.
     */
    private static final float HALF = 0.5f;

    /**
     * Position of the first splat.
     */
    private static final float[] FIRST_POSITION = {1.5f, -2.25f, 3.0f};

    /**
     * Linear scales of every splat.
     */
    private static final float[] SCALES = {0.5f, 1.0f, 2.0f};

    /**
     * Offset of the alpha byte in a record.
     */
    private static final int ALPHA_AT = 27;

    /**
     * Offset of the rotation in a record.
     */
    private static final int ROTATION_AT = 28;

    /**
     * Folder for the files.
     */
    @TempDir
    File folder;

    /**
     * File of the test.
     */
    private File file;

    /**
     * Prepares the file.
     */
    @BeforeEach
    void setUp() {
        file = new File(folder, "test.splat");
    }

    /**
     * Checks the constructors.
     *
     * @throws Exception if something fails.
     */
    @Test
    void constructor_whenArguments_storesThem() throws Exception {
        Files.write(file.toPath(), records(1));
        final var listener = mock(GeometryLoaderListener.class);

        assertFalse(new SPLATLoader().isReady());
        assertEquals(CHUNK_SPLATS, new SPLATLoader(CHUNK_SPLATS).getMaxVerticesInChunk());
        assertTrue(new SPLATLoader(file).isReady());
        assertEquals(CHUNK_SPLATS, new SPLATLoader(file, CHUNK_SPLATS).getMaxVerticesInChunk());
        assertEquals(listener, new SPLATLoader(listener).getListener());
        assertEquals(listener, new SPLATLoader(file, listener).getListener());
        final var all = new SPLATLoader(file, listener, CHUNK_SPLATS);
        assertEquals(listener, all.getListener());
        assertEquals(CHUNK_SPLATS, all.getMaxVerticesInChunk());
        assertEquals(GeometryFormat.SPLAT, all.getGeometryFormat());
    }

    /**
     * Checks that a file of valid records is valid.
     *
     * @param limit limit of the size of files kept in memory.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @ValueSource(ints = {0, 1})
    void isValidFile_whenValidRecords_returnsTrue(final int limit) throws Exception {
        Files.write(file.toPath(), records(SPLATS));
        final var loader = new SPLATLoader(file);
        loader.setFileSizeLimitToKeepInMemory(limit);

        assertTrue(loader.isValidFile());
        assertTrue(loader.isValidFile());
    }

    /**
     * Checks that the committed sample is valid.
     *
     * @throws Exception if something fails.
     */
    @Test
    void isValidFile_whenSample_returnsTrue() throws Exception {
        assertTrue(new SPLATLoader(sample(SAMPLE)).isValidFile());
    }

    /**
     * Checks that a length that is not a multiple of 32 is not valid.
     *
     * @throws Exception if something fails.
     */
    @Test
    void isValidFile_whenLengthIsNotMultipleOf32_returnsFalse() throws Exception {
        final var bytes = records(SPLATS);
        Files.write(file.toPath(), Arrays.copyOf(bytes, bytes.length - 1));

        assertFalse(new SPLATLoader(file).isValidFile());
    }

    /**
     * Checks that an empty file is not valid.
     *
     * @throws Exception if something fails.
     */
    @Test
    void isValidFile_whenEmpty_returnsFalse() throws Exception {
        Files.write(file.toPath(), new byte[0]);

        assertFalse(new SPLATLoader(file).isValidFile());
    }

    /**
     * Checks that a record with a position that is not finite is not valid.
     *
     * @throws Exception if something fails.
     */
    @Test
    void isValidFile_whenPositionIsNotFinite_returnsFalse() throws Exception {
        final var bytes = records(SPLATS);
        ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).putFloat(Float.NaN);
        Files.write(file.toPath(), bytes);

        assertFalse(new SPLATLoader(file).isValidFile());
    }

    /**
     * Checks that a record with a scale that is not positive is not valid.
     *
     * @param scale invalid scale.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @ValueSource(floats = {0.0f, -1.0f, Float.NaN, Float.POSITIVE_INFINITY})
    void isValidFile_whenScaleIsNotPositive_returnsFalse(final float scale) throws Exception {
        final var bytes = records(SPLATS);
        ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).putFloat(Float.BYTES * 4, scale);
        Files.write(file.toPath(), bytes);

        assertFalse(new SPLATLoader(file).isValidFile());
    }

    /**
     * Checks that validating needs a file.
     *
     * @throws Exception if something fails.
     */
    @Test
    void isValidFile_whenNoFile_throwsIOException() throws Exception {
        final var loader = new SPLATLoader();

        assertThrows(IOException.class, loader::isValidFile);
    }

    /**
     * Checks that loading needs a file.
     */
    @Test
    void load_whenNoFile_throwsNotReadyException() {
        final var loader = new SPLATLoader();

        assertThrows(NotReadyException.class, loader::load);
    }

    /**
     * Checks the values read from known bytes, with both readers.
     *
     * @param limit limit of the size of files kept in memory.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @ValueSource(ints = {0, Integer.MAX_VALUE})
    void load_whenKnownBytes_returnsExpectedValues(final int limit) throws Exception {
        Files.write(file.toPath(), records(SPLATS));
        final var loader = new SPLATLoader(file);
        loader.setFileSizeLimitToKeepInMemory(limit);

        final var chunks = loadAll(loader);

        assertEquals(1, chunks.size());
        final var chunk = chunks.get(0);
        assertEquals(PrimitiveType.POINTS, chunk.getPrimitiveType());
        assertEquals(3 * SPLATS, chunk.getVerticesCoordinatesData().length);
        assertArrayEquals(FIRST_POSITION, Arrays.copyOf(
                chunk.getVerticesCoordinatesData(), AXES), DELTA);
        assertEquals(FIRST_POSITION[0], chunk.getMinX(), DELTA);
        assertEquals(FIRST_POSITION[0] + (SPLATS - 1), chunk.getMaxX(), DELTA);
        assertEquals(FIRST_POSITION[1], chunk.getMinY(), DELTA);
        assertEquals(FIRST_POSITION[2], chunk.getMinZ(), DELTA);
        assertEquals(AXES, chunk.getColorComponents());
        assertArrayEquals(new short[]{255, 128, 0}, Arrays.copyOf(chunk.getColorData(), AXES));

        assertEquals((1.0f - 0.5f) / (float) GaussianSplats.C0, value(chunk, "f_dc_0", 0), DELTA);
        assertEquals(-0.5f / (float) GaussianSplats.C0, value(chunk, "f_dc_2", 0), DELTA);
        assertEquals((float) Math.log(128.0 / 255.0 / (1.0 - 128.0 / 255.0)), value(chunk, "opacity", 0), DELTA);
        assertEquals((float) Math.log(SCALES[0]), value(chunk, "scale_0", 0), DELTA);
        assertEquals(0.0f, value(chunk, "scale_1", 0), DELTA);
        assertEquals((float) Math.log(SCALES[2]), value(chunk, "scale_2", 0), DELTA);
        assertEquals(1.0f, value(chunk, "rot_0", 0), DELTA);
        assertEquals(0.0f, value(chunk, "rot_1", 0), DELTA);
        assertEquals(0.0f, value(chunk, "rot_2", 0), DELTA);
        assertEquals(0.0f, value(chunk, "rot_3", 0), DELTA);
        assertEquals(ATTRIBUTES, chunk.getVertexAttributes().size());
        assertNull(chunk.getVertexAttribute("f_rest_0"));
        for (final var attribute : chunk.getVertexAttributes()) {
            assertEquals(1, attribute.getComponents());
            assertEquals(SPLATS, attribute.getValues().length);
        }
    }

    /**
     * Checks that alpha bytes of 0 and 255 give a finite logit.
     *
     * @throws Exception if something fails.
     */
    @Test
    void load_whenExtremeAlpha_returnsFiniteOpacity() throws Exception {
        final var bytes = records(CHUNK_SPLATS);
        bytes[ALPHA_AT] = 0;
        bytes[SPLATLoader.RECORD_BYTES + ALPHA_AT] = (byte) MAX_BYTE;
        Files.write(file.toPath(), bytes);

        final var chunk = loadAll(new SPLATLoader(file)).get(0);

        assertEquals(GaussianSplats.alphaToLogit(0), value(chunk, "opacity", 0), DELTA);
        assertEquals(GaussianSplats.alphaToLogit(MAX_BYTE), value(chunk, "opacity", 1), DELTA);
        assertTrue(Float.isFinite(value(chunk, "opacity", 0)));
    }

    /**
     * Checks that rotations are normalised.
     *
     * @throws Exception if something fails.
     */
    @Test
    void load_whenRotationIsNotNormalised_returnsUnitQuaternion() throws Exception {
        final var bytes = records(1);
        for (var i = 0; i < QUATERNION; i++) {
            bytes[ROTATION_AT + i] = (byte) HALF_QUATERNION_BYTE;
        }
        Files.write(file.toPath(), bytes);

        final var chunk = loadAll(new SPLATLoader(file)).get(0);

        for (var i = 0; i < QUATERNION; i++) {
            assertEquals(HALF, value(chunk, "rot_" + i, 0), DELTA);
        }
    }

    /**
     * Checks that splats are split in chunks of the maximum size.
     *
     * @throws Exception if something fails.
     */
    @Test
    void load_whenMoreSplatsThanChunk_returnsSeveralChunks() throws Exception {
        Files.write(file.toPath(), records(SPLATS));
        final var listener = mock(GeometryLoaderListener.class);
        final var loader = new SPLATLoader(file, listener, CHUNK_SPLATS);

        final var chunks = loadAll(loader);

        assertEquals(CHUNKS, chunks.size());
        assertEquals(CHUNK_SPLATS, chunks.get(0).getVerticesCoordinatesData().length / 3);
        assertEquals(1, chunks.get(2).getVerticesCoordinatesData().length / 3);
        assertEquals(1.5f + 2, chunks.get(1).getMinX(), DELTA);
        verify(listener).onLoadStart(loader);
        verify(listener).onLoadEnd(loader);
        verify(listener, atLeastOnce()).onLoadProgressChange(any(), anyFloat());
        assertFalse(loader.isLocked());
    }

    /**
     * Checks that a file without splats gives no chunk and finishes.
     *
     * @throws Exception if something fails.
     */
    @Test
    void load_whenEmptyFile_returnsNoChunks() throws Exception {
        Files.write(file.toPath(), new byte[0]);
        final var listener = mock(GeometryLoaderListener.class);
        final var loader = new SPLATLoader(file, listener);

        final var iterator = loader.load();

        assertFalse(iterator.hasNext());
        assertThrows(NotAvailableException.class, iterator::next);
        verify(listener).onLoadEnd(loader);
    }

    /**
     * Checks that a length that is not a multiple of 32 is a loader exception and the loader is unlocked.
     *
     * @throws Exception if something fails.
     */
    @Test
    void load_whenLengthIsNotMultipleOf32_throwsLoaderException() throws Exception {
        final var bytes = records(SPLATS);
        Files.write(file.toPath(), Arrays.copyOf(bytes, bytes.length - 1));
        final var loader = new SPLATLoader(file);

        assertThrows(LoaderException.class, loader::load);
        assertFalse(loader.isLocked());
    }

    /**
     * Checks the sample against the 3DGS PLY of the same splats.
     *
     * @throws Exception if something fails.
     */
    @Test
    void load_whenSample_matchesCountsBoundsAndPly() throws Exception {
        final var chunk = loadAll(new SPLATLoader(sample(SAMPLE))).get(0);
        final var ply = new ArrayList<DataChunk>();
        final var plyIterator = new PLYLoader(sample(SAMPLE_PLY)).load();
        while (plyIterator.hasNext()) {
            ply.add(plyIterator.next());
        }

        assertEquals(SAMPLE_SPLATS, chunk.getVerticesCoordinatesData().length / 3);
        assertEquals(SAMPLE_MIN_X, chunk.getMinX(), BOUNDS_DELTA);
        assertEquals(SAMPLE_MAX_X, chunk.getMaxX(), BOUNDS_DELTA);
        final var reference = ply.get(0);
        assertArrayEquals(reference.getVerticesCoordinatesData(), chunk.getVerticesCoordinatesData(), PLY_DELTA);
        for (final var name : new String[]{"scale_0", "scale_2"}) {
            assertArrayEquals(reference.getVertexAttribute(name).getValues(),
                    chunk.getVertexAttribute(name).getValues(), PLY_DELTA, name);
        }
        for (final var name : new String[]{"f_dc_1", "opacity"}) {
            assertArrayEquals(reference.getVertexAttribute(name).getValues(),
                    chunk.getVertexAttribute(name).getValues(), QUANTISATION_DELTA, name);
        }
    }

    /**
     * Reads all the chunks of a loader.
     *
     * @param loader loader.
     * @return chunks.
     * @throws Exception if something fails.
     */
    private static ArrayList<DataChunk> loadAll(final SPLATLoader loader) throws Exception {
        final var result = new ArrayList<DataChunk>();
        final var iterator = loader.load();
        while (iterator.hasNext()) {
            result.add(iterator.next());
        }
        return result;
    }

    /**
     * Gets a value of an attribute.
     *
     * @param chunk chunk.
     * @param name  name of the attribute.
     * @param index index of the splat.
     * @return value.
     */
    private static float value(final DataChunk chunk, final String name, final int index) {
        return chunk.getVertexAttribute(name).getValues()[index];
    }

    /**
     * Gets a sample of the tests.
     *
     * @param name name of the file.
     * @return file.
     */
    private static File sample(final String name) {
        return new File("src/test/java/com/irurueta/geometry/io/" + name);
    }

    /**
     * Builds records of known bytes: the splat {@code i} is at x = 1.5 + i, y = -2.25, z = 3, with scales 0.5, 1 and 2,
     * the colour and alpha of {@link #FIRST_BYTES} and the identity rotation.
     *
     * @param count number of splats.
     * @return bytes.
     */
    private static byte[] records(final int count) {
        final var buffer = ByteBuffer.allocate(count * SPLATLoader.RECORD_BYTES).order(ByteOrder.LITTLE_ENDIAN);
        for (var i = 0; i < count; i++) {
            buffer.putFloat(FIRST_POSITION[0] + i).putFloat(FIRST_POSITION[1]).putFloat(FIRST_POSITION[2]);
            for (final var scale : SCALES) {
                buffer.putFloat(scale);
            }
            for (final var b : FIRST_BYTES) {
                buffer.put((byte) b);
            }
            for (final var b : IDENTITY) {
                buffer.put((byte) b);
            }
        }
        return buffer.array();
    }
}
