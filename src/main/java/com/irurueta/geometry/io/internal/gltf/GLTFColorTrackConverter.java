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
import com.irurueta.geometry.io.AnimationChannel;
import com.irurueta.geometry.io.AnimationSampler;
import com.irurueta.geometry.io.GeometryFeature;
import com.irurueta.geometry.io.Material;
import com.irurueta.geometry.io.internal.core.MaterialColors;
import com.irurueta.geometry.io.internal.core.SRGBColors;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Converts the channels that animate the colours of a material into the {@code baseColorFactor} and the
 * {@code emissiveFactor} of glTF.
 * <p>
 * The base colour is animated by {@code BASE_COLOR} channels and, only for the values that the conversion of the
 * material from Phong to PBR takes from them, by {@code DIFFUSE_COLOR} channels (converted from sRGB to linear, hence
 * resampled) and {@code OPACITY} channels: the red, green and blue come from the diffuse colour when the material does
 * not define them and it has a diffuse colour (or the channels animate its three values), and the alpha comes from the
 * opacity when the material does not define it. The base colour is always a {@code VEC4} clamped to the range 0 to 1.
 * The emissive colour is divided by the emissive strength of the material and clamped to the same range.
 * <p>
 * Ambient and specular colours, and diffuse colours and opacities that are not used, are left out and reported as lost
 * {@link GeometryFeature#ANIMATIONS}. So is an opacity that gives the alpha of a material whose alpha mode is explicitly
 * {@code OPAQUE}: it is written, but it is not seen, because the material keeps its mode. The alpha of a base colour
 * is not reported: an {@code OPAQUE} material already ignores it in the source.
 */
final class GLTFColorTrackConverter {

    /**
     * Number of values of a base colour.
     */
    private static final int BASE_COLOR_LENGTH = 4;

    /**
     * Number of values of a colour without alpha.
     */
    private static final int RGB_LENGTH = 3;

    /**
     * Position of the alpha of a base colour.
     */
    private static final int ALPHA = 3;

    /**
     * Sampler of the animation.
     */
    private final AnimationSampler sampler;

    /**
     * Material that is animated.
     */
    private final Material material;

    /**
     * Material with the PBR fields that are written.
     */
    private final Material source;

    /**
     * Set where lost features are added.
     */
    private final Set<GeometryFeature> lost;

    /**
     * Indices of the channels of the base colour.
     */
    private final List<Integer> baseColor = new ArrayList<>();

    /**
     * Indices of the channels of the diffuse colour.
     */
    private final List<Integer> diffuse = new ArrayList<>();

    /**
     * Indices of the channels of the emissive colour.
     */
    private final List<Integer> emissive = new ArrayList<>();

    /**
     * Index of the channel of the opacity, or -1 if there is none.
     */
    private int opacity = -1;

    /**
     * Constructor, which classifies the channels of the material.
     *
     * @param sampler  sampler of the animation.
     * @param index    index of the material in the scene.
     * @param material the material.
     * @param lost     set where lost features are added.
     */
    private GLTFColorTrackConverter(final AnimationSampler sampler, final int index, final Material material,
                                    final Set<GeometryFeature> lost) {
        this.sampler = sampler;
        this.material = material;
        this.lost = lost;
        source = GLTFMaterialWriter.hasPhongProperty(material) ? GLTFMaterialWriter.withPbr(material) : material;
        final var channels = sampler.getAnimation().getChannels();
        for (var i = 0; i < channels.size(); i++) {
            final var channel = channels.get(i);
            if (channel.getTargetType() != AnimationChannel.TargetType.MATERIAL || channel.getTargetIndex() != index) {
                continue;
            }
            switch (channel.getProperty()) {
                case BASE_COLOR -> baseColor.add(i);
                case DIFFUSE_COLOR -> diffuse.add(i);
                case EMISSIVE_COLOR -> emissive.add(i);
                case OPACITY -> opacity = i;
                default -> lost.add(GeometryFeature.ANIMATIONS);
            }
        }
    }

    /**
     * Converts the channels of the colours of one material in an animation, cut to its duration.
     *
     * @param sampler  sampler of the animation.
     * @param index    index of the material in the scene.
     * @param material the material of that index, which is not modified.
     * @param strength emissive strength with which the material has been written, as given by
     *                 {@link GLTFMaterialWriter#emissiveStrengthOf(int)}, finite and not below 1.
     * @param lost     set where {@link GeometryFeature#ANIMATIONS} is added for what is left out.
     * @return the tracks of the material.
     * @throws IllegalArgumentException if the strength is not valid or a value does not fit in a {@code float}.
     */
    static ColorTracks convert(final AnimationSampler sampler, final int index, final Material material,
                               final float strength, final Set<GeometryFeature> lost) {
        if (!(strength >= 1.0f && strength < Float.POSITIVE_INFINITY)) {
            throw new IllegalArgumentException("strength must be finite and not below 1: " + strength);
        }
        final var converter = new GLTFColorTrackConverter(sampler, index, material, lost);
        return new ColorTracks(converter.baseColorTrack(), converter.emissiveTrack(strength));
    }

    /**
     * Creates the track of the base colour.
     *
     * @return the track, or null if nothing animates the base colour.
     */
    private GLTFTrack baseColorTrack() {
        final var animated = new boolean[BASE_COLOR_LENGTH];
        for (final var i : baseColor) {
            final var channel = channel(i);
            final var first = channel.getTarget().getFirstComponent();
            for (var c = first; c < first + channel.getComponentCount(); c++) {
                animated[c] = true;
            }
        }
        final var fromDiffuse = diffuseValues(animated);
        final var usedDiffuse = diffuse.stream().filter(i -> {
            final var channel = channel(i);
            final var first = channel.getTarget().getFirstComponent();
            var used = false;
            for (var c = first; c < first + channel.getComponentCount(); c++) {
                if (fromDiffuse[c]) {
                    used = true;
                } else {
                    lost.add(GeometryFeature.ANIMATIONS);
                }
            }
            return used;
        }).toList();
        final var useOpacity = opacity >= 0 && !animated[ALPHA] && !material.isBaseColorAlphaAvailable();
        if (opacity >= 0 && !useOpacity) {
            lost.add(GeometryFeature.ANIMATIONS);
        }
        if (baseColor.isEmpty() && usedDiffuse.isEmpty() && !useOpacity) {
            return null;
        }

        final var result = combine(usedDiffuse, fromDiffuse, useOpacity);
        // the alpha of a base colour is already ignored by an opaque material, so only an opacity is lost
        if (useOpacity && material.isAlphaModeAvailable()
                && material.getAlphaMode() == AlphaMode.OPAQUE && isTranslucent(result)) {
            lost.add(GeometryFeature.ANIMATIONS);
        }
        return result;
    }

    /**
     * Gets which values of the base colour are animated by the diffuse colour.
     *
     * @param animated values that are animated by channels of the base colour.
     * @return whether each one of red, green and blue comes from a diffuse channel.
     */
    private boolean[] diffuseValues(final boolean[] animated) {
        final var covered = new boolean[RGB_LENGTH];
        for (final var i : diffuse) {
            final var channel = channel(i);
            final var first = channel.getTarget().getFirstComponent();
            for (var c = first; c < first + channel.getComponentCount(); c++) {
                covered[c] = true;
            }
        }
        final var defined = material.isDiffuseColorAvailable() || covered[0] && covered[1] && covered[2];
        final var available = new boolean[]{material.isBaseColorRedAvailable(), material.isBaseColorGreenAvailable(),
                material.isBaseColorBlueAvailable()};
        final var result = new boolean[RGB_LENGTH];
        for (var c = 0; c < RGB_LENGTH; c++) {
            result[c] = defined && covered[c] && !animated[c] && !available[c];
        }
        return result;
    }

    /**
     * Creates the track of the base colour from the channels that are used, keeping their keyframes if possible.
     *
     * @param usedDiffuse indices of the diffuse channels that are used.
     * @param fromDiffuse values that come from the diffuse colour.
     * @param useOpacity  whether the opacity is used.
     * @return the track.
     */
    private GLTFTrack combine(final List<Integer> usedDiffuse, final boolean[] fromDiffuse,
                              final boolean useOpacity) {
        final var duration = sampler.getAnimation().getDuration();
        final var rest = new double[BASE_COLOR_LENGTH];
        final var color = MaterialColors.baseColorToWrite(source);
        for (var c = 0; c < BASE_COLOR_LENGTH; c++) {
            rest[c] = color == null ? 1.0 : Math.clamp(color[c], 0.0, 1.0);
        }

        GLTFTrack exact = null;
        if (usedDiffuse.isEmpty() && !useOpacity) {
            exact = GLTFTrackConverter.convert(sampler, toArray(baseColor), rest, duration);
        } else if (usedDiffuse.isEmpty() && baseColor.isEmpty()) {
            exact = withAlpha(GLTFTrackConverter.convert(sampler, new int[]{opacity}, new double[]{rest[ALPHA]},
                    duration), rest);
        }
        if (exact != null && exact.isWithin(0.0, 1.0)) {
            return exact;
        }

        final var used = new ArrayList<AnimationChannel>();
        baseColor.forEach(i -> used.add(channel(i)));
        usedDiffuse.forEach(i -> used.add(channel(i)));
        if (useOpacity) {
            used.add(channel(opacity));
        }
        final var srgb = new double[RGB_LENGTH];
        return GLTFTrackConverter.resample(used, (time, output) -> {
            System.arraycopy(rest, 0, output, 0, BASE_COLOR_LENGTH);
            for (final var i : baseColor) {
                sampler.sampleChannel(i, time, output, channel(i).getTarget().getFirstComponent());
            }
            for (final var i : usedDiffuse) {
                sampler.sampleChannel(i, time, srgb, channel(i).getTarget().getFirstComponent());
            }
            for (var c = 0; c < RGB_LENGTH; c++) {
                if (fromDiffuse[c]) {
                    output[c] = SRGBColors.linearFromUnit(Math.clamp(srgb[c], 0.0, 1.0));
                }
            }
            if (useOpacity) {
                sampler.sampleChannel(opacity, time, output, ALPHA);
            }
            for (var c = 0; c < BASE_COLOR_LENGTH; c++) {
                output[c] = Math.clamp(output[c], 0.0, 1.0);
            }
        }, GLTFTrackSampler.Kind.values(BASE_COLOR_LENGTH), duration);
    }

    /**
     * Creates the track of the emissive colour.
     *
     * @param strength emissive strength of the material.
     * @return the track, or null if nothing animates the emissive colour.
     */
    private GLTFTrack emissiveTrack(final float strength) {
        if (emissive.isEmpty()) {
            return null;
        }
        final var duration = sampler.getAnimation().getDuration();
        final var rest = new double[RGB_LENGTH];
        final var color = MaterialColors.emissiveColorToWrite(source);
        if (color != null) {
            for (var c = 0; c < RGB_LENGTH; c++) {
                rest[c] = Math.clamp(color[c], 0.0, (double) strength);
            }
        }
        final var exact = divide(GLTFTrackConverter.convert(sampler, toArray(emissive), rest, duration), strength);
        if (exact.isWithin(0.0, 1.0)) {
            return exact;
        }
        return GLTFTrackConverter.resample(emissive.stream().map(this::channel).toList(), (time, output) -> {
            System.arraycopy(rest, 0, output, 0, RGB_LENGTH);
            for (final var i : emissive) {
                sampler.sampleChannel(i, time, output, channel(i).getTarget().getFirstComponent());
            }
            for (var c = 0; c < RGB_LENGTH; c++) {
                output[c] = Math.clamp(output[c] / strength, 0.0, 1.0);
            }
        }, GLTFTrackSampler.Kind.values(RGB_LENGTH), duration);
    }

    /**
     * Gets a channel of the animation.
     *
     * @param index index of the channel.
     * @return the channel.
     */
    private AnimationChannel channel(final int index) {
        return sampler.getAnimation().getChannels().get(index);
    }

    /**
     * Converts indices into an array.
     *
     * @param indices the indices.
     * @return the array.
     */
    private static int[] toArray(final List<Integer> indices) {
        return indices.stream().mapToInt(Integer::intValue).toArray();
    }

    /**
     * Indicates whether a keyframe of a base colour is not opaque.
     *
     * @param track track of a base colour.
     * @return true if an alpha is below 1.
     */
    private static boolean isTranslucent(final GLTFTrack track) {
        final var values = track.getValues();
        for (var i = ALPHA; i < values.length; i += BASE_COLOR_LENGTH) {
            if (values[i] < 1.0f) {
                return true;
            }
        }
        return false;
    }

    /**
     * Creates the track of a base colour whose alpha is that of a track of one value, with constant red, green and
     * blue.
     *
     * @param alpha track of the alpha.
     * @param rest  base colour without animation.
     * @return the track.
     */
    private static GLTFTrack withAlpha(final GLTFTrack alpha, final double[] rest) {
        final var times = alpha.getTimes();
        final var values = new float[times.length * BASE_COLOR_LENGTH];
        final var alphas = alpha.getValues();
        for (var i = 0; i < values.length; i++) {
            final var c = i % BASE_COLOR_LENGTH;
            values[i] = c == ALPHA ? alphas[i / BASE_COLOR_LENGTH] : (float) rest[c];
        }
        return new GLTFTrack(alpha.getInterpolation(), BASE_COLOR_LENGTH, false, times, values,
                alphaTangents(alpha.getInTangents()), alphaTangents(alpha.getOutTangents()));
    }

    /**
     * Creates the tangents of a base colour from those of its alpha.
     *
     * @param alpha tangents of the alpha, or null.
     * @return the tangents, or null.
     */
    private static float[] alphaTangents(final float[] alpha) {
        if (alpha == null) {
            return null;
        }
        final var result = new float[alpha.length * BASE_COLOR_LENGTH];
        for (var k = 0; k < alpha.length; k++) {
            result[k * BASE_COLOR_LENGTH + ALPHA] = alpha[k];
        }
        return result;
    }

    /**
     * Divides the values and the tangents of a track.
     *
     * @param track   the track.
     * @param divisor the divisor.
     * @return the track.
     */
    private static GLTFTrack divide(final GLTFTrack track, final float divisor) {
        return new GLTFTrack(track.getInterpolation(), track.getComponentCount(), false, track.getTimes(),
                divide(track.getValues(), divisor), divide(track.getInTangents(), divisor),
                divide(track.getOutTangents(), divisor));
    }

    /**
     * Divides the values of an array.
     *
     * @param values  the values, which are modified, or null.
     * @param divisor the divisor.
     * @return the same array.
     */
    private static float[] divide(final float[] values, final float divisor) {
        if (values != null) {
            for (var i = 0; i < values.length; i++) {
                values[i] /= divisor;
            }
        }
        return values;
    }

    /**
     * Keyframes of the colours of a material.
     *
     * @param baseColor     track of {@code baseColorFactor}, or null if it is not animated.
     * @param emissiveColor track of {@code emissiveFactor}, or null if it is not animated.
     */
    record ColorTracks(GLTFTrack baseColor, GLTFTrack emissiveColor) {
    }
}
