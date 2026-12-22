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

/**
 * Names of the attributes and conversions of Gaussian splats between the encodings of the formats (3DGS PLY, {@code .splat}
 * and SPZ). The convention of the library is that of the 3DGS PLY: log scales, {@code f_dc} colours, logit opacities,
 * quaternions as {@code w, x, y, z} and harmonics as {@code f_rest} (all of red, then green, then blue).
 * All the methods work over primitives, because loaders and writers call them for every splat.
 * <p>
 * The quaternion helpers are written here instead of using {@code Quaternion} (irurueta-geometry): that class holds
 * {@code double} values, so each splat would need an object and conversions from and to {@code float} in a hot path,
 * and it has none of the byte encodings of {@code .splat} and SPZ (first three and smallest three components).
 */
public final class GaussianSplats {

    /**
     * Zeroth degree spherical harmonic constant, used to convert {@code f_dc} to a colour.
     */
    public static final double C0 = 0.28209479177387814;

    /**
     * Name of the opacity attribute (logit).
     */
    public static final String OPACITY = "opacity";

    /**
     * Number of components of a scale.
     */
    public static final int SCALE_COMPONENTS = 3;

    /**
     * Number of components of a quaternion.
     */
    public static final int QUATERNION_COMPONENTS = 4;

    /**
     * Number of colour channels.
     */
    public static final int CHANNELS = 3;

    /**
     * Maximum degree of the harmonics.
     */
    public static final int MAX_DEGREE = 4;

    /**
     * Alpha (0 to 1) read for a stored byte of 0, which would give an infinite logit. Written back it gives byte 0.
     */
    static final double MIN_ALPHA = 0.25 / 255.0;

    /**
     * Alpha (0 to 1) read for a stored byte of 255, which would give an infinite logit. Written back it gives byte 255.
     */
    static final double MAX_ALPHA = 254.75 / 255.0;

    /**
     * Prefix of the names of the {@code f_dc} attributes.
     */
    private static final String DC_PREFIX = "f_dc_";

    /**
     * Prefix of the names of the {@code f_rest} attributes.
     */
    private static final String REST_PREFIX = "f_rest_";

    /**
     * Prefix of the names of the scale attributes.
     */
    private static final String SCALE_PREFIX = "scale_";

    /**
     * Prefix of the names of the rotation attributes.
     */
    private static final String ROT_PREFIX = "rot_";

    /**
     * One half.
     */
    private static final double HALF = 0.5;

    /**
     * Index of the z component of a quaternion stored as w, x, y, z.
     */
    private static final int QZ = 3;

    /**
     * Largest value of a byte.
     */
    private static final int BYTE_MAX = 255;

    /**
     * Half of the range of a byte, used by the symmetric encodings.
     */
    private static final int BYTE_HALF = 128;

    /**
     * Scale that maps the range of the first three components of a quaternion to a byte.
     */
    private static final double FIRST_THREE_SCALE = 127.5;

    /**
     * Offset of the SPZ scales.
     */
    private static final double SPZ_SCALE_OFFSET = 10.0;

    /**
     * Resolution of the SPZ scales (values for each unit of the logarithm).
     */
    private static final double SPZ_SCALE_STEPS = 16.0;

    /**
     * Factor of the SPZ colours.
     */
    private static final double SPZ_COLOR_SCALE = 0.15;

    /**
     * Number of bits of a component of the smallest three encoding.
     */
    private static final int COMPONENT_BITS = 10;

    /**
     * Mask of the magnitude of a component of the smallest three encoding.
     */
    private static final int MAGNITUDE_MASK = (1 << (COMPONENT_BITS - 1)) - 1;

    /**
     * Position of the sign bit inside a component of the smallest three encoding.
     */
    private static final int SIGN_BIT = COMPONENT_BITS - 1;

    /**
     * Position of the index of the largest component in the smallest three encoding.
     */
    private static final int INDEX_SHIFT = 30;

    /**
     * Number of values of the SPZ quaternion order (x, y, z, w).
     */
    private static final int SPZ_ORDER = 4;

    /**
     * Bits of the harmonics of degree 1.
     */
    private static final int DEGREE_1_BITS = 5;

    /**
     * Bits of the harmonics of degrees above 1.
     */
    private static final int OTHER_DEGREE_BITS = 4;

    /**
     * Bits of a byte.
     */
    private static final int BYTE_BITS = 8;

    /**
     * Number of bits of a fixed point position.
     */
    private static final int FIXED_BITS = 24;

    /**
     * Largest magnitude of a fixed point position.
     */
    private static final int FIXED_MAX = (1 << (FIXED_BITS - 1)) - 1;

    /**
     * Largest number of fractional bits the writer uses.
     */
    private static final int MAX_FRACTIONAL_BITS = 12;

    /**
     * Mask of the 16 bits of a half float.
     */
    private static final int HALF_MASK = 0xFFFF;

    /**
     * Sign factors that change the harmonics from RUB to RDF, by the index of the coefficient inside a channel.
     */
    private static final float[] HARMONIC_SIGNS = {
        -1, -1, 1,
        -1, 1, 1, -1, 1,
        -1, 1, -1, -1, 1, -1, 1,
        -1, 1, -1, 1, 1, -1, 1, -1, -1};

    /**
     * Constructor.
     */
    private GaussianSplats() {
    }

    /**
     * Gets the name of an {@code f_dc} attribute.
     *
     * @param index channel, 0 to 2.
     * @return name.
     */
    public static String dcName(final int index) {
        return DC_PREFIX + index;
    }

    /**
     * Gets the name of an {@code f_rest} attribute.
     *
     * @param index index, 0 to 71 at most.
     * @return name.
     */
    public static String restName(final int index) {
        return REST_PREFIX + index;
    }

    /**
     * Gets the name of a scale attribute.
     *
     * @param index axis, 0 to 2.
     * @return name.
     */
    public static String scaleName(final int index) {
        return SCALE_PREFIX + index;
    }

    /**
     * Gets the name of a rotation attribute.
     *
     * @param index component, 0 to 3 (w, x, y, z).
     * @return name.
     */
    public static String rotName(final int index) {
        return ROT_PREFIX + index;
    }

    /**
     * Computes the sigmoid.
     *
     * @param x value.
     * @return {@code 1 / (1 + exp(-x))}.
     */
    public static double sigmoid(final double x) {
        return 1.0 / (1.0 + Math.exp(-x));
    }

    /**
     * Converts a stored byte alpha to a logit. The values 0 and 255 are read as {@link #MIN_ALPHA} and
     * {@link #MAX_ALPHA}, because their logit is infinite.
     *
     * @param value byte, 0 to 255.
     * @return logit.
     */
    public static float alphaToLogit(final int value) {
        if (value <= 0) {
            return logit(MIN_ALPHA);
        }
        if (value >= BYTE_MAX) {
            return logit(MAX_ALPHA);
        }
        return logit(value / (double) BYTE_MAX);
    }

    /**
     * Converts a logit to a stored byte alpha.
     *
     * @param logit logit.
     * @return byte, 0 to 255.
     */
    public static int logitToAlpha(final float logit) {
        return clampByte(sigmoid(logit) * BYTE_MAX);
    }

    /**
     * Converts a {@code .splat} linear scale to the logarithm stored in the 3DGS PLY.
     *
     * @param scale linear scale.
     * @return natural logarithm, with the scale limited to the smallest positive normal float.
     */
    public static float scaleToLog(final float scale) {
        return (float) Math.log(Math.max(scale, Float.MIN_NORMAL));
    }

    /**
     * Converts a logarithmic scale of the 3DGS PLY to a linear scale of {@code .splat}.
     *
     * @param log natural logarithm of the scale.
     * @return linear scale.
     */
    public static float logToScale(final float log) {
        return (float) Math.exp(log);
    }

    /**
     * Converts a SPZ scale byte to the logarithm of the scale.
     *
     * @param value byte, 0 to 255.
     * @return {@code value / 16 - 10}.
     */
    public static float spzScaleToLog(final int value) {
        return (float) (value / SPZ_SCALE_STEPS - SPZ_SCALE_OFFSET);
    }

    /**
     * Converts the logarithm of a scale to a SPZ scale byte.
     *
     * @param log natural logarithm of the scale.
     * @return byte, 0 to 255 (the value is clamped).
     */
    public static int logToSpzScale(final float log) {
        return clampByte((log + SPZ_SCALE_OFFSET) * SPZ_SCALE_STEPS);
    }

    /**
     * Converts a {@code .splat} colour byte to {@code f_dc}.
     *
     * @param value byte, 0 to 255.
     * @return {@code (value / 255 - 0.5) / C0}.
     */
    public static float splatColorToDc(final int value) {
        return (float) ((value / (double) BYTE_MAX - HALF) / C0);
    }

    /**
     * Converts {@code f_dc} to a {@code .splat} colour byte.
     *
     * @param dc {@code f_dc} value.
     * @return byte, 0 to 255 (the value is clamped).
     */
    public static int dcToSplatColor(final float dc) {
        return clampByte((HALF + C0 * dc) * BYTE_MAX);
    }

    /**
     * Converts a SPZ colour byte to {@code f_dc}.
     *
     * @param value byte, 0 to 255.
     * @return {@code (value / 255 - 0.5) / 0.15}.
     */
    public static float spzColorToDc(final int value) {
        return (float) ((value / (double) BYTE_MAX - HALF) / SPZ_COLOR_SCALE);
    }

    /**
     * Converts {@code f_dc} to a SPZ colour byte.
     *
     * @param dc {@code f_dc} value.
     * @return byte, 0 to 255 (the value is clamped).
     */
    public static int dcToSpzColor(final float dc) {
        return clampByte((dc * SPZ_COLOR_SCALE + HALF) * BYTE_MAX);
    }

    /**
     * Normalises a quaternion in place. A quaternion of zero length (or not finite) becomes the identity.
     * <p>
     * {@code Quaternion.normalize()} (irurueta-geometry) is not used: it needs a {@code Quaternion} of
     * {@code double} values for each splat and does not replace a degenerate quaternion with the identity.
     *
     * @param q quaternion as w, x, y, z. It must have 4 elements.
     */
    public static void normalize(final float[] q) {
        final var norm = Math.sqrt((double) q[0] * q[0] + (double) q[1] * q[1] + (double) q[2] * q[2]
                + (double) q[QZ] * q[QZ]);
        if (!(norm > 0.0) || Double.isInfinite(norm)) {
            q[0] = 1.0f;
            q[1] = 0.0f;
            q[2] = 0.0f;
            q[QZ] = 0.0f;
            return;
        }
        for (var i = 0; i < QUATERNION_COMPONENTS; i++) {
            q[i] = (float) (q[i] / norm);
        }
    }

    /**
     * Converts a {@code .splat} rotation byte to a quaternion component (not normalised).
     *
     * @param value byte, 0 to 255.
     * @return {@code (value - 128) / 128}.
     */
    public static float splatRotationToComponent(final int value) {
        return (value - BYTE_HALF) / (float) BYTE_HALF;
    }

    /**
     * Converts a quaternion component to a {@code .splat} rotation byte.
     *
     * @param component component of a normalised quaternion.
     * @return byte, 0 to 255 (the value is clamped).
     */
    public static int componentToSplatRotation(final float component) {
        return clampByte(component * (double) BYTE_HALF + BYTE_HALF);
    }

    /**
     * Decodes a SPZ rotation of versions 1 and 2: x, y, z are stored and w is recovered as the positive root.
     *
     * @param x   byte of x.
     * @param y   byte of y.
     * @param z   byte of z.
     * @param out array of 4 elements that receives the normalised quaternion as w, x, y, z.
     */
    public static void decodeFirstThree(final int x, final int y, final int z, final float[] out) {
        final var qx = firstThreeToComponent(x);
        final var qy = firstThreeToComponent(y);
        final var qz = firstThreeToComponent(z);
        out[0] = (float) Math.sqrt(Math.max(0.0, 1.0 - (double) qx * qx - (double) qy * qy - (double) qz * qz));
        out[1] = qx;
        out[2] = qy;
        out[QZ] = qz;
    }

    /**
     * Encodes a quaternion as the 3 bytes of the SPZ versions 1 and 2. The quaternion is normalised (a copy), and
     * negated when w is negative.
     *
     * @param q   quaternion as w, x, y, z.
     * @param out array of 3 elements that receives the bytes of x, y, z.
     */
    public static void encodeFirstThree(final float[] q, final int[] out) {
        final var n = q.clone();
        normalize(n);
        final var sign = n[0] < 0.0f ? -1.0f : 1.0f;
        for (var i = 0; i < CHANNELS; i++) {
            out[i] = componentToFirstThree(n[i + 1] * sign);
        }
    }

    /**
     * Decodes a SPZ rotation of version 3 (smallest three). This packing is specific to SPZ, and irurueta-geometry
     * has no equivalent.
     *
     * @param packed 32 bits: the index (x, y, z, w) of the largest component in the 2 high bits, then 3 components
     *               of a sign bit and 9 bits each, scaled by {@code sqrt(1/2)}; the last stored is in the low bits.
     * @param out    array of 4 elements that receives the quaternion as w, x, y, z.
     */
    public static void decodeSmallestThree(final int packed, final float[] out) {
        final var largest = packed >>> INDEX_SHIFT;
        var comp = packed;
        var sumSquares = 0.0;
        for (var i = SPZ_ORDER - 1; i >= 0; i--) {
            if (i == largest) {
                continue;
            }
            final var magnitude = comp & MAGNITUDE_MASK;
            final var negative = ((comp >>> SIGN_BIT) & 1) != 0;
            comp >>>= COMPONENT_BITS;
            var value = Math.sqrt(HALF) * magnitude / MAGNITUDE_MASK;
            if (negative) {
                value = -value;
            }
            out[arrayIndex(i)] = (float) value;
            sumSquares += value * value;
        }
        out[arrayIndex(largest)] = (float) Math.sqrt(Math.max(0.0, 1.0 - sumSquares));
    }

    /**
     * Encodes a quaternion with the smallest three encoding of SPZ version 3. The quaternion is normalised (a copy),
     * and negated when its largest component is negative. This packing is specific to SPZ, and irurueta-geometry has
     * no equivalent.
     *
     * @param q quaternion as w, x, y, z.
     * @return the 32 bits, see {@link #decodeSmallestThree(int, float[])}.
     */
    public static int encodeSmallestThree(final float[] q) {
        final var n = q.clone();
        normalize(n);
        var largest = 0;
        var largestAbs = -1.0f;
        for (var i = 0; i < SPZ_ORDER; i++) {
            final var abs = Math.abs(n[arrayIndex(i)]);
            if (abs > largestAbs) {
                largestAbs = abs;
                largest = i;
            }
        }
        final var negate = n[arrayIndex(largest)] < 0.0f;
        var comp = largest;
        for (var i = 0; i < SPZ_ORDER; i++) {
            if (i == largest) {
                continue;
            }
            final var value = n[arrayIndex(i)];
            final var negative = (value < 0.0f) != negate;
            final var magnitude = (int) Math.min(MAGNITUDE_MASK,
                    Math.round(MAGNITUDE_MASK * (Math.abs(value) / Math.sqrt(0.5))));
            comp = (comp << COMPONENT_BITS) | ((negative ? 1 : 0) << SIGN_BIT) | magnitude;
        }
        return comp;
    }

    /**
     * Changes a quaternion in place between RUB (SPZ) and RDF (3DGS PLY and {@code .splat}): y and z change sign.
     * Applied twice it gives the original quaternion. It works on the {@code float} array of the splat, so that no
     * {@code Quaternion} (irurueta-geometry) is created in this hot path.
     *
     * @param q quaternion as w, x, y, z.
     */
    public static void flipQuaternionAxes(final float[] q) {
        q[2] = -q[2];
        q[QZ] = -q[QZ];
    }

    /**
     * Gets the number of harmonics (the number of {@code f_rest} attributes) of a degree.
     *
     * @param degree degree, 0 to 4.
     * @return 0, 9, 24, 45 or 72.
     * @throws IllegalArgumentException if the degree is not between 0 and 4.
     */
    public static int harmonicsOf(final int degree) {
        if (degree < 0 || degree > MAX_DEGREE) {
            throw new IllegalArgumentException("Unsupported degree of the harmonics: " + degree);
        }
        return CHANNELS * ((degree + 1) * (degree + 1) - 1);
    }

    /**
     * Gets the degree of the harmonics that has a number of values.
     *
     * @param count number of harmonics.
     * @return degree, 0 to 4, or -1 when the count is not 0, 9, 24, 45 or 72.
     */
    public static int degreeOf(final int count) {
        for (var degree = 0; degree <= MAX_DEGREE; degree++) {
            if (harmonicsOf(degree) == count) {
                return degree;
            }
        }
        return -1;
    }

    /**
     * Gets the number of bits that SPZ keeps of a harmonic when writing.
     *
     * @param degree degree of the harmonics, 1 to 4.
     * @return 5 for degree 1 and 4 for the others.
     */
    public static int harmonicBits(final int degree) {
        return degree == 1 ? DEGREE_1_BITS : OTHER_DEGREE_BITS;
    }

    /**
     * Converts a SPZ harmonic byte to a value.
     *
     * @param value byte, 0 to 255.
     * @return {@code (value - 128) / 128}.
     */
    public static float harmonicToValue(final int value) {
        return (value - BYTE_HALF) / (float) BYTE_HALF;
    }

    /**
     * Quantises a harmonic to a SPZ byte that keeps only some bits.
     *
     * @param value harmonic.
     * @param bits  number of bits that are kept, 1 to 8.
     * @return byte, 0 to 255, a multiple of {@code 2^(8 - bits)}.
     */
    public static int valueToHarmonic(final float value, final int bits) {
        final var bucket = 1 << (BYTE_BITS - bits);
        final var q = (int) (roundHalfAwayFromZero(value * (double) BYTE_HALF) + BYTE_HALF);
        final var rounded = (q + bucket / 2) / bucket * bucket;
        return Math.max(0, Math.min(BYTE_MAX, rounded));
    }

    /**
     * Gets the index in the {@code f_rest} order of a value of the SPZ order.
     *
     * @param spzIndex   index in the SPZ order.
     * @param perChannel number of coefficients of each channel.
     * @return index in the {@code f_rest} order.
     */
    public static int spzToPlyIndex(final int spzIndex, final int perChannel) {
        return spzIndex % CHANNELS * perChannel + spzIndex / CHANNELS;
    }

    /**
     * Gets the factor that changes a coefficient of the harmonics between RUB and RDF. It is its own inverse.
     *
     * @param coefficient index of the coefficient inside a channel, 0 to 23.
     * @return 1 or -1.
     */
    public static float harmonicSign(final int coefficient) {
        return HARMONIC_SIGNS[coefficient];
    }

    /**
     * Converts a half float to a float.
     *
     * @param bits 16 bits of the half float.
     * @return value.
     */
    public static float halfToFloat(final int bits) {
        return Float.float16ToFloat((short) bits);
    }

    /**
     * Converts a 24 bit fixed point number of SPZ to a float.
     *
     * @param bits           the 24 bits (two's complement) in the low bits.
     * @param fractionalBits number of fractional bits.
     * @return value.
     */
    public static float fixedToFloat(final int bits, final int fractionalBits) {
        final var signed = bits << (Integer.SIZE - FIXED_BITS) >> (Integer.SIZE - FIXED_BITS);
        return (float) (signed / (double) (1 << fractionalBits));
    }

    /**
     * Converts a float to a 24 bit fixed point number of SPZ.
     *
     * @param value          value.
     * @param fractionalBits number of fractional bits.
     * @return the 24 bits (two's complement) in the low bits, clamped to the range.
     */
    public static int floatToFixed(final float value, final int fractionalBits) {
        final var scaled = roundHalfAwayFromZero(value * (double) (1 << fractionalBits));
        final var clamped = (int) Math.max(-FIXED_MAX - 1L, Math.min(FIXED_MAX, scaled));
        return clamped & ((1 << FIXED_BITS) - 1);
    }

    /**
     * Gets the number of fractional bits to write positions: 12, or fewer when the largest magnitude would not fit.
     *
     * @param maxAbs largest magnitude of any coordinate.
     * @return number of fractional bits, 0 to 12.
     */
    public static int fractionalBitsFor(final double maxAbs) {
        var bits = MAX_FRACTIONAL_BITS;
        while (bits > 0 && maxAbs * (1 << bits) > FIXED_MAX) {
            bits--;
        }
        return bits;
    }

    /**
     * Computes the logit.
     *
     * @param p probability, greater than 0 and less than 1.
     * @return {@code ln(p / (1 - p))}.
     */
    static float logit(final double p) {
        return (float) Math.log(p / (1.0 - p));
    }

    /**
     * Converts a SPZ rotation byte (versions 1 and 2) to a quaternion component.
     *
     * @param value byte, 0 to 255.
     * @return {@code value / 127.5 - 1}.
     */
    static float firstThreeToComponent(final int value) {
        return (float) (value / FIRST_THREE_SCALE - 1.0);
    }

    /**
     * Converts a quaternion component to a SPZ rotation byte (versions 1 and 2).
     *
     * @param component component of a quaternion of positive w.
     * @return byte, 0 to 255 (the value is clamped).
     */
    static int componentToFirstThree(final float component) {
        return clampByte((component + 1.0) * FIRST_THREE_SCALE);
    }

    /**
     * Gets the index inside a SPZ array of harmonics of a splat, where the colour channel varies fastest, of a
     * value of the {@code f_rest} order, where all of red go first, then green, then blue.
     *
     * @param plyIndex      index in the {@code f_rest} order.
     * @param perChannel    number of coefficients of each channel.
     * @return index in the SPZ order.
     */
    static int plyToSpzIndex(final int plyIndex, final int perChannel) {
        return plyIndex % perChannel * CHANNELS + plyIndex / perChannel;
    }

    /**
     * Converts a float to a half float.
     *
     * @param value value.
     * @return the 16 bits of the half float, in the low bits.
     */
    static int floatToHalf(final float value) {
        return Float.floatToFloat16(value) & HALF_MASK;
    }

    /**
     * Gets the index in a {@code w, x, y, z} array of a component in the SPZ order (x, y, z, w).
     *
     * @param spzIndex index, 0 to 3 (x, y, z, w).
     * @return index in the array.
     */
    private static int arrayIndex(final int spzIndex) {
        return (spzIndex + 1) % SPZ_ORDER;
    }

    /**
     * Rounds and clamps to a byte.
     *
     * @param value value.
     * @return 0 to 255.
     */
    private static int clampByte(final double value) {
        return (int) Math.max(0L, Math.min(BYTE_MAX, Math.round(value)));
    }

    /**
     * Rounds to the nearest integer, with ties away from zero, as {@code std::round} of the reference SPZ library
     * (and not towards positive infinity as {@link Math#round(double)}).
     *
     * @param value value to be rounded.
     * @return rounded value.
     */
    private static long roundHalfAwayFromZero(final double value) {
        return (long) Math.copySign(Math.floor(Math.abs(value) + HALF), value);
    }
}
