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
package com.irurueta.geometry.io.internal.gltf;

import com.irurueta.geometry.io.AlphaMode;
import com.irurueta.geometry.io.Animation;
import com.irurueta.geometry.io.AnimationChannel;
import com.irurueta.geometry.io.AnimationSampler;
import com.irurueta.geometry.io.AnimationTarget;
import com.irurueta.geometry.io.GeometryFeature;
import com.irurueta.geometry.io.Material;
import com.irurueta.geometry.io.Scene;
import com.irurueta.geometry.io.internal.core.SRGBColors;
import java.util.EnumSet;
import java.util.List;
import java.util.function.DoubleFunction;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests of {@link GLTFColorTrackConverter}.
 */
class GLTFColorTrackConverterTest {

    /**
     * Times of two keyframes.
     */
    private static final double[] TIMES = {0.0, 1.0};

    /**
     * Number of values of a base colour.
     */
    private static final int RGBA = 4;

    /**
     * Number of values of a colour.
     */
    private static final int RGB = 3;

    /**
     * Emissive strength.
     */
    private static final float STRENGTH = 4.0f;

    /**
     * A diffuse component.
     */
    private static final short DIFFUSE = 128;

    /**
     * Largest diffuse component.
     */
    private static final double MAX_DIFFUSE = 255.0;

    /**
     * Transparency of a material.
     */
    private static final short TRANSPARENCY = 50;

    /**
     * Half.
     */
    private static final float HALF = 0.5f;

    /**
     * Component of the alpha of a colour.
     */
    private static final int ALPHA = 3;

    /**
     * Error of values stored as floats.
     */
    private static final double EXACT = 1e-6;

    /**
     * Error of resampled values.
     */
    private static final double RESAMPLED = 2e-4;

    /**
     * Number of times where tracks are compared.
     */
    private static final int SAMPLES = 100;

    /**
     * Nothing animated gives no tracks.
     */
    @Test
    void convert_whenNotAnimated_returnsNoTracks() {
        final var lost = EnumSet.noneOf(GeometryFeature.class);

        final var result = convert(new Material(), 1.0f, lost);

        assertNull(result.baseColor());
        assertNull(result.emissiveColor());
        assertTrue(lost.isEmpty());
    }

    /**
     * A base colour keeps its keyframes.
     */
    @Test
    void convert_whenBaseColorInRange_keepsTheKeyframes() {
        final var lost = EnumSet.noneOf(GeometryFeature.class);

        final var track = convert(new Material(), 1.0f, lost, linear(AnimationChannel.Property.BASE_COLOR,
                new double[]{0.0, 0.2, 0.4, 1.0, 1.0, 0.8, 0.6, 1.0})).baseColor();

        assertEquals(RGBA, track.getComponentCount());
        assertArrayEquals(new float[]{0.0f, 0.2f, 0.4f, 1.0f, 1.0f, 0.8f, 0.6f, 1.0f}, track.getValues());
        assertTrue(lost.isEmpty());
    }

    /**
     * Values out of range are clamped, keeping the rest values of what is not animated.
     */
    @Test
    void convert_whenBaseColorOutOfRange_clampsIt() {
        final var material = new Material();
        material.setBaseColor(HALF, HALF, HALF, HALF);
        final var lost = EnumSet.noneOf(GeometryFeature.class);

        final var track = convert(material, 1.0f, lost, color(AnimationChannel.Property.BASE_COLOR, 0, 1,
                -1.0, 2.0)).baseColor();

        assertMatches(track, time -> new double[]{clamp(-1.0 + 3.0 * time), 0.5, 0.5, 0.5});
        assertTrue(lost.isEmpty());
    }

    /**
     * A cubic spline whose curve leaves the range is resampled and clamped.
     */
    @Test
    void convert_whenCubicOvershoots_resamplesIt() {
        final var lost = EnumSet.noneOf(GeometryFeature.class);
        final var values = new double[]{1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0};
        final var tangents = new double[]{3.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0};

        final var track = convert(new Material(), 1.0f, lost, AnimationChannel.cubicSpline(0,
                AnimationChannel.Property.BASE_COLOR, TIMES, values, new double[values.length], tangents))
                .baseColor();

        assertEquals(GLTFTrack.Interpolation.LINEAR, track.getInterpolation());
        assertTrue(track.isWithin(0.0, 1.0));
    }

    /**
     * The diffuse colour is converted to linear and resampled.
     */
    @Test
    void convert_whenDiffuseIsUsed_convertsItToLinear() {
        final var material = diffuseMaterial();
        final var lost = EnumSet.noneOf(GeometryFeature.class);

        final var track = convert(material, 1.0f, lost, linear(AnimationChannel.Property.DIFFUSE_COLOR,
                new double[]{0.0, 0.2, 0.4, 1.0, 0.8, 2.0})).baseColor();

        assertMatches(track, time -> new double[]{SRGBColors.linearFromUnit(time),
                SRGBColors.linearFromUnit(0.2 + 0.6 * time), SRGBColors.linearFromUnit(clamp(0.4 + 1.6 * time)),
                1.0});
        assertTrue(lost.isEmpty());
    }

    /**
     * Without rest diffuse colour, channels of its three values define it.
     */
    @Test
    void convert_whenDiffuseIsDefinedOnlyByChannels_usesIt() {
        final var lost = EnumSet.noneOf(GeometryFeature.class);

        final var track = convert(new Material(), 1.0f, lost, linear(AnimationChannel.Property.DIFFUSE_COLOR,
                0.0, 0.0, 0.0, 1.0, 1.0, 1.0)).baseColor();

        assertMatches(track, time -> {
            final var value = SRGBColors.linearFromUnit(time);
            return new double[]{value, value, value, 1.0};
        });
        assertTrue(lost.isEmpty());
    }

    /**
     * A partial diffuse colour of a material without it is not used by the static conversion.
     */
    @Test
    void convert_whenPartialDiffuseWithoutRestDiffuse_leavesItOut() {
        final var lost = EnumSet.noneOf(GeometryFeature.class);

        final var track = convert(new Material(), 1.0f, lost,
                color(AnimationChannel.Property.DIFFUSE_COLOR, 0, 1, 0.0, 1.0)).baseColor();

        assertNull(track);
        assertEquals(EnumSet.of(GeometryFeature.ANIMATIONS), lost);
    }

    /**
     * A diffuse colour of a material with a base colour is not used.
     */
    @Test
    void convert_whenMaterialHasBaseColor_leavesDiffuseOut() {
        final var material = diffuseMaterial();
        material.setBaseColor(1.0f, 1.0f, 1.0f, 1.0f);
        final var lost = EnumSet.noneOf(GeometryFeature.class);

        final var track = convert(material, 1.0f, lost, linear(AnimationChannel.Property.DIFFUSE_COLOR,
                0.0, 0.0, 0.0, 1.0, 1.0, 1.0)).baseColor();

        assertNull(track);
        assertEquals(EnumSet.of(GeometryFeature.ANIMATIONS), lost);
    }

    /**
     * Base colour channels take precedence over diffuse ones, value by value.
     */
    @Test
    void convert_whenBaseColorAndDiffuseOverlap_usesTheDiffuseOnlyWhereThereIsNoBaseColor() {
        final var lost = EnumSet.noneOf(GeometryFeature.class);

        final var track = convert(diffuseMaterial(), 1.0f, lost,
                color(AnimationChannel.Property.BASE_COLOR, 0, 1, 0.0, 1.0),
                linear(AnimationChannel.Property.DIFFUSE_COLOR, 0.0, 0.0, 0.0, 1.0, 1.0, 1.0)).baseColor();

        assertMatches(track, time -> new double[]{time, SRGBColors.linearFromUnit(time),
                SRGBColors.linearFromUnit(time), 1.0});
        assertEquals(EnumSet.of(GeometryFeature.ANIMATIONS), lost);
    }

    /**
     * Opacity alone gives the alpha and keeps its keyframes.
     */
    @Test
    void convert_whenOnlyOpacity_keepsTheKeyframesInTheAlpha() {
        final var material = new Material();
        material.setTransparency(TRANSPARENCY);
        final var lost = EnumSet.noneOf(GeometryFeature.class);

        final var track = convert(material, 1.0f, lost, AnimationChannel.step(0, AnimationChannel.Property.OPACITY,
                TIMES, new double[]{0.25, 0.75})).baseColor();

        assertEquals(GLTFTrack.Interpolation.STEP, track.getInterpolation());
        assertArrayEquals(new float[]{1.0f, 1.0f, 1.0f, 0.25f, 1.0f, 1.0f, 1.0f, 0.75f}, track.getValues());
        assertTrue(lost.isEmpty());
    }

    /**
     * A cubic opacity keeps its tangents in the alpha.
     */
    @Test
    void convert_whenCubicOpacity_keepsTheTangentsInTheAlpha() {
        final var track = convert(new Material(), 1.0f, EnumSet.noneOf(GeometryFeature.class),
                AnimationChannel.cubicSpline(0, AnimationChannel.Property.OPACITY, TIMES, new double[]{0.5, 0.5},
                        new double[]{0.0, 0.3}, new double[]{0.6, 0.0})).baseColor();

        assertEquals(GLTFTrack.Interpolation.CUBICSPLINE, track.getInterpolation());
        assertArrayEquals(new float[]{0.0f, 0.0f, 0.0f, 0.6f, 0.0f, 0.0f, 0.0f, 0.0f}, track.getOutTangents());
        assertArrayEquals(new float[]{0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.3f}, track.getInTangents());
    }

    /**
     * Opacity out of range is clamped.
     */
    @Test
    void convert_whenOpacityOutOfRange_clampsIt() {
        final var track = convert(new Material(), 1.0f, EnumSet.noneOf(GeometryFeature.class),
                linear(AnimationChannel.Property.OPACITY, -1.0, 2.0)).baseColor();

        assertMatches(track, time -> new double[]{1.0, 1.0, 1.0, clamp(-1.0 + 3.0 * time)});
    }

    /**
     * Opacity and diffuse colour together.
     */
    @Test
    void convert_whenDiffuseAndOpacity_combinesThem() {
        final var lost = EnumSet.noneOf(GeometryFeature.class);

        final var track = convert(diffuseMaterial(), 1.0f, lost,
                linear(AnimationChannel.Property.DIFFUSE_COLOR, 0.0, 0.0, 0.0, 1.0, 1.0, 1.0),
                linear(AnimationChannel.Property.OPACITY, 0.0, 1.0)).baseColor();

        assertMatches(track, time -> {
            final var value = SRGBColors.linearFromUnit(time);
            return new double[]{value, value, value, time};
        });
        assertTrue(lost.isEmpty());
    }

    /**
     * Opacity together with base colour channels of red, green and blue.
     */
    @Test
    void convert_whenBaseColorAndOpacity_combinesThem() {
        final var track = convert(new Material(), 1.0f, EnumSet.noneOf(GeometryFeature.class),
                color(AnimationChannel.Property.BASE_COLOR, 0, 1, 0.0, 1.0),
                linear(AnimationChannel.Property.OPACITY, 1.0, 0.0)).baseColor();

        assertMatches(track, time -> new double[]{time, 1.0, 1.0, 1.0 - time});
    }

    /**
     * Opacity is not used if the material defines the alpha, or the base colour channels do.
     */
    @Test
    void convert_whenAlphaIsDefined_leavesOpacityOut() {
        final var material = new Material();
        material.setBaseColorAlpha(1.0f);
        final var lost = EnumSet.noneOf(GeometryFeature.class);
        final var lostWithChannel = EnumSet.noneOf(GeometryFeature.class);

        final var track = convert(material, 1.0f, lost, linear(AnimationChannel.Property.OPACITY, 0.0, 1.0))
                .baseColor();
        convert(new Material(), 1.0f, lostWithChannel, linear(AnimationChannel.Property.OPACITY, 0.0, 1.0),
                color(AnimationChannel.Property.BASE_COLOR, ALPHA, 1, 1.0, 1.0));

        assertNull(track);
        assertEquals(EnumSet.of(GeometryFeature.ANIMATIONS), lost);
        assertEquals(EnumSet.of(GeometryFeature.ANIMATIONS), lostWithChannel);
    }

    /**
     * An explicit opaque alpha mode hides an animated opacity.
     */
    @Test
    void convert_whenOpaqueMaterialAnimatesOpacity_reportsIt() {
        final var material = new Material();
        material.setAlphaMode(AlphaMode.OPAQUE);
        final var lost = EnumSet.noneOf(GeometryFeature.class);

        final var track = convert(material, 1.0f, lost, linear(AnimationChannel.Property.OPACITY, 0.0, 1.0))
                .baseColor();

        assertEquals(RGBA, track.getComponentCount());
        assertEquals(EnumSet.of(GeometryFeature.ANIMATIONS), lost);
    }

    /**
     * An explicit opaque alpha mode already ignores the alpha of the base colour, so animating it loses nothing.
     */
    @Test
    void convert_whenOpaqueMaterialAnimatesBaseColorAlpha_reportsNothing() {
        final var material = new Material();
        material.setAlphaMode(AlphaMode.OPAQUE);
        final var lost = EnumSet.noneOf(GeometryFeature.class);

        final var track = convert(material, 1.0f, lost,
                color(AnimationChannel.Property.BASE_COLOR, RGBA - 1, 1, 0.0, 1.0)).baseColor();

        assertEquals(RGBA, track.getComponentCount());
        assertTrue(lost.isEmpty());
    }

    /**
     * An alpha that is always 1, or a blended material, loses nothing.
     */
    @Test
    void convert_whenAlphaIsSeen_reportsNothing() {
        final var opaque = new Material();
        opaque.setAlphaMode(AlphaMode.OPAQUE);
        final var blended = new Material();
        blended.setAlphaMode(AlphaMode.BLEND);
        final var lost = EnumSet.noneOf(GeometryFeature.class);

        convert(opaque, 1.0f, lost, linear(AnimationChannel.Property.OPACITY, 1.0, 1.0));
        convert(blended, 1.0f, lost, linear(AnimationChannel.Property.OPACITY, 0.0, 1.0));

        assertTrue(lost.isEmpty());
    }

    /**
     * Ambient and specular colours are left out.
     */
    @Test
    void convert_whenAmbientAndSpecular_leavesThemOut() {
        for (final var property : List.of(AnimationChannel.Property.AMBIENT_COLOR,
                AnimationChannel.Property.SPECULAR_COLOR)) {
            final var lost = EnumSet.noneOf(GeometryFeature.class);

            final var result = convert(new Material(), 1.0f, lost,
                    linear(property, 0.0, 0.0, 0.0, 1.0, 1.0, 1.0));

            assertNull(result.baseColor());
            assertNull(result.emissiveColor());
            assertEquals(EnumSet.of(GeometryFeature.ANIMATIONS), lost);
        }
    }

    /**
     * The emissive colour is divided by the strength, keeping keyframes.
     */
    @Test
    void convert_whenEmissive_dividesItByTheStrength() {
        final var material = new Material();
        material.setEmissiveColor(2.0f, 2.0f, 2.0f);

        final var track = convert(material, STRENGTH, EnumSet.noneOf(GeometryFeature.class),
                color(AnimationChannel.Property.EMISSIVE_COLOR, 0, 1, 1.0, STRENGTH)).emissiveColor();

        assertEquals(RGB, track.getComponentCount());
        assertArrayEquals(new float[]{0.25f, 0.5f, 0.5f, 1.0f, 0.5f, 0.5f}, track.getValues());
    }

    /**
     * A cubic emissive colour divides its tangents too.
     */
    @Test
    void convert_whenCubicEmissive_dividesTheTangents() {
        final var values = new double[]{2.0, 2.0, 2.0, 2.0, 2.0, 2.0};
        final var tangents = new double[]{1.0, 1.0, 1.0, 1.0, 1.0, 1.0};

        final var track = convert(new Material(), STRENGTH, EnumSet.noneOf(GeometryFeature.class),
                AnimationChannel.cubicSpline(0, AnimationChannel.Property.EMISSIVE_COLOR, TIMES, values, tangents,
                        tangents)).emissiveColor();

        assertArrayEquals(new float[]{0.25f, 0.25f, 0.25f, 0.25f, 0.25f, 0.25f}, track.getOutTangents());
    }

    /**
     * Emissive values over the strength are clamped.
     */
    @Test
    void convert_whenEmissiveIsOverTheStrength_clampsIt() {
        final var track = convert(new Material(), 1.0f, EnumSet.noneOf(GeometryFeature.class),
                color(AnimationChannel.Property.EMISSIVE_COLOR, 0, 1, 0.0, 2.0)).emissiveColor();

        assertMatches(track, time -> new double[]{clamp(2.0 * time), 0.0, 0.0});
    }

    /**
     * A strength below 1 or that is not finite is not valid.
     */
    @Test
    void convert_whenStrengthIsNotValid_throwsIllegalArgumentException() {
        final var material = new Material();
        final var lost = EnumSet.noneOf(GeometryFeature.class);

        assertThrows(IllegalArgumentException.class, () -> convert(material, 0.0f, lost));
        assertThrows(IllegalArgumentException.class, () -> convert(material, Float.POSITIVE_INFINITY, lost));
    }

    /**
     * Channels of other materials are not converted.
     */
    @Test
    void convert_whenChannelIsOfAnotherMaterial_ignoresIt() {
        final var builder = new Scene.Builder();
        builder.addMaterial(new Material());
        builder.addMaterial(new Material());
        final var animation = new Animation(null, List.of(AnimationChannel.linear(1,
                AnimationChannel.Property.OPACITY, TIMES, new double[]{0.0, 1.0})));
        builder.addAnimation(animation);

        final var result = GLTFColorTrackConverter.convert(new AnimationSampler(builder.build(), animation), 0,
                new Material(), 1.0f, EnumSet.noneOf(GeometryFeature.class));

        assertNull(result.baseColor());
    }

    /**
     * Creates a material with a diffuse colour.
     *
     * @return the material.
     */
    private static Material diffuseMaterial() {
        final var material = new Material();
        material.setDiffuseColor(DIFFUSE, DIFFUSE, DIFFUSE);
        return material;
    }

    /**
     * Creates a linear channel of the whole property of the first material.
     *
     * @param property animated property.
     * @param values   values at times 0 and 1.
     * @return the channel.
     */
    private static AnimationChannel linear(final AnimationChannel.Property property, final double... values) {
        return AnimationChannel.linear(0, property, TIMES, values);
    }

    /**
     * Creates a linear channel of some values of a colour of the first material.
     *
     * @param property animated property.
     * @param first    first animated value.
     * @param count    number of animated values.
     * @param from     value at time 0.
     * @param to       value at time 1.
     * @return the channel.
     */
    private static AnimationChannel color(final AnimationChannel.Property property, final int first,
                                          final int count, final double from, final double to) {
        return AnimationChannel.linear(AnimationTarget.ofColor(property, 0, first, count), TIMES,
                new double[]{from, to});
    }

    /**
     * Converts the channels of a material.
     *
     * @param material the material.
     * @param strength emissive strength.
     * @param lost     set of lost features.
     * @param channels channels of the material.
     * @return the tracks.
     */
    private static GLTFColorTrackConverter.ColorTracks convert(final Material material, final float strength,
                                                               final EnumSet<GeometryFeature> lost,
                                                               final AnimationChannel... channels) {
        final var builder = new Scene.Builder();
        builder.addMaterial(material);
        final var animation = new Animation(null, List.of(channels), 1.0);
        builder.addAnimation(animation);
        return GLTFColorTrackConverter.convert(new AnimationSampler(builder.build(), animation), 0, material,
                strength, lost);
    }

    /**
     * Compares a linear track with the expected values at many times.
     *
     * @param track    the track.
     * @param expected expected values at each time.
     */
    private static void assertMatches(final GLTFTrack track,
                                      final DoubleFunction<double[]> expected) {
        final var times = track.getTimes();
        final var values = track.getValues();
        final var components = track.getComponentCount();
        for (var i = 0; i <= SAMPLES; i++) {
            final var time = (double) i / SAMPLES;
            var k = 1;
            while (k < times.length - 1 && times[k] < time) {
                k++;
            }
            final var fraction = (time - times[k - 1]) / (times[k] - times[k - 1]);
            final var result = expected.apply(time);
            for (var c = 0; c < components; c++) {
                final var from = values[(k - 1) * components + c];
                final var to = values[k * components + c];
                assertEquals(result[c], from + (to - from) * fraction, RESAMPLED);
            }
        }
        assertArrayEquals(expected.apply(0.0), toDoubles(values, components), EXACT);
    }

    /**
     * Gets the first values of an array.
     *
     * @param values the array.
     * @param count  number of values.
     * @return the values.
     */
    private static double[] toDoubles(final float[] values, final int count) {
        final var result = new double[count];
        for (var i = 0; i < count; i++) {
            result[i] = values[i];
        }
        return result;
    }

    /**
     * Clamps a value to the range 0 to 1.
     *
     * @param value value.
     * @return clamped value.
     */
    private static double clamp(final double value) {
        return Math.clamp(value, 0.0, 1.0);
    }
}
