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

import com.irurueta.geometry.io.internal.splat.GaussianSplats;
import com.irurueta.statistics.UniformRandomizer;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.stream.Stream;
import java.util.zip.GZIPInputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;


import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

/**
 * Tests for {@link SPZWriter}: the bytes of known splats, and files read back with {@link SPZReader}.
 */
class SPZWriterTest {

    /**
     * Seed of the randomizers.
     */
    private static final long SEED = 20260101L;

    /**
     * Size of the header.
     */
    private static final int HEADER = 16;

    /**
     * Number of splats of the random tests.
     */
    private static final int RANDOM_COUNT = 200;

    /**
     * Number of splats of the tests with several chunks.
     */
    private static final int CHUNK_COUNT = 3;

    /**
     * Tolerance of the positions, half of the resolution of 12 fractional bits and some float error.
     */
    private static final float POSITION_ERROR = 2e-4f;

    /**
     * Tolerance of the colors: half a byte of 0.15 / 255 plus some float error.
     */
    private static final float DC_ERROR = 0.02f;

    /**
     * Tolerance of the log scales: half of 1 / 16.
     */
    private static final float SCALE_ERROR = 0.032f;

    /**
     * Tolerance of the probabilities of the alphas.
     */
    private static final double ALPHA_ERROR = 1.0 / 255.0;

    /**
     * Tolerance of the harmonics of degree 1 (5 bits: half a bucket of 8 and the rounding to a byte).
     */
    private static final float DEGREE_1_ERROR = 0.04f;

    /**
     * Tolerance of the harmonics of the other degrees (4 bits: half a bucket of 16 and the rounding to a byte).
     */
    private static final float HARMONICS_ERROR = 0.07f;

    /**
     * Tolerance of the rotations, as one minus the absolute value of the dot product.
     */
    private static final double ROTATION_ERROR = 1e-3;

    /**
     * Tolerance of the rotations of version 2, whose w is derived from three bytes and is imprecise when it is small.
     */
    private static final double V2_ROTATION_ERROR = 1e-2;

    /**
     * The {@code f_dc} of a white color, {@code 0.5 / C0}.
     */
    private static final float WHITE_DC = 1.7724539f;

    /**
     * The {@code f_dc} of a color of 51, {@code (0.2 - 0.5) / C0}.
     */
    private static final float DARK_DC = -1.0634723f;

    /**
     * Index of the z component of a quaternion stored as w, x, y, z.
     */
    private static final int Z = 3;

    /**
     * Byte of a value of zero in the symmetric encodings, and of a half in the others.
     */
    private static final int MID_BYTE = 128;

    /**
     * Largest byte.
     */
    private static final int MAX_BYTE = 255;

    /**
     * Byte of a harmonic of -0.5 (the quarter of the range).
     */
    private static final int LOW_HARMONIC = 64;

    /**
     * Byte of a harmonic of 0.5.
     */
    private static final int HIGH_HARMONIC = 192;

    /**
     * Alpha byte of the test of colors with alpha.
     */
    private static final int ALPHA_BYTE = 102;

    /**
     * Half.
     */
    private static final float HALF = 0.5f;

    /**
     * Tolerance of exact float values.
     */
    private static final float TIGHT = 1e-6f;

    /**
     * Size of the positions of one splat.
     */
    private static final int POSITION_SIZE = 9;

    /**
     * Start of the alphas of a file of one splat.
     */
    private static final int ALPHA_START = HEADER + POSITION_SIZE;

    /**
     * X of the origin of the tests.
     */
    private static final double ORIGIN_X = 10.0;

    /**
     * Y of the origin of the tests.
     */
    private static final double ORIGIN_Y = 20.0;

    /**
     * Z of the origin of the tests.
     */
    private static final double ORIGIN_Z = 30.0;

    /**
     * Coordinate that needs 12 fractional bits.
     */
    private static final float SMALL_EXTENT = 1000.0f;

    /**
     * Coordinate that needs 11 fractional bits.
     */
    private static final float MEDIUM_EXTENT = 4000.0f;

    /**
     * Coordinate that needs 6 fractional bits.
     */
    private static final float LARGE_EXTENT = -100000.0f;

    /**
     * Origin that needs 1 fractional bit.
     */
    private static final double HUGE_ORIGIN = 3000000.0;

    /**
     * Fractional bits for {@link #MEDIUM_EXTENT}.
     */
    private static final int MEDIUM_BITS = 11;

    /**
     * Fractional bits for {@link #LARGE_EXTENT}.
     */
    private static final int LARGE_BITS = 6;

    /**
     * Fractional bits for {@link #HUGE_ORIGIN}.
     */
    private static final int HUGE_BITS = 1;

    /**
     * Number of values of a quaternion.
     */
    private static final int QUATERNION = 4;

    /**
     * Number of harmonics of degree 1.
     */
    private static final int DEGREE_1_HARMONICS = 9;

    /**
     * Number of harmonics of degree 4, the largest.
     */
    private static final int DEGREE_4_HARMONICS = 72;

    /**
     * Largest degree of the harmonics.
     */
    private static final int MAX_DEGREE = 4;

    /**
     * Degree that version 2 holds.
     */
    private static final int V2_MAX_DEGREE = 3;

    /**
     * Number of harmonics of a channel of degree 1.
     */
    private static final int DEGREE_1_CHANNEL = 3;

    /**
     * Number of harmonics of a channel of degree 4.
     */
    private static final int DEGREE_4_CHANNEL = 24;

    /**
     * Magnitude of the coordinates of the random splats.
     */
    private static final float EXTENT = 10.0f;

    /**
     * Magnitude of the harmonics of the random splats.
     */
    private static final float HARMONICS_RANGE = 0.9f;

    /**
     * Magnitude of the {@code f_dc} values of the random splats.
     */
    private static final float DC_RANGE = 1.5f;

    /**
     * Magnitude of the logit of the opacities of the random splats.
     */
    private static final float OPACITY_RANGE = 4.0f;

    /**
     * Range of the log scales of the random splats, inside those of SPZ.
     */
    private static final float SCALE_RANGE = 5.0f;

    /**
     * Number of axes.
     */
    private static final int AXES = 3;

    /**
     * Number of bits of a byte.
     */
    private static final int BYTE_BITS = 8;

    /**
     * Mask of a byte.
     */
    private static final int BYTE_MASK = 0xFF;

    /**
     * Opacity that gives an alpha of 255.
     */
    private static final float OPAQUE_LOGIT = 20.0f;

    /**
     * Fractional bits of a small cloud.
     */
    private static final int SMALL_FRACTIONAL_BITS = 12;

    /**
     * Temporary folder.
     */
    @TempDir
    private Path tempDir;

    /**
     * Checks the defaults of a writer to a file.
     */
    @Test
    void constructor_whenFile_hasDefaults() {
        final var reader = mock(GeometryReader.class);
        final var output = tempDir.resolve("out.spz").toFile();
        final var listener = mock(GeometryWriterListener.class);

        final var writer = new SPZWriter(reader, output, listener);

        assertSame(output, writer.getFile());
        assertSame(listener, writer.getListener());
        assertTrue(writer.isReady());
        assertEquals(SPZWriter.SPZVersion.V3, writer.getVersion());
        assertEquals(SPZWriter.DEFAULT_VERSION, writer.getVersion());
        assertEquals(SPZWriter.DEFAULT_ANTIALIASED, writer.isAntialiased());
        assertFalse(writer.isAntialiased());
        assertNull(new SPZWriter(reader, output).getListener());
    }

    /**
     * Checks the defaults of a writer to a stream.
     */
    @Test
    void constructor_whenStream_hasDefaults() {
        final var reader = mock(GeometryReader.class);
        final var out = new ByteArrayOutputStream();
        final var listener = mock(GeometryWriterListener.class);

        final var writer = new SPZWriter(reader, out, listener);

        assertNull(writer.getFile());
        assertSame(out, writer.getStream());
        assertSame(listener, writer.getListener());
        assertTrue(writer.isReady());
        assertNull(new SPZWriter(reader, out).getListener());
    }

    /**
     * Checks the numbers of the versions.
     */
    @Test
    void version_whenAny_hasNumberAndMaximumDegree() {
        assertEquals(2, SPZWriter.SPZVersion.V2.getNumber());
        assertEquals(V2_MAX_DEGREE, SPZWriter.SPZVersion.V2.getMaxDegree());
        assertEquals(V2_MAX_DEGREE, SPZWriter.SPZVersion.V3.getNumber());
        assertEquals(MAX_DEGREE, SPZWriter.SPZVersion.V3.getMaxDegree());
    }

    /**
     * Checks that the version and the flag can be changed, and the version cannot be null.
     *
     * @throws Exception if something fails.
     */
    @Test
    void setVersion_whenValid_changesVersion() throws Exception {
        final var writer = new SPZWriter(mock(GeometryReader.class), new ByteArrayOutputStream());

        writer.setVersion(SPZWriter.SPZVersion.V2);
        writer.setAntialiased(true);

        assertEquals(SPZWriter.SPZVersion.V2, writer.getVersion());
        assertTrue(writer.isAntialiased());
        assertThrows(IllegalArgumentException.class, () -> writer.setVersion(null));
    }

    /**
     * Checks that nothing can be changed while the writer is locked.
     */
    @Test
    void setters_whenLocked_throwLockedException() {
        final var writer = mock(SPZWriter.class, withSettings().useConstructor(mock(GeometryReader.class),
                new ByteArrayOutputStream()).defaultAnswer(CALLS_REAL_METHODS));
        doReturn(true).when(writer).isLocked();

        assertThrows(LockedException.class, () -> writer.setVersion(SPZWriter.SPZVersion.V2));
        assertThrows(LockedException.class, () -> writer.setAntialiased(true));
    }

    /**
     * Checks the header and the arrays of known splats of version 3: positions in RUB with 12 fractional bits, the
     * smallest three of the identity, and the limits of the bytes.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenKnownSplatsOfVersion3_writesHeaderAndArrays() throws Exception {
        final var chunk = splats(new float[]{1.0f, 2.0f, 3.0f, -0.5f, 0.0f, 0.25f}, 0);
        setAttribute(chunk, GaussianSplats.OPACITY, new float[]{OPAQUE_LOGIT, -OPAQUE_LOGIT});
        for (var i = 0; i < AXES; i++) {
            setAttribute(chunk, GaussianSplats.dcName(i), new float[]{100.0f, -100.0f});
            setAttribute(chunk, GaussianSplats.scaleName(i), new float[]{0.0f, -10.0f});
        }
        setAttribute(chunk, GaussianSplats.rotName(0), new float[]{1.0f, 0.0f});
        setAttribute(chunk, GaussianSplats.rotName(1), new float[]{0.0f, 0.0f});
        setAttribute(chunk, GaussianSplats.rotName(2), new float[]{0.0f, 0.0f});
        setAttribute(chunk, GaussianSplats.rotName(Z), new float[]{0.0f, 1.0f});
        final var file = tempDir.resolve("out.spz").toFile();
        final var writer = new SPZWriter(createReader(chunk), file);
        writer.setAntialiased(true);

        writer.write();

        final var bytes = gunzip(file);
        final var expected = new byte[]{
                // header: NGSP, version 3, 2 splats, degree 0, 12 bits, antialiased
                'N', 'G', 'S', 'P', 3, 0, 0, 0, 2, 0, 0, 0, 0, 12, 1, 0,
                // positions: x, -y and -z in 24 bit fixed point
                0x00, 0x10, 0x00, 0x00, (byte) 0xE0, (byte) 0xFF, 0x00, (byte) 0xD0, (byte) 0xFF,
                (byte) 0x00, (byte) 0xF8, (byte) 0xFF, 0x00, 0x00, 0x00, 0x00, (byte) 0xFC, (byte) 0xFF,
                // alphas
                (byte) 255, 0,
                // colors
                (byte) 255, (byte) 255, (byte) 255, 0, 0, 0,
                // scales: 0 is 160 and -10 is 0
                (byte) 160, (byte) 160, (byte) 160, 0, 0, 0,
                // rotations: the identity has its largest component (w) at index 3; the second quaternion is
                // (0, 0, 0, 1) and its z becomes -1 in RUB, so z is the largest (index 2) and it is negated, which
                // gives a sign bit and a zero magnitude to the other three
                0x00, 0x00, 0x00, (byte) 0xC0,
                0x00, 0x02, 0x08, (byte) 0xA0};
        assertArrayEquals(expected, bytes);
    }

    /**
     * Checks the bytes of known splats of version 2, where rotations are the x, y and z bytes.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenKnownSplatsOfVersion2_writesHeaderAndFirstThreeRotations() throws Exception {
        final var chunk = splats(new float[]{1.0f, 2.0f, 3.0f}, 0);
        setAttribute(chunk, GaussianSplats.rotName(0), new float[]{0.0f});
        setAttribute(chunk, GaussianSplats.rotName(1), new float[]{1.0f});
        setAttribute(chunk, GaussianSplats.rotName(2), new float[]{0.0f});
        setAttribute(chunk, GaussianSplats.rotName(Z), new float[]{0.0f});
        for (var i = 0; i < AXES; i++) {
            setAttribute(chunk, GaussianSplats.scaleName(i), new float[]{0.0f});
        }
        setAttribute(chunk, GaussianSplats.OPACITY, new float[]{0.0f});
        for (var i = 0; i < AXES; i++) {
            setAttribute(chunk, GaussianSplats.dcName(i), new float[]{0.0f});
        }
        final var file = tempDir.resolve("out.spz").toFile();
        final var writer = new SPZWriter(createReader(chunk), file);
        writer.setVersion(SPZWriter.SPZVersion.V2);

        writer.write();

        final var bytes = gunzip(file);
        assertEquals(HEADER + 9 + 1 + 3 + 3 + 3, bytes.length);
        assertArrayEquals(new byte[]{'N', 'G', 'S', 'P', 2, 0, 0, 0, 1, 0, 0, 0, 0, 12, 0, 0},
                Arrays.copyOf(bytes, HEADER));
        // alpha of 0.5 and color of 0.5
        assertEquals((byte) MID_BYTE, bytes[ALPHA_START]);
        assertEquals((byte) MID_BYTE, bytes[ALPHA_START + 1]);
        // quaternion (0, 1, 0, 0) becomes x = 1, y = 0, z = 0 in w >= 0 form: (w, x) = (0, 1)
        assertEquals((byte) MAX_BYTE, bytes[ALPHA_START + 1 + AXES + AXES]);
        assertEquals((byte) MID_BYTE, bytes[ALPHA_START + 1 + AXES + AXES + 1]);
        assertEquals((byte) MID_BYTE, bytes[ALPHA_START + 1 + AXES + AXES + 2]);
    }

    /**
     * Checks the size of the arrays, the degree of the header and the quantised harmonics of known values for each
     * version and degree.
     *
     * @param version version of the file.
     * @param degree  degree of the source.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @MethodSource("versionsAndDegrees")
    void write_whenAnyVersionAndDegree_writesHarmonics(final SPZWriter.SPZVersion version, final int degree)
            throws Exception {
        final var written = Math.min(degree, version.getMaxDegree());
        final var chunk = splats(new float[]{0.0f, 0.0f, 0.0f}, degree);
        final var perChannel = (degree + 1) * (degree + 1) - 1;
        // red: first coefficient 0.5 (sign -1), third 0.5 (sign +1); blue: second one -0.5 (sign -1 gives +)
        if (degree > 0) {
            chunk.getVertexAttribute(GaussianSplats.restName(0)).getValues()[0] = HALF;
            chunk.getVertexAttribute(GaussianSplats.restName(2)).getValues()[0] = HALF;
            chunk.getVertexAttribute(GaussianSplats.restName(2 * perChannel + 1)).getValues()[0] = -HALF;
        }
        final var file = tempDir.resolve("out.spz").toFile();
        final var writer = new SPZWriter(createReader(chunk), file);
        writer.setVersion(version);

        writer.write();

        final var bytes = gunzip(file);
        final var writtenPerChannel = (written + 1) * (written + 1) - 1;
        final var rotation = version == SPZWriter.SPZVersion.V3 ? QUATERNION : AXES;
        final var start = HEADER + 9 + 1 + 3 + 3 + rotation;
        assertEquals(written, bytes[HEADER - 4]);
        assertEquals(start + writtenPerChannel * AXES, bytes.length);
        if (written > 0) {
            // coefficient 0, red: -0.5 -> 64; coefficient 2, red: 0.5 -> 192; coefficient 1, blue: 0.5 -> 192
            assertEquals(LOW_HARMONIC, bytes[start] & BYTE_MASK);
            assertEquals(HIGH_HARMONIC, bytes[start + 2 * AXES] & BYTE_MASK);
            assertEquals(HIGH_HARMONIC, bytes[start + AXES + 2] & BYTE_MASK);
            // the others are zero: 128
            assertEquals(MID_BYTE, bytes[start + 1] & BYTE_MASK);
        }
        if (degree > written) {
            assertTrue(writer.getLostFeatures().contains(GeometryFeature.EXTRA_ATTRIBUTES));
        } else {
            assertTrue(writer.getLostFeatures().isEmpty());
        }
    }

    /**
     * Checks that the fractional bits shrink when the bounds do not fit in 24 bits, with the origin included.
     *
     * @param coordinate largest coordinate.
     * @param origin     origin that is set.
     * @param bits       expected fractional bits.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @MethodSource("bounds")
    void write_whenLargeBounds_usesFewerFractionalBits(final float coordinate, final double origin, final int bits)
            throws Exception {
        final var chunk = splats(new float[]{coordinate, 0.0f, 0.0f}, 0);
        final var file = tempDir.resolve("out.spz").toFile();
        final var writer = new SPZWriter(createReader(chunk), file);
        writer.setOrigin(origin, 0.0, 0.0);

        writer.write();

        final var bytes = gunzip(file);
        assertEquals(bits, bytes[HEADER - 3]);
        final var fixed = (bytes[HEADER] & BYTE_MASK) | ((bytes[HEADER + 1] & BYTE_MASK) << BYTE_BITS)
                | (bytes[HEADER + 2] << (2 * BYTE_BITS));
        assertEquals((coordinate + origin) * (1 << bits), fixed, 1.0);
    }

    /**
     * Checks that random splats are read back with the precision of each encoding.
     *
     * @param version version of the file.
     * @param degree  degree of the source.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @MethodSource("versionsAndDegrees")
    void write_whenRandomSplats_isReadBackWithinPrecision(final SPZWriter.SPZVersion version, final int degree)
            throws Exception {
        final var chunk = randomSplats(degree);
        final var file = tempDir.resolve("out.spz").toFile();
        final var writer = new SPZWriter(createReader(chunk), file);
        writer.setVersion(version);
        writer.setAntialiased(true);

        writer.write();

        final var reader = new SPZReader(file);
        assertTrue(reader.isValidFile());
        final var read = readAll(reader);
        assertEquals(1, read.size());
        final var back = read.getFirst();
        assertEquals(RANDOM_COUNT, back.getVerticesCoordinatesData().length / AXES);
        assertEquals(Math.min(degree, version.getMaxDegree()), reader.getHarmonicsDegree());
        assertTrue(reader.isAntialiased());
        assertArrayEquals(chunk.getVerticesCoordinatesData(), back.getVerticesCoordinatesData(), POSITION_ERROR);
        for (var i = 0; i < AXES; i++) {
            assertArrayEquals(values(chunk, GaussianSplats.dcName(i)), values(back, GaussianSplats.dcName(i)),
                    DC_ERROR);
            assertArrayEquals(values(chunk, GaussianSplats.scaleName(i)), values(back, GaussianSplats.scaleName(i)),
                    SCALE_ERROR);
        }
        final var opacity = values(chunk, GaussianSplats.OPACITY);
        final var opacityBack = values(back, GaussianSplats.OPACITY);
        for (var i = 0; i < RANDOM_COUNT; i++) {
            assertEquals(GaussianSplats.sigmoid(opacity[i]), GaussianSplats.sigmoid(opacityBack[i]), ALPHA_ERROR);
        }
        assertRotations(chunk, back, version == SPZWriter.SPZVersion.V2 ? V2_ROTATION_ERROR : ROTATION_ERROR);
        assertHarmonics(chunk, back, degree, reader.getHarmonicsDegree());
    }

    /**
     * Checks that a source without splat attributes is written as opaque round splats of the colors and the default
     * scale.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenPointsWithoutAttributes_writesRoundSplats() throws Exception {
        final var chunk = splats(new float[]{1.0f, 2.0f, 3.0f, 4.0f, 5.0f, 6.0f}, 0);
        for (final var attribute : new ArrayList<>(chunk.getVertexAttributes())) {
            chunk.removeVertexAttribute(attribute.getName());
        }
        chunk.setColorComponents(AXES);
        chunk.setColorData(new short[]{255, 0, 0, 0, 51, 255});
        final var file = tempDir.resolve("out.spz").toFile();
        final var writer = new SPZWriter(createReader(chunk), file);
        writer.setDefaultScale(HALF);

        writer.write();

        assertTrue(writer.getLostFeatures().isEmpty());
        final var back = readAll(new SPZReader(file)).getFirst();
        assertArrayEquals(new float[]{1.0f, 2.0f, 3.0f, 4.0f, 5.0f, 6.0f}, back.getVerticesCoordinatesData(),
                POSITION_ERROR);
        final var red = values(back, GaussianSplats.dcName(0));
        final var green = values(back, GaussianSplats.dcName(1));
        assertEquals(WHITE_DC, red[0], DC_ERROR);
        assertEquals(-WHITE_DC, red[1], DC_ERROR);
        assertEquals(-WHITE_DC, green[0], DC_ERROR);
        assertEquals(DARK_DC, green[1], DC_ERROR);
        assertEquals(Math.log(HALF), values(back, GaussianSplats.scaleName(0))[0], SCALE_ERROR);
        assertEquals(1.0f, values(back, GaussianSplats.rotName(0))[0], TIGHT);
        assertEquals(0.0f, values(back, GaussianSplats.rotName(2))[1], TIGHT);
        assertTrue(GaussianSplats.sigmoid(values(back, GaussianSplats.OPACITY)[0]) > 1.0 - ALPHA_ERROR);
    }

    /**
     * Checks the alpha of the colors of a source without opacity.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenColorsWithAlpha_usesAlphaAsOpacity() throws Exception {
        final var chunk = splats(new float[]{1.0f, 2.0f, 3.0f}, 0);
        for (final var attribute : new ArrayList<>(chunk.getVertexAttributes())) {
            chunk.removeVertexAttribute(attribute.getName());
        }
        chunk.setColorComponents(QUATERNION);
        chunk.setColorData(new short[]{10, 20, 30, ALPHA_BYTE});
        final var file = tempDir.resolve("out.spz").toFile();

        new SPZWriter(createReader(chunk), file).write();

        final var bytes = gunzip(file);
        assertEquals(ALPHA_BYTE, bytes[ALPHA_START] & BYTE_MASK);
    }

    /**
     * Checks that an incomplete set of harmonics is written with its highest whole degree and reported as lost.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenIncompleteHarmonics_usesWholeDegreeAndReportsLoss() throws Exception {
        final var chunk = splats(new float[]{0.0f, 0.0f, 0.0f}, 0);
        for (var i = 0; i <= DEGREE_1_HARMONICS; i++) {
            setAttribute(chunk, GaussianSplats.restName(i), new float[]{0.0f});
        }
        final var file = tempDir.resolve("out.spz").toFile();
        final var listener = mock(GeometryWriterListener.class);
        final var writer = new SPZWriter(createReader(chunk), file, listener);

        writer.write();

        final var bytes = gunzip(file);
        assertEquals(1, bytes[HEADER - 4]);
        assertEquals(HEADER + 9 + 1 + 3 + 3 + QUATERNION + DEGREE_1_HARMONICS, bytes.length);
        assertTrue(writer.getLostFeatures().contains(GeometryFeature.EXTRA_ATTRIBUTES));
        verify(listener).onFeatureLost(writer, GeometryFeature.EXTRA_ATTRIBUTES);
    }

    /**
     * Checks that harmonics that are not a whole degree and do not reach degree 1 are all lost.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenFewHarmonics_writesDegreeZeroAndReportsLoss() throws Exception {
        final var chunk = splats(new float[]{0.0f, 0.0f, 0.0f}, 0);
        setAttribute(chunk, GaussianSplats.restName(0), new float[]{0.5f});
        final var file = tempDir.resolve("out.spz").toFile();
        final var writer = new SPZWriter(createReader(chunk), file);

        writer.write();

        final var bytes = gunzip(file);
        assertEquals(0, bytes[HEADER - 4]);
        assertEquals(HEADER + 9 + 1 + 3 + 3 + QUATERNION, bytes.length);
        assertTrue(writer.getLostFeatures().contains(GeometryFeature.EXTRA_ATTRIBUTES));
    }

    /**
     * Checks that a strict writer fails when harmonics would be lost and deletes the output file.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenStrictAndHarmonicsLost_throwsLostDataException() throws Exception {
        final var chunk = splats(new float[]{0.0f, 0.0f, 0.0f}, MAX_DEGREE);
        final var file = tempDir.resolve("out.spz").toFile();
        final var writer = new SPZWriter(createReader(chunk), file);
        writer.setVersion(SPZWriter.SPZVersion.V2);
        writer.setStrict(true);

        final var error = assertThrows(LostDataException.class, writer::write);

        assertEquals(GeometryFeature.EXTRA_ATTRIBUTES, error.getFeature());
        assertFalse(file.exists());
        assertFalse(writer.isLocked());
    }

    /**
     * Checks that a strict writer accepts a source that the format holds entirely.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenStrictAndNothingLost_writes() throws Exception {
        final var chunk = splats(new float[]{0.0f, 0.0f, 0.0f}, V2_MAX_DEGREE);
        final var file = tempDir.resolve("out.spz").toFile();
        final var writer = new SPZWriter(createReader(chunk), file);
        writer.setVersion(SPZWriter.SPZVersion.V2);
        writer.setStrict(true);

        writer.write();

        assertTrue(file.length() > 0);
    }

    /**
     * Checks that features that splats cannot hold, such as faces, are reported as lost.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenSourceHasNormals_reportsNormalsLost() throws Exception {
        final var chunk = splats(new float[]{0.0f, 0.0f, 0.0f}, 0);
        for (final var attribute : new ArrayList<>(chunk.getVertexAttributes())) {
            chunk.removeVertexAttribute(attribute.getName());
        }
        chunk.setNormalsData(new float[]{0.0f, 0.0f, 1.0f});
        final var writer = new SPZWriter(createReader(chunk), tempDir.resolve("out.spz").toFile());

        writer.write();

        assertTrue(writer.getLostFeatures().contains(GeometryFeature.NORMALS));
    }

    /**
     * Checks that several chunks are written as one array of each kind.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenSeveralChunks_joinsThemInOrder() throws Exception {
        final var chunks = new DataChunk[CHUNK_COUNT];
        final var expected = new float[CHUNK_COUNT * AXES];
        for (var i = 0; i < CHUNK_COUNT; i++) {
            chunks[i] = splats(new float[]{i, i + 0.5f, -i}, 0);
            expected[i * AXES] = i;
            expected[i * AXES + 1] = i + 0.5f;
            expected[i * AXES + 2] = -i;
        }
        final var file = tempDir.resolve("out.spz").toFile();
        final var listener = mock(GeometryWriterListener.class);

        new SPZWriter(createReader(chunks), file, listener).write();

        final var back = new ArrayList<Float>();
        for (final var chunk : readAll(new SPZReader(file))) {
            for (final var value : chunk.getVerticesCoordinatesData()) {
                back.add(value);
            }
        }
        assertEquals(expected.length, back.size());
        for (var i = 0; i < expected.length; i++) {
            assertEquals(expected[i], back.get(i), POSITION_ERROR);
        }
        verify(listener).onWriteEnd(any(SPZWriter.class));
    }

    /**
     * Checks that a source without points gives a valid file with no splats.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenNoPoints_writesEmptyFile() throws Exception {
        final var file = tempDir.resolve("out.spz").toFile();

        new SPZWriter(createReader(), file).write();

        final var bytes = gunzip(file);
        assertEquals(HEADER, bytes.length);
        assertEquals(0, ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).getInt(2 * 4));
        assertEquals(SMALL_FRACTIONAL_BITS, bytes[HEADER - 3]);
    }

    /**
     * Checks that a stream is flushed but not closed and holds a gzip stream.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenStream_flushesButDoesNotClose() throws Exception {
        final var out = mock(OutputStream.class);
        final var chunk = splats(new float[]{0.0f, 0.0f, 0.0f}, 0);

        new SPZWriter(createReader(chunk), out).write();

        verify(out, never()).close();
        verify(out, atLeastOnce()).flush();
    }

    /**
     * Checks that the origin of the point cloud source is not added but the one that is set is.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenOriginSet_addsOrigin() throws Exception {
        final var chunk = splats(new float[]{1.0f, 2.0f, 3.0f}, 0);
        final var file = tempDir.resolve("out.spz").toFile();
        final var writer = new SPZWriter(createReader(chunk), file);
        writer.setOrigin(ORIGIN_X, ORIGIN_Y, ORIGIN_Z);

        writer.write();

        final var bytes = gunzip(file);
        assertEquals(11.0f * 4096, fixed(bytes, HEADER), 1.0f);
        assertEquals(-22.0f * 4096, fixed(bytes, HEADER + AXES), 1.0f);
        assertEquals(-33.0f * 4096, fixed(bytes, HEADER + 2 * AXES), 1.0f);
    }

    /**
     * Checks that more than 2^31 - 1 splats are rejected.
     *
     * @throws Exception if something fails.
     */
    @Test
    void writeHeader_whenTooManySplats_throwsGeometryDataException() throws Exception {
        final var writer = new SPZWriter(mock(GeometryReader.class), new ByteArrayOutputStream());
        final var summary = mock(PointCloudWriter.Summary.class);
        when(summary.getPointCount()).thenReturn(Integer.MAX_VALUE + 1L);

        assertThrows(GeometryDataException.class, () -> writer.writeHeader(new ByteArrayOutputStream(), summary));
    }

    /**
     * Checks that the output file cannot be the file that the loader reads.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenOutputIsReaderFile_throwsIOException() throws Exception {
        final var file = tempDir.resolve("same.spz").toFile();
        final var reader = new SPZReader(touch(file));
        final var writer = new SPZWriter(reader, file);

        assertThrows(IOException.class, writer::write);
    }

    /**
     * Gets the versions and the degrees of the harmonics.
     *
     * @return arguments.
     */
    private static Stream<Arguments> versionsAndDegrees() {
        final var result = new ArrayList<Arguments>();
        for (final var version : SPZWriter.SPZVersion.values()) {
            for (var degree = 0; degree <= MAX_DEGREE; degree++) {
                result.add(Arguments.of(version, degree));
            }
        }
        return result.stream();
    }

    /**
     * Gets the largest coordinate, the origin and the expected fractional bits.
     *
     * @return arguments.
     */
    private static Stream<Arguments> bounds() {
        return Stream.of(
                Arguments.of(SMALL_EXTENT, 0.0, SMALL_FRACTIONAL_BITS),
                Arguments.of(MEDIUM_EXTENT, 0.0, MEDIUM_BITS),
                Arguments.of(LARGE_EXTENT, 0.0, LARGE_BITS),
                Arguments.of(1.0f, HUGE_ORIGIN, HUGE_BITS),
                Arguments.of(HALF, ORIGIN_Z, SMALL_FRACTIONAL_BITS));
    }

    /**
     * Creates a chunk of splats with the attributes of the given degree and zero values.
     *
     * @param coordinates coordinates of the splats.
     * @param degree      degree of the harmonics.
     * @return chunk with {@code f_dc}, scales, rotations (identity), opacity and harmonics.
     */
    private static DataChunk splats(final float[] coordinates, final int degree) {
        final var count = coordinates.length / AXES;
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(coordinates.clone());
        chunk.setPrimitiveType(PrimitiveType.POINTS);
        for (var i = 0; i < AXES; i++) {
            setAttribute(chunk, GaussianSplats.dcName(i), new float[count]);
            setAttribute(chunk, GaussianSplats.scaleName(i), new float[count]);
        }
        setAttribute(chunk, GaussianSplats.OPACITY, new float[count]);
        for (var i = 0; i < QUATERNION; i++) {
            final var values = new float[count];
            if (i == 0) {
                Arrays.fill(values, 1.0f);
            }
            setAttribute(chunk, GaussianSplats.rotName(i), values);
        }
        for (var i = 0; i < GaussianSplats.harmonicsOf(degree); i++) {
            setAttribute(chunk, GaussianSplats.restName(i), new float[count]);
        }
        return chunk;
    }

    /**
     * Creates random splats.
     *
     * @param degree degree of the harmonics.
     * @return chunk.
     */
    private static DataChunk randomSplats(final int degree) {
        final var randomizer = new UniformRandomizer(new Random(SEED));
        final var coordinates = new float[RANDOM_COUNT * AXES];
        for (var i = 0; i < coordinates.length; i++) {
            coordinates[i] = randomizer.nextFloat(-EXTENT, EXTENT);
        }
        final var chunk = splats(coordinates, degree);
        for (var i = 0; i < AXES; i++) {
            fill(randomizer, values(chunk, GaussianSplats.dcName(i)), DC_RANGE);
            fill(randomizer, values(chunk, GaussianSplats.scaleName(i)), SCALE_RANGE);
        }
        fill(randomizer, values(chunk, GaussianSplats.OPACITY), OPACITY_RANGE);
        for (var i = 0; i < QUATERNION; i++) {
            fill(randomizer, values(chunk, GaussianSplats.rotName(i)), 1.0f);
        }
        for (var i = 0; i < GaussianSplats.harmonicsOf(degree); i++) {
            fill(randomizer, values(chunk, GaussianSplats.restName(i)), HARMONICS_RANGE);
        }
        final var q = new float[QUATERNION];
        for (var s = 0; s < RANDOM_COUNT; s++) {
            for (var i = 0; i < QUATERNION; i++) {
                q[i] = values(chunk, GaussianSplats.rotName(i))[s];
            }
            GaussianSplats.normalize(q);
            for (var i = 0; i < QUATERNION; i++) {
                values(chunk, GaussianSplats.rotName(i))[s] = q[i];
            }
        }
        return chunk;
    }

    /**
     * Fills an array with random values.
     *
     * @param randomizer randomizer.
     * @param array      array to fill.
     * @param range      magnitude of the values.
     */
    private static void fill(final UniformRandomizer randomizer, final float[] array, final float range) {
        for (var i = 0; i < array.length; i++) {
            array[i] = randomizer.nextFloat(-range, range);
        }
    }

    /**
     * Replaces or adds an attribute of a chunk.
     *
     * @param chunk  chunk.
     * @param name   name of the attribute.
     * @param values values, one for each splat.
     */
    private static void setAttribute(final DataChunk chunk, final String name, final float[] values) {
        chunk.removeVertexAttribute(name);
        chunk.addVertexAttribute(new VertexAttribute(name, 1, values));
    }

    /**
     * Gets the values of an attribute.
     *
     * @param chunk chunk.
     * @param name  name of the attribute.
     * @return values.
     */
    private static float[] values(final DataChunk chunk, final String name) {
        return chunk.getVertexAttribute(name).getValues();
    }

    /**
     * Checks that the rotations of two chunks are the same rotation, which is also true for opposite quaternions.
     *
     * @param expected chunk with the original rotations.
     * @param actual   chunk that has been read.
     * @param error    tolerance of the cosine of the angle between them.
     */
    private static void assertRotations(final DataChunk expected, final DataChunk actual, final double error) {
        for (var s = 0; s < RANDOM_COUNT; s++) {
            var dot = 0.0;
            var norm = 0.0;
            for (var i = 0; i < QUATERNION; i++) {
                final var read = values(actual, GaussianSplats.rotName(i))[s];
                dot += (double) values(expected, GaussianSplats.rotName(i))[s] * read;
                norm += (double) read * read;
            }
            assertEquals(1.0, Math.abs(dot) / Math.sqrt(norm), error);
        }
    }

    /**
     * Checks the harmonics that are written, and that the others are not there.
     *
     * @param expected chunk with the original harmonics.
     * @param actual   chunk that has been read.
     * @param degree   degree of the source.
     * @param written  degree that was written.
     */
    private static void assertHarmonics(final DataChunk expected, final DataChunk actual, final int degree,
                                        final int written) {
        final var perChannel = (degree + 1) * (degree + 1) - 1;
        final var writtenPerChannel = (written + 1) * (written + 1) - 1;
        for (var channel = 0; channel < AXES; channel++) {
            for (var j = 0; j < writtenPerChannel; j++) {
                final var want = values(expected, GaussianSplats.restName(channel * perChannel + j));
                final var got = values(actual, GaussianSplats.restName(channel * writtenPerChannel + j));
                assertArrayEquals(want, got, j < DEGREE_1_CHANNEL ? DEGREE_1_ERROR : HARMONICS_ERROR);
            }
        }
        assertEquals(GaussianSplats.harmonicsOf(written) > 0,
                actual.getVertexAttribute(GaussianSplats.restName(0)) != null);
        assertNull(actual.getVertexAttribute(GaussianSplats.restName(GaussianSplats.harmonicsOf(written))));
    }

    /**
     * Reads a signed 24 bit little endian number.
     *
     * @param bytes  bytes.
     * @param offset position of the first byte.
     * @return signed value.
     */
    private static int fixed(final byte[] bytes, final int offset) {
        final var bits = (bytes[offset] & BYTE_MASK) | ((bytes[offset + 1] & BYTE_MASK) << BYTE_BITS)
                | ((bytes[offset + 2] & BYTE_MASK) << (2 * BYTE_BITS));
        return bits << BYTE_BITS >> BYTE_BITS;
    }

    /**
     * Creates an empty file.
     *
     * @param file file.
     * @return the same file.
     * @throws IOException if it cannot be created.
     */
    private static File touch(final File file) throws IOException {
        Files.write(file.toPath(), new byte[0]);
        return file;
    }

    /**
     * Decompresses a gzip file.
     *
     * @param file file.
     * @return decompressed bytes.
     * @throws IOException if it cannot be read or it is not gzip.
     */
    private static byte[] gunzip(final File file) throws IOException {
        try (var in = new GZIPInputStream(Files.newInputStream(file.toPath()))) {
            return in.readAllBytes();
        }
    }

    /**
     * Creates a loader that returns the given chunks.
     *
     * @param chunks chunks to be returned.
     * @return mocked loader.
     * @throws Exception if something fails.
     */
    private static GeometryReader createReader(final DataChunk... chunks) throws Exception {
        final var reader = mock(GeometryReader.class,
                withSettings().useConstructor().defaultAnswer(CALLS_REAL_METHODS));
        doReturn(true).when(reader).isReady();
        final var iterator = mock(DataChunkIterator.class);
        final var index = new int[1];
        when(iterator.hasNext()).thenAnswer(invocation -> index[0] < chunks.length);
        when(iterator.next()).thenAnswer(invocation -> chunks[index[0]++]);
        doReturn(iterator).when(reader).read();
        return reader;
    }

    /**
     * Reads all the chunks of a loader and closes it.
     *
     * @param reader loader.
     * @return chunks.
     * @throws Exception if something fails.
     */
    private static List<DataChunk> readAll(final SPZReader reader) throws Exception {
        final var chunks = new ArrayList<DataChunk>();
        final var iterator = reader.read();
        while (iterator.hasNext()) {
            chunks.add(iterator.next());
        }
        reader.close();
        return chunks;
    }
}
