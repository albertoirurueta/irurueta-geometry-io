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

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.util.EnumSet;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

/**
 * Tests for {@link SPLATWriter}. Files are read back with {@link SPLATLoader}.
 */
class SPLATWriterTest {

    /**
     * Name of the sample with 150 splats of the SPZ sample {@code hornedlizard}.
     */
    private static final String SAMPLE = "spz-hornedlizard-150.splat";

    /**
     * Tolerance of float comparisons.
     */
    private static final float DELTA = 1e-6f;

    /**
     * Number of bytes of a record.
     */
    private static final int RECORD = SPLATLoader.RECORD_BYTES;

    /**
     * Offset of the colour in a record.
     */
    private static final int COLOR_AT = 24;

    /**
     * Offset of the rotation in a record.
     */
    private static final int ROTATION_AT = 28;

    /**
     * Offset of the scale in a record.
     */
    private static final int SCALE_AT = 12;

    /**
     * Number of splats of the generated sources.
     */
    private static final int SPLATS = 3;

    /**
     * Origin added by the tests that set one.
     */
    private static final double ORIGIN = 10.0;

    /**
     * Default scale set by the tests that set one.
     */
    private static final float SCALE = 0.5f;

    /**
     * Positions of the generated sources.
     */
    private static final float[] POSITIONS = {1.5f, -2.25f, 3.0f, 4.0f, 5.0f, 6.0f, -7.5f, 8.5f, 9.75f};

    /**
     * Number of coordinates and scales of a splat.
     */
    private static final int AXES = 3;

    /**
     * Number of bytes of the colour and rotation of a record.
     */
    private static final int TAIL = 8;

    /**
     * Number of splats that is larger than a block of the writer.
     */
    private static final int MANY = 5000;

    /**
     * Offset of the coordinates of the third splat.
     */
    private static final int THIRD = 2;

    /**
     * Values of {@code f_dc_0} of the three splats, which give the colours 255, 0 and 128.
     */
    private static final float[] DC_0 = {1.7724539f, -1.7724539f, 0.01f};

    /**
     * Values of {@code f_dc_1}, which give the colours 0, 10 and 20.
     */
    private static final float[] DC_1 = {-1.7724539f, -1.63343f, -1.49437f};

    /**
     * Values of {@code f_dc_2}, which give the colours 1, 2 and 3.
     */
    private static final float[] DC_2 = {-1.75855f, -1.74465f, -1.73076f};

    /**
     * Opacities (logit), which give the alphas 200, 0 and 255.
     */
    private static final float[] OPACITY = {1.2909842f, -20.0f, 20.0f};

    /**
     * Logarithms of the scales 0.5, 1 and 4.
     */
    private static final float[] LOG_SCALE = {-0.6931472f, 0.0f, 1.3862944f};

    /**
     * Linear scales that are written.
     */
    private static final float[] SCALES = {0.5f, 1.0f, 4.0f};

    /**
     * Not normalised rotations: w of the three splats.
     */
    private static final float[] ROT_W = {2.0f, 0.5f, 0.0f};

    /**
     * Not normalised rotations: x and z of the three splats.
     */
    private static final float[] ROT_X = {0.0f, 0.5f, 0.0f};

    /**
     * Not normalised rotations: y of the three splats.
     */
    private static final float[] ROT_Y = {0.0f, 0.5f, 1.0f};

    /**
     * Positions of the point without attributes with colours and alpha.
     */
    private static final short[] RGBA_COLORS = {10, 20, 30, 128, 40, 50, 60, 255, 70, 80, 90, 0};

    /**
     * Number of harmonics of degree 1.
     */
    private static final int DEGREE_ONE_HARMONICS = 9;

    /**
     * Values of a harmonic.
     */
    private static final float[] HARMONIC = {0.1f, 0.2f, 0.3f};

    /**
     * Alphas of the splats of the known file, which include the extremes.
     */
    private static final int[] KNOWN_ALPHAS = {0, 1, 128, 254, 255};

    /**
     * Step of the z coordinate of the splats of the known file.
     */
    private static final float QUARTER_STEP = 0.25f;

    /**
     * Radix of hexadecimal values.
     */
    private static final int HEX = 16;

    /**
     * Folder for the files.
     */
    @TempDir
    File folder;

    /**
     * Output file.
     */
    private File output;

    /**
     * Prepares the output.
     */
    @BeforeEach
    void setUp() {
        output = new File(folder, "output.splat");
    }

    /**
     * Checks the constructors.
     *
     * @throws Exception if something fails.
     */
    @Test
    void constructor_whenArguments_isReady() throws Exception {
        final var listener = mock(GeometryWriterListener.class);
        final var stream = new ByteArrayOutputStream();

        final var withFile = new SPLATWriter(createLoader(), output);
        final var withFileAndListener = new SPLATWriter(createLoader(), output, listener);
        final var withStream = new SPLATWriter(createLoader(), stream);
        final var withStreamAndListener = new SPLATWriter(createLoader(), stream, listener);

        assertEquals(output, withFile.getFile());
        assertTrue(withFile.isReady());
        assertEquals(listener, withFileAndListener.getListener());
        assertEquals(stream, withStream.getStream());
        assertEquals(listener, withStreamAndListener.getListener());
        assertEquals(AbstractSplatWriter.DEFAULT_SCALE, withFile.getDefaultScale(), DELTA);
    }

    /**
     * Checks which attributes are held: harmonics are not.
     *
     * @throws Exception if something fails.
     */
    @Test
    void holdsAttribute_whenName_returnsExpected() throws Exception {
        final var writer = new SPLATWriter(createLoader(), output);

        assertFalse(writer.holdsHarmonics());
        assertTrue(writer.holdsAttribute("f_dc_0"));
        assertTrue(writer.holdsAttribute("opacity"));
        assertTrue(writer.holdsAttribute("scale_2"));
        assertTrue(writer.holdsAttribute("rot_3"));
        assertFalse(writer.holdsAttribute("f_rest_0"));
        assertFalse(writer.holdsAttribute("other"));
    }

    /**
     * Checks the known bytes written for a source with splat attributes.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenSplatAttributes_writesKnownBytes() throws Exception {
        final var chunk = points(POSITIONS);
        add(chunk, "f_dc_0", DC_0);
        add(chunk, "f_dc_1", DC_1);
        add(chunk, "f_dc_2", DC_2);
        add(chunk, "opacity", OPACITY);
        add(chunk, "scale_0", LOG_SCALE);
        add(chunk, "scale_1", LOG_SCALE);
        add(chunk, "scale_2", LOG_SCALE);
        add(chunk, "rot_0", ROT_W);
        add(chunk, "rot_1", ROT_X);
        add(chunk, "rot_2", ROT_Y);
        add(chunk, "rot_3", ROT_X);
        final var writer = new SPLATWriter(createLoader(chunk), output);

        writer.write();

        final var bytes = Files.readAllBytes(output.toPath());
        assertEquals(SPLATS * RECORD, bytes.length);
        final var buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        for (var i = 0; i < SPLATS * AXES; i++) {
            assertEquals(POSITIONS[i], buffer.getFloat((i / AXES) * RECORD + (i % AXES) * Float.BYTES), DELTA);
        }
        for (var i = 0; i < SPLATS; i++) {
            for (var axis = 0; axis < AXES; axis++) {
                assertEquals(SCALES[i], buffer.getFloat(i * RECORD + SCALE_AT + axis * Float.BYTES), DELTA);
            }
        }
        assertArrayEquals(hex("FF 00 01 C8 FF 80 80 80"), slice(bytes, 0, COLOR_AT, TAIL));
        assertArrayEquals(hex("00 0A 02 00 C0 C0 C0 C0"), slice(bytes, 1, COLOR_AT, TAIL));
        assertArrayEquals(hex("80 14 03 FF 80 80 FF 80"), slice(bytes, 2, COLOR_AT, TAIL));
        assertTrue(writer.getLostFeatures().isEmpty());
    }

    /**
     * Checks the bytes written for points without splat attributes: round opaque white splats of the default scale.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenPointsWithoutAttributes_writesWhiteDefaultSplats() throws Exception {
        final var writer = new SPLATWriter(createLoader(points(POSITIONS)), output);

        writer.write();

        final var bytes = Files.readAllBytes(output.toPath());
        final var buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(SPLATS * RECORD, bytes.length);
        for (var i = 0; i < SPLATS; i++) {
            for (var axis = 0; axis < AXES; axis++) {
                assertEquals(AbstractSplatWriter.DEFAULT_SCALE,
                        buffer.getFloat(i * RECORD + SCALE_AT + axis * Float.BYTES), DELTA);
            }
            assertArrayEquals(hex("FF FF FF FF FF 80 80 80"), slice(bytes, i, COLOR_AT, TAIL));
        }
        assertTrue(writer.getLostFeatures().isEmpty());
    }

    /**
     * Checks that vertex colours and their alpha are used, and a default scale.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenColorsAndDefaultScale_usesThem() throws Exception {
        final var chunk = points(POSITIONS);
        chunk.setColorData(RGBA_COLORS);
        chunk.setColorComponents(AXES + 1);
        final var writer = new SPLATWriter(createLoader(chunk), output);
        writer.setDefaultScale(SCALE);

        writer.write();

        final var bytes = Files.readAllBytes(output.toPath());
        assertEquals(SCALE, ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).getFloat(SCALE_AT), DELTA);
        assertArrayEquals(hex("0A 14 1E 80"), slice(bytes, 0, COLOR_AT, AXES + 1));
        assertArrayEquals(hex("28 32 3C FF"), slice(bytes, 1, COLOR_AT, AXES + 1));
        assertArrayEquals(hex("46 50 5A 00"), slice(bytes, 2, COLOR_AT, AXES + 1));
        assertTrue(writer.getLostFeatures().isEmpty());
    }

    /**
     * Checks that harmonics are lost and strict mode throws.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenHarmonics_reportsThemLost() throws Exception {
        final var chunk = points(POSITIONS);
        for (var i = 0; i < DEGREE_ONE_HARMONICS; i++) {
            add(chunk, "f_rest_" + i, HARMONIC);
        }
        final var writer = new SPLATWriter(createLoader(chunk), output);

        writer.write();

        assertEquals(EnumSet.of(GeometryFeature.EXTRA_ATTRIBUTES), writer.getLostFeatures());
        assertEquals(SPLATS * RECORD, output.length());

        final var strict = new SPLATWriter(createLoader(chunk), new File(folder, "strict.splat"));
        strict.setStrict(true);
        assertThrows(LostDataException.class, strict::write);
    }

    /**
     * Checks that the origin that is set is added and the source one is not.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenOriginIsSet_addsIt() throws Exception {
        final var writer = new SPLATWriter(createLoader(points(POSITIONS)), output);
        writer.setOrigin(ORIGIN, 0.0, -ORIGIN);

        writer.write();

        final var buffer = ByteBuffer.wrap(Files.readAllBytes(output.toPath())).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(1.5f + ORIGIN, buffer.getFloat(0), DELTA);
        assertEquals(POSITIONS[1], buffer.getFloat(Float.BYTES), DELTA);
        assertEquals(3.0f - ORIGIN, buffer.getFloat(THIRD * Float.BYTES), DELTA);
    }

    /**
     * Checks that a stream receives the same bytes and is not closed.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenStream_writesSameBytes() throws Exception {
        final var stream = new ByteArrayOutputStream();
        new SPLATWriter(createLoader(points(POSITIONS)), stream).write();
        new SPLATWriter(createLoader(points(POSITIONS)), output).write();

        assertArrayEquals(Files.readAllBytes(output.toPath()), stream.toByteArray());
    }

    /**
     * Checks that several chunks are written in order, and that notifications are sent.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenSeveralChunks_keepsOrder() throws Exception {
        final var listener = mock(GeometryWriterListener.class);
        final var writer = new SPLATWriter(createLoader(points(POSITIONS), points(POSITIONS)), output, listener);

        writer.write();

        final var bytes = Files.readAllBytes(output.toPath());
        assertEquals(2 * SPLATS * RECORD, bytes.length);
        assertArrayEquals(slice(bytes, 0, 0, RECORD), slice(bytes, SPLATS, 0, RECORD));
        verify(listener).onWriteStart(writer);
        verify(listener).onWriteEnd(writer);
    }

    /**
     * Checks that more splats than a block are written.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenMoreThanOneBlock_writesAll() throws Exception {
        final var count = MANY;
        final var coords = new float[3 * count];
        for (var i = 0; i < coords.length; i++) {
            coords[i] = i;
        }
        new SPLATWriter(createLoader(points(coords)), output).write();

        final var buffer = ByteBuffer.wrap(Files.readAllBytes(output.toPath())).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(count * RECORD, buffer.capacity());
        assertEquals(coords[3 * (count - 1)], buffer.getFloat((count - 1) * RECORD), DELTA);
    }

    /**
     * Checks that writing what was read gives the same bytes, with both readers.
     *
     * @param limit limit of the size of files kept in memory.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @ValueSource(ints = {0, Integer.MAX_VALUE})
    void write_whenKnownFileIsLoaded_givesSameBytes(final int limit) throws Exception {
        final var input = new File(folder, "input.splat");
        final var original = known();
        Files.write(input.toPath(), original);
        final var loader = new SPLATLoader(input, 2);
        loader.setFileSizeLimitToKeepInMemory(limit);

        new SPLATWriter(loader, output).write();

        assertArrayEquals(original, Files.readAllBytes(output.toPath()));
    }

    /**
     * Checks that the sample is written back with the same positions, colours, alpha and scales, and rotations that
     * differ at most by one level because the quaternions are normalised.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenSampleIsLoaded_givesSameValues() throws Exception {
        final var input = new File("src/test/java/com/irurueta/geometry/io/" + SAMPLE);
        final var original = Files.readAllBytes(input.toPath());

        new SPLATWriter(new SPLATLoader(input), output).write();

        final var bytes = Files.readAllBytes(output.toPath());
        assertEquals(original.length, bytes.length);
        for (var i = 0; i < original.length; i++) {
            final var inRotation = i % RECORD >= ROTATION_AT;
            final var tolerance = inRotation ? 1 : 0;
            assertEquals(Byte.toUnsignedInt(original[i]), Byte.toUnsignedInt(bytes[i]), tolerance, "byte " + i);
        }
    }

    /**
     * Builds records that survive a read and a write unchanged: unit quaternions, alpha of 0 and 255 included.
     *
     * @return bytes of 5 records.
     */
    private static byte[] known() {
        final var buffer = ByteBuffer.allocate(KNOWN_ALPHAS.length * RECORD).order(ByteOrder.LITTLE_ENDIAN);
        for (var i = 0; i < KNOWN_ALPHAS.length; i++) {
            buffer.putFloat(i).putFloat(-i).putFloat(i * QUARTER_STEP);
            for (final var scale : SCALES) {
                buffer.putFloat(scale);
            }
            buffer.put((byte) i).put(hex("FF 07")).put((byte) KNOWN_ALPHAS[i]);
            buffer.put(hex("C0 C0 C0 C0"));
        }
        return buffer.array();
    }

    /**
     * Creates an array of bytes from hexadecimal values.
     *
     * @param values values separated by spaces.
     * @return bytes.
     */
    private static byte[] hex(final String values) {
        final var parts = values.split(" ");
        final var result = new byte[parts.length];
        for (var i = 0; i < parts.length; i++) {
            result[i] = (byte) Integer.parseInt(parts[i], HEX);
        }
        return result;
    }

    /**
     * Copies part of a record.
     *
     * @param bytes  bytes of the file.
     * @param record index of the record.
     * @param offset offset inside the record.
     * @param length number of bytes.
     * @return bytes.
     */
    private static byte[] slice(final byte[] bytes, final int record, final int offset, final int length) {
        final var result = new byte[length];
        System.arraycopy(bytes, record * RECORD + offset, result, 0, length);
        return result;
    }

    /**
     * Adds an attribute of 1 component.
     *
     * @param chunk  chunk.
     * @param name   name.
     * @param values values.
     */
    private static void add(final DataChunk chunk, final String name, final float... values) {
        chunk.addVertexAttribute(new VertexAttribute(name, 1, values));
    }

    /**
     * Creates a chunk of points.
     *
     * @param coordinates coordinates.
     * @return chunk.
     */
    private static DataChunk points(final float[] coordinates) {
        final var chunk = new DataChunk();
        chunk.setPrimitiveType(PrimitiveType.POINTS);
        chunk.setVerticesCoordinatesData(coordinates);
        return chunk;
    }

    /**
     * Creates a mocked loader that returns chunks.
     *
     * @param chunks chunks.
     * @return loader.
     * @throws Exception if something fails.
     */
    private static GeometryLoader createLoader(final DataChunk... chunks) throws Exception {
        final var loader = mock(GeometryLoader.class,
                withSettings().useConstructor().defaultAnswer(CALLS_REAL_METHODS));
        doReturn(true).when(loader).isReady();
        doAnswer(invocation -> iteratorOf(chunks)).when(loader).load();
        return loader;
    }

    /**
     * Creates an iterator over chunks.
     *
     * @param chunks chunks.
     * @return mocked iterator.
     * @throws Exception if something fails.
     */
    private static GeometryLoaderIterator iteratorOf(final DataChunk... chunks) throws Exception {
        final var iterator = mock(GeometryLoaderIterator.class);
        final var index = new int[1];
        when(iterator.hasNext()).thenAnswer(invocation -> index[0] < chunks.length);
        when(iterator.next()).thenAnswer(invocation -> chunks[index[0]++]);
        return iterator;
    }
}
