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
package com.irurueta.geometry.io.internal.splat;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests {@link GaussianSplats}.
 */
class GaussianSplatsTest {

    /**
     * Tolerance of float comparisons.
     */
    private static final float EPS = 1e-5f;

    /**
     * Tolerance of the quaternion encodings (9 bits).
     */
    private static final float QUATERNION_EPS = 2e-3f;

    /**
     * Tolerance of the first three encoding (8 bits).
     */
    private static final float FIRST_THREE_EPS = 1e-2f;

    /**
     * Number of values of a byte.
     */
    private static final int BYTE_VALUES = 256;

    /**
     * Largest byte.
     */
    private static final int BYTE_MAX = 255;

    /**
     * Number of components of a quaternion.
     */
    private static final int QUATERNION_LENGTH = 4;

    /**
     * Number of coefficients of each channel of the harmonics of degree 4.
     */
    private static final int PER_CHANNEL = 24;

    /**
     * Number of {@code f_rest} values of degree 4.
     */
    private static final int REST_COUNT = 72;

    /**
     * One half.
     */
    private static final double HALF = 0.5;

    /**
     * One half as a float.
     */
    private static final float HALF_F = 0.5f;

    /**
     * Argument of a logarithm.
     */
    private static final double THREE = 3.0;

    /**
     * Argument of a logarithm.
     */
    private static final double FOUR = 4.0;

    /**
     * Three quarters.
     */
    private static final double THREE_QUARTERS = 0.75;

    /**
     * Four fifths.
     */
    private static final double FOUR_FIFTHS = 0.8;

    /**
     * Log scale of the byte 0 of a SPZ scale.
     */
    private static final float MIN_SCALE_LOG = -10.0f;

    /**
     * Value far below the range of the encodings.
     */
    private static final float FAR_NEGATIVE = -100.0f;

    /**
     * Value far above the range of the encodings.
     */
    private static final float FAR_POSITIVE = 100.0f;

    /**
     * Coarse tolerance of float comparisons.
     */
    private static final float COARSE_EPS = 0.01f;

    /**
     * Middle value of a byte.
     */
    private static final int BYTE_MID = 128;

    /**
     * Number of colour channels.
     */
    private static final int RGB_CHANNELS = 3;

    /**
     * Index of the last rotation attribute.
     */
    private static final int ROT_INDEX_Z = 3;

    /**
     * Index of an {@code f_rest} attribute.
     */
    private static final int REST_INDEX = 44;

    /**
     * Shift that leaves the 2 high bits of a packed quaternion.
     */
    private static final int TOP_SHIFT = 30;

    /**
     * Mask of the 30 low bits of a packed quaternion.
     */
    private static final int LOW_MASK = 0x3FFFFFFF;

    /**
     * Number of harmonics that matches no degree.
     */
    private static final int NOT_A_SIZE = 10;

    /**
     * Negative number of harmonics.
     */
    private static final int NEGATIVE_SIZE = -3;

    /**
     * Degree over the largest one.
     */
    private static final int TOO_HIGH_DEGREE = 5;

    /**
     * Harmonics degree 3.
     */
    private static final int DEGREE_3 = 3;

    /**
     * Harmonics degree 4.
     */
    private static final int DEGREE_4 = 4;

    /**
     * Bits kept of the harmonics of degree 1.
     */
    private static final int FIRST_DEGREE_BITS = 5;

    /**
     * Bits kept of the harmonics of degrees 2 to 4.
     */
    private static final int OTHER_DEGREE_BITS = 4;

    /**
     * Bits of a whole byte of harmonics.
     */
    private static final int FULL_BITS = 8;

    /**
     * Number of bits of a fixed point position.
     */
    private static final int FIXED_BITS = 24;

    /**
     * Fixed point value of a tie of 1.5 steps.
     */
    private static final int TWO = 2;

    /**
     * Mask of the 24 bits of a fixed point position.
     */
    private static final int FIXED_MASK = (1 << FIXED_BITS) - 1;

    /**
     * Fixed point value that a tie of 2.5 steps is rounded to, away from zero.
     */
    private static final int TIE_UP = 3;

    /**
     * Number of steps of the tie that is rounded to {@link #TIE_UP}.
     */
    private static final float TIE_UP_VALUE = 2.5f;

    /**
     * Byte that encodes a harmonic of zero.
     */
    private static final int HARMONIC_ZERO = 128;

    /**
     * Few bits of harmonics.
     */
    private static final int LOW_BITS = 4;

    /**
     * Bits of harmonics that keep the middle value.
     */
    private static final int MID_BITS = 5;

    /**
     * Size of a bucket of 4 bits inside a byte.
     */
    private static final int BUCKET = 16;

    /**
     * Magnitude of a harmonic far above the range.
     */
    private static final float FAR_HARMONIC = 5.0f;

    /**
     * Minus two.
     */
    private static final float MINUS_TWO = -2.0f;

    /**
     * Half float 1.0.
     */
    private static final int HALF_ONE = 0x3C00;

    /**
     * Half float -2.0.
     */
    private static final int HALF_MINUS_TWO = 0xC000;

    /**
     * Half float 0.5.
     */
    private static final int HALF_HALF = 0x3800;

    /**
     * Half float infinity.
     */
    private static final int HALF_INFINITY = 0x7C00;

    /**
     * Fractional bits of the fixed point positions.
     */
    private static final int FRACTIONAL_BITS = 12;

    /**
     * Fixed point 1.0 with 12 fractional bits.
     */
    private static final int FIXED_ONE = 4096;

    /**
     * Fixed point -1.0 with 12 fractional bits as 24 bits.
     */
    private static final int FIXED_MINUS_ONE = 0xFFF000;

    /**
     * Largest fixed point value as 24 bits.
     */
    private static final int FIXED_LARGEST = 0x7FFFFF;

    /**
     * Smallest fixed point value as 24 bits.
     */
    private static final int FIXED_SMALLEST = 0x800000;

    /**
     * Value that does not fit a fixed point position.
     */
    private static final float HUGE_VALUE = 1e9f;

    /**
     * Fractional bits for a bound that does not fit 12.
     */
    private static final int REDUCED_BITS = 11;

    /**
     * Largest bound that keeps 12 fractional bits.
     */
    private static final double BOUND_FITS = 2047.0;

    /**
     * Bound that needs 11 fractional bits.
     */
    private static final double BOUND_REDUCES = 3000.0;

    /**
     * Bound that leaves no fractional bits.
     */
    private static final double BOUND_NO_BITS = 1e7;

    /**
     * Bound far above the range.
     */
    private static final double BOUND_HUGE = 1e12;

    /**
     * Verifies the names of the attributes.
     */
    @Test
    void names_whenIndexGiven_returnPlyNames() {
        assertEquals("f_dc_1", GaussianSplats.dcName(1));
        assertEquals("f_rest_44", GaussianSplats.restName(REST_INDEX));
        assertEquals("scale_2", GaussianSplats.scaleName(2));
        assertEquals("rot_3", GaussianSplats.rotName(ROT_INDEX_Z));
        assertEquals("opacity", GaussianSplats.OPACITY);
    }

    /**
     * Verifies logit and sigmoid are inverse of each other and give known values.
     */
    @Test
    void logitAndSigmoid_whenKnownValues_matchFormulas() {
        assertEquals(0.0f, GaussianSplats.logit(HALF), EPS);
        assertEquals(Math.log(THREE), GaussianSplats.logit(THREE_QUARTERS), EPS);
        assertEquals(HALF, GaussianSplats.sigmoid(0.0), EPS);
        assertEquals(FOUR_FIFTHS, GaussianSplats.sigmoid(Math.log(FOUR)), EPS);
    }

    /**
     * Verifies that every alpha byte survives a round trip, including the limits.
     */
    @Test
    void alpha_whenEveryByte_roundTrips() {
        for (var b = 0; b < BYTE_VALUES; b++) {
            final var logit = GaussianSplats.alphaToLogit(b);
            assertTrue(Float.isFinite(logit));
            assertEquals(b, GaussianSplats.logitToAlpha(logit));
        }
        assertEquals(GaussianSplats.logit(GaussianSplats.MIN_ALPHA), GaussianSplats.alphaToLogit(0), 0.0f);
        assertEquals(GaussianSplats.logit(GaussianSplats.MAX_ALPHA), GaussianSplats.alphaToLogit(BYTE_MAX), 0.0f);
    }

    /**
     * Verifies that infinite logits are clamped to bytes.
     */
    @Test
    void logitToAlpha_whenInfinite_clamps() {
        assertEquals(0, GaussianSplats.logitToAlpha(Float.NEGATIVE_INFINITY));
        assertEquals(BYTE_MAX, GaussianSplats.logitToAlpha(Float.POSITIVE_INFINITY));
    }

    /**
     * Verifies the linear and logarithmic scales.
     */
    @Test
    void scale_whenKnownValues_matchFormulas() {
        assertEquals(0.0f, GaussianSplats.scaleToLog(1.0f), EPS);
        assertEquals(1.0f, GaussianSplats.scaleToLog((float) Math.E), EPS);
        assertEquals((float) Math.E, GaussianSplats.logToScale(1.0f), EPS);
        assertEquals((float) Math.log(Float.MIN_NORMAL), GaussianSplats.scaleToLog(0.0f), EPS);
    }

    /**
     * Verifies the SPZ scales for the 256 bytes.
     */
    @Test
    void spzScale_whenEveryByte_roundTrips() {
        assertEquals(MIN_SCALE_LOG, GaussianSplats.spzScaleToLog(0), 0.0f);
        assertEquals(255.0f / 16.0f - 10.0f, GaussianSplats.spzScaleToLog(BYTE_MAX), 0.0f);
        for (var b = 0; b < BYTE_VALUES; b++) {
            assertEquals(b, GaussianSplats.logToSpzScale(GaussianSplats.spzScaleToLog(b)));
        }
        assertEquals(0, GaussianSplats.logToSpzScale(FAR_NEGATIVE));
        assertEquals(BYTE_MAX, GaussianSplats.logToSpzScale(FAR_POSITIVE));
    }

    /**
     * Verifies the {@code .splat} colours for the 256 bytes.
     */
    @Test
    void splatColor_whenEveryByte_roundTrips() {
        assertEquals(0.0f, GaussianSplats.splatColorToDc(BYTE_VALUES / 2), COARSE_EPS);
        assertEquals(-0.5 / GaussianSplats.C0, GaussianSplats.splatColorToDc(0), EPS);
        for (var b = 0; b < BYTE_VALUES; b++) {
            assertEquals(b, GaussianSplats.dcToSplatColor(GaussianSplats.splatColorToDc(b)));
        }
        assertEquals(0, GaussianSplats.dcToSplatColor(FAR_NEGATIVE));
        assertEquals(BYTE_MAX, GaussianSplats.dcToSplatColor(FAR_POSITIVE));
    }

    /**
     * Verifies the SPZ colours for the 256 bytes.
     */
    @Test
    void spzColor_whenEveryByte_roundTrips() {
        assertEquals(-0.5f / 0.15f, GaussianSplats.spzColorToDc(0), EPS);
        assertEquals(0.5f / 0.15f, GaussianSplats.spzColorToDc(BYTE_MAX), EPS);
        for (var b = 0; b < BYTE_VALUES; b++) {
            assertEquals(b, GaussianSplats.dcToSpzColor(GaussianSplats.spzColorToDc(b)));
        }
        assertEquals(0, GaussianSplats.dcToSpzColor(FAR_NEGATIVE));
        assertEquals(BYTE_MAX, GaussianSplats.dcToSpzColor(FAR_POSITIVE));
    }

    /**
     * Verifies that a quaternion is normalised.
     */
    @Test
    void normalize_whenNotUnit_returnsUnit() {
        final var q = new float[]{2.0f, 0.0f, 0.0f, 0.0f};
        GaussianSplats.normalize(q);
        assertArrayEquals(new float[]{1.0f, 0.0f, 0.0f, 0.0f}, q, EPS);

        final var r = new float[]{1.0f, 1.0f, 1.0f, 1.0f};
        GaussianSplats.normalize(r);
        assertArrayEquals(new float[]{0.5f, 0.5f, 0.5f, 0.5f}, r, EPS);
    }

    /**
     * Verifies that a zero quaternion becomes the identity.
     */
    @Test
    void normalize_whenZero_returnsIdentity() {
        final var q = new float[QUATERNION_LENGTH];
        GaussianSplats.normalize(q);
        assertArrayEquals(new float[]{1.0f, 0.0f, 0.0f, 0.0f}, q, 0.0f);

        final var n = new float[]{Float.NaN, 0.0f, 0.0f, 0.0f};
        GaussianSplats.normalize(n);
        assertArrayEquals(new float[]{1.0f, 0.0f, 0.0f, 0.0f}, n, 0.0f);
    }

    /**
     * Verifies the {@code .splat} rotation bytes for the 256 values.
     */
    @Test
    void splatRotation_whenEveryByte_roundTrips() {
        assertEquals(-1.0f, GaussianSplats.splatRotationToComponent(0), 0.0f);
        assertEquals(0.0f, GaussianSplats.splatRotationToComponent(BYTE_MID), 0.0f);
        for (var b = 0; b < BYTE_VALUES; b++) {
            assertEquals(b, GaussianSplats.componentToSplatRotation(GaussianSplats.splatRotationToComponent(b)));
        }
        assertEquals(BYTE_MAX, GaussianSplats.componentToSplatRotation(1.0f));
    }

    /**
     * Verifies the SPZ rotation bytes of versions 1 and 2 for the 256 values.
     */
    @Test
    void firstThree_whenEveryByte_roundTrips() {
        assertEquals(-1.0f, GaussianSplats.firstThreeToComponent(0), EPS);
        assertEquals(1.0f, GaussianSplats.firstThreeToComponent(BYTE_MAX), EPS);
        for (var b = 0; b < BYTE_VALUES; b++) {
            assertEquals(b, GaussianSplats.componentToFirstThree(GaussianSplats.firstThreeToComponent(b)));
        }
    }

    /**
     * Verifies the first three encoding of a quaternion, with a negative w negated.
     */
    @Test
    void firstThree_whenQuaternion_roundTripsWithPositiveW() {
        final var q = new float[]{-0.5f, 0.5f, -0.5f, 0.5f};
        final var bytes = new int[RGB_CHANNELS];
        GaussianSplats.encodeFirstThree(q, bytes);
        final var out = new float[QUATERNION_LENGTH];
        GaussianSplats.decodeFirstThree(bytes[0], bytes[1], bytes[2], out);
        assertArrayEquals(new float[]{0.5f, -0.5f, 0.5f, -0.5f}, out, FIRST_THREE_EPS);

        final var zero = new int[RGB_CHANNELS];
        GaussianSplats.encodeFirstThree(new float[QUATERNION_LENGTH], zero);
        GaussianSplats.decodeFirstThree(zero[0], zero[1], zero[2], out);
        assertArrayEquals(new float[]{1.0f, 0.0f, 0.0f, 0.0f}, out, FIRST_THREE_EPS);
    }

    /**
     * Verifies the smallest three encoding with each component as the largest, positive and negative.
     */
    @Test
    void smallestThree_whenEachComponentIsLargest_roundTrips() {
        final var out = new float[QUATERNION_LENGTH];
        for (var largest = 0; largest < QUATERNION_LENGTH; largest++) {
            for (final var sign : new float[]{1.0f, -1.0f}) {
                final var q = new float[]{0.1f, -0.2f, 0.15f, -0.05f};
                q[largest] = sign * 0.9f;
                GaussianSplats.normalize(q);
                final var packed = GaussianSplats.encodeSmallestThree(q);
                GaussianSplats.decodeSmallestThree(packed, out);
                // the quaternion is negated when the largest component is negative
                final var expected = q.clone();
                if (sign < 0.0f) {
                    for (var i = 0; i < QUATERNION_LENGTH; i++) {
                        expected[i] = -expected[i];
                    }
                }
                assertArrayEquals(expected, out, QUATERNION_EPS);
                // the index of the largest, in x, y, z, w order, is in the 2 high bits
                assertEquals((largest + QUATERNION_LENGTH - 1) % QUATERNION_LENGTH, packed >>> TOP_SHIFT);
            }
        }
    }

    /**
     * Verifies the layout of the smallest three encoding with a known value.
     */
    @Test
    void smallestThree_whenIdentity_hasLargestWAndZeros() {
        final var packed = GaussianSplats.encodeSmallestThree(new float[]{1.0f, 0.0f, 0.0f, 0.0f});
        assertEquals(RGB_CHANNELS, packed >>> TOP_SHIFT);
        assertEquals(0, packed & LOW_MASK);
        final var out = new float[QUATERNION_LENGTH];
        GaussianSplats.decodeSmallestThree(packed, out);
        assertArrayEquals(new float[]{1.0f, 0.0f, 0.0f, 0.0f}, out, 0.0f);

        // x = sqrt(1/2) stored as magnitude 511 in the highest slot, w = sqrt(1/2) is the other nonzero
        final var half = (float) Math.sqrt(0.5);
        final var diagonal = GaussianSplats.encodeSmallestThree(new float[]{half, half, 0.0f, 0.0f});
        GaussianSplats.decodeSmallestThree(diagonal, out);
        assertArrayEquals(new float[]{half, half, 0.0f, 0.0f}, out, QUATERNION_EPS);
    }

    /**
     * Verifies that a zero quaternion is the identity in the smallest three encoding.
     */
    @Test
    void smallestThree_whenZeroQuaternion_isIdentity() {
        final var packed = GaussianSplats.encodeSmallestThree(new float[QUATERNION_LENGTH]);
        final var out = new float[QUATERNION_LENGTH];
        GaussianSplats.decodeSmallestThree(packed, out);
        assertArrayEquals(new float[]{1.0f, 0.0f, 0.0f, 0.0f}, out, 0.0f);
    }

    /**
     * Verifies that the encoders do not modify their input.
     */
    @Test
    void encoders_whenCalled_doNotModifyInput() {
        final var q = new float[]{2.0f, 0.0f, 0.0f, 0.0f};
        GaussianSplats.encodeSmallestThree(q);
        GaussianSplats.encodeFirstThree(q, new int[RGB_CHANNELS]);
        assertArrayEquals(new float[]{2.0f, 0.0f, 0.0f, 0.0f}, q, 0.0f);
    }

    /**
     * Verifies that the quaternion axes flip is its own inverse.
     */
    @Test
    void flipQuaternionAxes_whenAppliedTwice_returnsOriginal() {
        final var q = new float[]{0.1f, 0.2f, 0.3f, 0.4f};
        GaussianSplats.flipQuaternionAxes(q);
        assertArrayEquals(new float[]{0.1f, 0.2f, -0.3f, -0.4f}, q, 0.0f);
        GaussianSplats.flipQuaternionAxes(q);
        assertArrayEquals(new float[]{0.1f, 0.2f, 0.3f, 0.4f}, q, 0.0f);
    }

    /**
     * Verifies the number of harmonics of each degree and its inverse.
     */
    @Test
    void harmonicsOfAndDegreeOf_whenEveryDegree_areInverse() {
        final var expected = new int[]{0, 9, 24, 45, 72};
        for (var degree = 0; degree < expected.length; degree++) {
            assertEquals(expected[degree], GaussianSplats.harmonicsOf(degree));
            assertEquals(degree, GaussianSplats.degreeOf(expected[degree]));
        }
        assertEquals(-1, GaussianSplats.degreeOf(NOT_A_SIZE));
        assertEquals(-1, GaussianSplats.degreeOf(NEGATIVE_SIZE));
        assertThrows(IllegalArgumentException.class, () -> GaussianSplats.harmonicsOf(-1));
        assertThrows(IllegalArgumentException.class, () -> GaussianSplats.harmonicsOf(TOO_HIGH_DEGREE));
    }

    /**
     * Verifies the bits kept of the harmonics.
     */
    @Test
    void harmonicBits_whenDegree_returnsBits() {
        assertEquals(FIRST_DEGREE_BITS, GaussianSplats.harmonicBits(1));
        assertEquals(OTHER_DEGREE_BITS, GaussianSplats.harmonicBits(2));
        assertEquals(OTHER_DEGREE_BITS, GaussianSplats.harmonicBits(DEGREE_3));
        assertEquals(OTHER_DEGREE_BITS, GaussianSplats.harmonicBits(DEGREE_4));
    }

    /**
     * Verifies that the 256 bytes of harmonics survive with 8 bits and that fewer bits give multiples of the bucket.
     */
    @Test
    void harmonics_whenEveryByte_roundTripsAndQuantises() {
        for (var b = 0; b < BYTE_VALUES; b++) {
            final var value = GaussianSplats.harmonicToValue(b);
            assertEquals(b, GaussianSplats.valueToHarmonic(value, FULL_BITS));
            // with 4 bits the result is a multiple of 16 and a stable value
            final var q = GaussianSplats.valueToHarmonic(value, 4);
            // the top bucket is clamped to 255
            assertEquals(0, q == BYTE_MAX ? 0 : q % BUCKET);
            assertEquals(q, GaussianSplats.valueToHarmonic(GaussianSplats.harmonicToValue(q), LOW_BITS));
        }
        assertEquals(BYTE_MID, GaussianSplats.valueToHarmonic(0.0f, MID_BITS));
        assertEquals(0, GaussianSplats.valueToHarmonic(-FAR_HARMONIC, LOW_BITS));
        assertEquals(BYTE_MAX, GaussianSplats.valueToHarmonic(FAR_HARMONIC, MID_BITS));
        assertEquals(0.0f, GaussianSplats.harmonicToValue(BYTE_MID), 0.0f);
        assertEquals(-1.0f, GaussianSplats.harmonicToValue(0), 0.0f);
    }

    /**
     * Verifies that the orders of the harmonics are inverse and match the layout of the formats.
     */
    @Test
    void harmonicIndices_whenEveryIndex_areInverse() {
        // SPZ: coefficient 0 of red, green, blue, then coefficient 1 ...
        assertEquals(0, GaussianSplats.plyToSpzIndex(0, PER_CHANNEL));
        assertEquals(1, GaussianSplats.plyToSpzIndex(PER_CHANNEL, PER_CHANNEL));
        assertEquals(2, GaussianSplats.plyToSpzIndex(2 * PER_CHANNEL, PER_CHANNEL));
        assertEquals(RGB_CHANNELS, GaussianSplats.plyToSpzIndex(1, PER_CHANNEL));
        for (var i = 0; i < REST_COUNT; i++) {
            final var spz = GaussianSplats.plyToSpzIndex(i, PER_CHANNEL);
            assertEquals(i, GaussianSplats.spzToPlyIndex(spz, PER_CHANNEL));
        }
    }

    /**
     * Verifies the signs of the harmonics against the table of the mapping, and that applied twice give 1.
     */
    @Test
    void harmonicSign_whenEveryCoefficient_matchesAxisFactors() {
        // factors y, z, x, xy, yz, 1, xz, 1, y, xyz, y, z, x, z, x, xy, yz, xy, yz, 1, xz, 1, xz, y
        // with x = 1, y = z = -1
        final var x = 1.0f;
        final var y = -1.0f;
        final var z = -1.0f;
        final var expected = new float[]{y, z, x, x * y, y * z, 1.0f, x * z, 1.0f, y, x * y * z, y, z, x, z, x,
                x * y, y * z, x * y, y * z, 1.0f, x * z, 1.0f, x * z, y};
        for (var i = 0; i < expected.length; i++) {
            assertEquals(expected[i], GaussianSplats.harmonicSign(i), 0.0f);
            assertEquals(1.0f, GaussianSplats.harmonicSign(i) * GaussianSplats.harmonicSign(i), 0.0f);
        }
    }

    /**
     * Verifies the conversion of half floats.
     */
    @Test
    void halfFloats_whenKnownValues_convert() {
        assertEquals(1.0f, GaussianSplats.halfToFloat(HALF_ONE), 0.0f);
        assertEquals(MINUS_TWO, GaussianSplats.halfToFloat(HALF_MINUS_TWO), 0.0f);
        assertEquals(HALF_F, GaussianSplats.halfToFloat(HALF_HALF), 0.0f);
        assertEquals(HALF_ONE, GaussianSplats.floatToHalf(1.0f));
        assertEquals(HALF_MINUS_TWO, GaussianSplats.floatToHalf(MINUS_TWO));
        assertEquals(HALF_INFINITY, GaussianSplats.floatToHalf(Float.POSITIVE_INFINITY));
    }

    /**
     * Verifies that ties are rounded away from zero, as the reference SPZ library does ({@code std::round}).
     */
    @Test
    void floatToFixed_whenTies_roundsAwayFromZero() {
        final var step = 1.0f / (1 << FRACTIONAL_BITS);

        assertEquals(1, GaussianSplats.floatToFixed(0.5f * step, FRACTIONAL_BITS));
        assertEquals(FIXED_MASK & -1, GaussianSplats.floatToFixed(-0.5f * step, FRACTIONAL_BITS));
        assertEquals(TWO, GaussianSplats.floatToFixed(1.5f * step, FRACTIONAL_BITS));
        assertEquals(FIXED_MASK & -TWO, GaussianSplats.floatToFixed(-1.5f * step, FRACTIONAL_BITS));
        assertEquals(TIE_UP, GaussianSplats.floatToFixed(TIE_UP_VALUE * step, FRACTIONAL_BITS));
        assertEquals(FIXED_MASK & -TIE_UP, GaussianSplats.floatToFixed(-TIE_UP_VALUE * step, FRACTIONAL_BITS));
    }

    /**
     * Verifies that a harmonic that falls between two byte values is rounded away from zero before the offset.
     */
    @Test
    void valueToHarmonic_whenTies_roundsAwayFromZero() {
        assertEquals(HARMONIC_ZERO + TIE_UP, GaussianSplats.valueToHarmonic(TIE_UP_VALUE / HARMONIC_ZERO, FULL_BITS));
        assertEquals(HARMONIC_ZERO - TIE_UP, GaussianSplats.valueToHarmonic(-TIE_UP_VALUE / HARMONIC_ZERO, FULL_BITS));
    }

    /**
     * Verifies the fixed point positions.
     */
    @Test
    void fixedPoint_whenKnownValues_convert() {
        assertEquals(1.0f, GaussianSplats.fixedToFloat(FIXED_ONE, FRACTIONAL_BITS), 0.0f);
        assertEquals(-1.0f, GaussianSplats.fixedToFloat(FIXED_MINUS_ONE, FRACTIONAL_BITS), 0.0f);
        assertEquals(FIXED_MINUS_ONE, GaussianSplats.floatToFixed(-1.0f, FRACTIONAL_BITS));
        assertEquals(FIXED_ONE, GaussianSplats.floatToFixed(1.0f, FRACTIONAL_BITS));
        assertEquals(FIXED_LARGEST, GaussianSplats.floatToFixed(HUGE_VALUE, FRACTIONAL_BITS));
        assertEquals(FIXED_SMALLEST, GaussianSplats.floatToFixed(-HUGE_VALUE, FRACTIONAL_BITS));
        assertEquals(HALF_F,
                GaussianSplats.fixedToFloat(GaussianSplats.floatToFixed(HALF_F, FRACTIONAL_BITS), FRACTIONAL_BITS),
                0.0f);
    }

    /**
     * Verifies the number of fractional bits for different bounds.
     */
    @Test
    void fractionalBitsFor_whenBounds_returnsFewerBitsWhenNeeded() {
        assertEquals(FRACTIONAL_BITS, GaussianSplats.fractionalBitsFor(1.0));
        assertEquals(FRACTIONAL_BITS, GaussianSplats.fractionalBitsFor(BOUND_FITS));
        assertEquals(REDUCED_BITS, GaussianSplats.fractionalBitsFor(BOUND_REDUCES));
        assertEquals(0, GaussianSplats.fractionalBitsFor(BOUND_NO_BITS));
        assertEquals(0, GaussianSplats.fractionalBitsFor(BOUND_HUGE));
    }
}
