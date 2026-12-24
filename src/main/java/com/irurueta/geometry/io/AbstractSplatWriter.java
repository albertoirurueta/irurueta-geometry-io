/*
 * Copyright (C) 2025 Alberto Irurueta Carro (alberto@irurueta.com)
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
import java.io.File;
import java.io.OutputStream;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.function.IntFunction;

/**
 * Base of the writers of Gaussian splats ({@link SPLATWriter} and {@link SPZWriter}), which are point cloud writers
 * whose points are splats. The attributes of a splat follow the 3DGS PLY convention (see {@link GaussianSplats}):
 * {@code f_dc_0..2}, {@code f_rest_*}, {@code opacity}, {@code scale_0..2} and {@code rot_0..3}, each one with 1
 * component. A source that lacks some of them, such as a mesh or any other point cloud, is written as opaque round
 * splats: each vertex has its color (white without colors, and its alpha as the opacity) and the size of
 * {@link #getDefaultScale()}. Each set of attributes is used only when it is complete ({@code f_dc} with 3 values,
 * {@code scale} with 3, {@code rot} with 4, {@code opacity} and a valid number of {@code f_rest}), otherwise the
 * defaults are used for the whole set. Chunks of a source that mixes chunks with and without splat attributes get
 * zeros in the missing ones, as in any {@link PointCloudWriter}.
 * <p>
 * Splat formats hold positions in single precision (or 24-bit fixed point), so this writer does not add the origin of
 * a point cloud source: positions are written as the chunks have them. {@link #setOrigin(double, double, double)}
 * does add an origin.
 */
abstract class AbstractSplatWriter extends PointCloudWriter {

    /**
     * Scale of the splats of a source that has none, by default.
     */
    public static final float DEFAULT_SCALE = 0.01f;

    /**
     * Features that splat formats hold.
     */
    private static final Set<GeometryFeature> HELD = Collections.unmodifiableSet(EnumSet.of(
            GeometryFeature.VERTEX_COLORS, GeometryFeature.COLOR_ALPHA, GeometryFeature.EXTRA_ATTRIBUTES));

    /**
     * Number of values of a position.
     */
    private static final int XYZ = 3;

    /**
     * Number of color components with alpha.
     */
    private static final int RGBA = 4;

    /**
     * Maximum value of an 8-bit color.
     */
    private static final int MAX_LEVEL = 255;

    /**
     * Scale of the splats of a source that has none.
     */
    private float defaultScale = DEFAULT_SCALE;

    /**
     * Constructor to write into a file.
     *
     * @param reader reader to read a 3D file.
     * @param file   file where the splats are written.
     */
    protected AbstractSplatWriter(final GeometryReader reader, final File file) {
        super(reader, file);
    }

    /**
     * Constructor to write into a file.
     *
     * @param reader   reader to read a 3D file.
     * @param file     file where the splats are written.
     * @param listener listener to be notified of progress changes or when writing starts or finishes.
     */
    protected AbstractSplatWriter(final GeometryReader reader, final File file,
                                  final GeometryWriterListener listener) {
        super(reader, file, listener);
    }

    /**
     * Constructor to write into a stream, which is flushed but not closed.
     *
     * @param reader reader to read a 3D file.
     * @param stream stream where the splats are written.
     */
    protected AbstractSplatWriter(final GeometryReader reader, final OutputStream stream) {
        super(reader, stream);
    }

    /**
     * Constructor to write into a stream, which is flushed but not closed.
     *
     * @param reader   reader to read a 3D file.
     * @param stream   stream where the splats are written.
     * @param listener listener to be notified of progress changes or when writing starts or finishes.
     */
    protected AbstractSplatWriter(final GeometryReader reader, final OutputStream stream,
                                  final GeometryWriterListener listener) {
        super(reader, stream, listener);
    }

    /**
     * Gets the scale of the splats of a source that has none.
     *
     * @return linear scale (the radius of the splat), {@link #DEFAULT_SCALE} by default.
     */
    public float getDefaultScale() {
        return defaultScale;
    }

    /**
     * Sets the scale of the splats of a source that has none.
     *
     * @param defaultScale linear scale, positive and finite.
     * @throws LockedException          if this writer is locked because it is processing a file.
     * @throws IllegalArgumentException if the scale is not positive and finite.
     */
    public void setDefaultScale(final float defaultScale) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        if (!(defaultScale > 0.0f) || !Float.isFinite(defaultScale)) {
            throw new IllegalArgumentException("default scale must be positive and finite");
        }
        this.defaultScale = defaultScale;
    }

    /**
     * Gets the origin that is added to positions: the one that has been set, or zeros. The origin of a point cloud
     * source is not used.
     *
     * @return origin.
     */
    @Override
    public double[] getOrigin() {
        return isOriginSet() ? super.getOrigin() : new double[XYZ];
    }

    /**
     * Gets the features that splat formats hold.
     *
     * @return colors, alpha and extra attributes.
     */
    @Override
    protected Set<GeometryFeature> getHeldFeatures() {
        return HELD;
    }

    /**
     * Indicates whether the format holds an attribute: those of splats, and the harmonics if
     * {@link #holdsHarmonics()}.
     *
     * @param name name of the attribute.
     * @return true if the attribute is written.
     */
    @Override
    protected boolean holdsAttribute(final String name) {
        if (GaussianSplats.OPACITY.equals(name) || isNameOf(name, GaussianSplats::dcName, GaussianSplats.CHANNELS)
                || isNameOf(name, GaussianSplats::scaleName, GaussianSplats.SCALE_COMPONENTS)
                || isNameOf(name, GaussianSplats::rotName, GaussianSplats.QUATERNION_COMPONENTS)) {
            return true;
        }
        return holdsHarmonics() && isNameOf(name, GaussianSplats::restName,
                GaussianSplats.harmonicsOf(GaussianSplats.MAX_DEGREE));
    }

    /**
     * Indicates whether the format holds the harmonics ({@code f_rest_*}).
     *
     * @return true if harmonics are written; true by default.
     */
    boolean holdsHarmonics() {
        return true;
    }

    /**
     * Indicates whether a name is one of those that a function gives for the first indices.
     *
     * @param name  name to check.
     * @param names function that gives the name of an index.
     * @param count number of indices.
     * @return true if one of the names is equal.
     */
    private static boolean isNameOf(final String name, final IntFunction<String> names,
                                    final int count) {
        for (var i = 0; i < count; i++) {
            if (names.apply(i).equals(name)) {
                return true;
            }
        }
        return false;
    }

    /**
     * View of the splats of a chunk, over the attributes of the 3DGS PLY convention, that gives the defaults of the
     * sets of attributes that the source lacks. Bind it to each chunk that is written (the chunk of
     * {@link PointCloudWriter#writePoints(OutputStream, Summary, DataChunk)} has every attribute of the summary).
     */
    static final class Splat {

        /**
         * Indicates whether the colors are in {@code f_dc}.
         */
        private final boolean dc;

        /**
         * Indicates whether there is an opacity.
         */
        private final boolean opacity;

        /**
         * Indicates whether there are scales.
         */
        private final boolean scale;

        /**
         * Indicates whether there are rotations.
         */
        private final boolean rotation;

        /**
         * Degree of the harmonics, 0 if there are none.
         */
        private final int degree;

        /**
         * Logarithm of the default scale.
         */
        private final float defaultLogScale;

        /**
         * Positions of the chunk.
         */
        private float[] positions;

        /**
         * Colors of the chunk, or null.
         */
        private short[] colors;

        /**
         * Number of components of the colors.
         */
        private int colorComponents;

        /**
         * Values of the {@code f_dc} attributes of the chunk, or null if the colors come from the vertices.
         */
        private float[][] dcValues;

        /**
         * Opacities of the chunk.
         */
        private float[] opacities;

        /**
         * Scales of the chunk, 3 attributes.
         */
        private float[][] scales;

        /**
         * Rotations of the chunk, 4 attributes.
         */
        private float[][] rotations;

        /**
         * Harmonics of the chunk.
         */
        private float[][] harmonics;

        /**
         * Constructor.
         *
         * @param summary      summary of the source, which says what attributes there are.
         * @param defaultScale linear scale of the splats without scales.
         */
        Splat(final Summary summary, final float defaultScale) {
            final var attributes = summary.getAttributes();
            dc = hasAll(attributes, GaussianSplats::dcName, GaussianSplats.CHANNELS);
            opacity = attributes.containsKey(GaussianSplats.OPACITY)
                    && attributes.get(GaussianSplats.OPACITY) == 1;
            scale = hasAll(attributes, GaussianSplats::scaleName, GaussianSplats.SCALE_COMPONENTS);
            rotation = hasAll(attributes, GaussianSplats::rotName, GaussianSplats.QUATERNION_COMPONENTS);
            var count = 0;
            while (attributes.containsKey(GaussianSplats.restName(count))
                    && attributes.get(GaussianSplats.restName(count)) == 1) {
                count++;
            }
            degree = Math.max(0, GaussianSplats.degreeOf(count));
            defaultLogScale = GaussianSplats.scaleToLog(defaultScale);
        }

        /**
         * Gets the degree of the harmonics.
         *
         * @return degree, 0 to 4; 0 if there are none or their number is not valid.
         */
        int getDegree() {
            return degree;
        }

        /**
         * Gets the number of harmonics of each splat.
         *
         * @return number of {@code f_rest} values.
         */
        int getHarmonicsCount() {
            return GaussianSplats.harmonicsOf(degree);
        }

        /**
         * Binds this view to a chunk.
         *
         * @param chunk chunk with every attribute of the summary, as given to {@code writePoints}.
         */
        void bind(final DataChunk chunk) {
            positions = chunk.getVerticesCoordinatesData();
            colors = chunk.isColorDataAvailable() ? chunk.getColorData() : null;
            colorComponents = chunk.getColorComponents();
            dcValues = dc ? valuesOf(chunk, GaussianSplats::dcName, GaussianSplats.CHANNELS) : null;
            opacities = opacity ? chunk.getVertexAttribute(GaussianSplats.OPACITY).getValues() : null;
            scales = scale ? valuesOf(chunk, GaussianSplats::scaleName, GaussianSplats.SCALE_COMPONENTS) : null;
            rotations = rotation ? valuesOf(chunk, GaussianSplats::rotName, GaussianSplats.QUATERNION_COMPONENTS)
                    : null;
            harmonics = degree > 0 ? valuesOf(chunk, GaussianSplats::restName, getHarmonicsCount()) : null;
        }

        /**
         * Gets the number of splats of the chunk.
         *
         * @return number of splats.
         */
        int getCount() {
            return positions.length / XYZ;
        }

        /**
         * Gets a coordinate of the position of a splat.
         *
         * @param splat splat.
         * @param axis  0 for x, 1 for y, 2 for z.
         * @return coordinate.
         */
        float getPosition(final int splat, final int axis) {
            return positions[splat * XYZ + axis];
        }

        /**
         * Gets the {@code f_dc} value of a channel of a splat: that of the attribute, or the one that gives the color
         * of the vertex (white if it has none).
         *
         * @param splat   splat.
         * @param channel 0 for red, 1 for green, 2 for blue.
         * @return value.
         */
        float getDc(final int splat, final int channel) {
            if (dcValues != null) {
                return dcValues[channel][splat];
            }
            return GaussianSplats.splatColorToDc(colors != null ? colors[splat * colorComponents + channel]
                    : MAX_LEVEL);
        }

        /**
         * Gets the opacity (logit): that of the attribute, or the alpha of the color of the vertex (opaque if it has
         * none).
         *
         * @param splat splat.
         * @return logit of the opacity.
         */
        float getOpacity(final int splat) {
            if (opacities != null) {
                return opacities[splat];
            }
            return GaussianSplats.alphaToLogit(colors != null && colorComponents == RGBA
                    ? colors[splat * RGBA + RGBA - 1] : MAX_LEVEL);
        }

        /**
         * Gets a scale (natural logarithm): that of the attribute, or the one of the default scale.
         *
         * @param splat splat.
         * @param axis  0 to 2.
         * @return logarithm of the scale.
         */
        float getScale(final int splat, final int axis) {
            return scales != null ? scales[axis][splat] : defaultLogScale;
        }

        /**
         * Gets a component of the rotation: those of the attribute, or the identity.
         *
         * @param splat     splat.
         * @param component 0 for w, 1 for x, 2 for y, 3 for z.
         * @return component, not normalized.
         */
        float getRotation(final int splat, final int component) {
            if (rotations != null) {
                return rotations[component][splat];
            }
            return component == 0 ? 1.0f : 0.0f;
        }

        /**
         * Gets a harmonic.
         *
         * @param splat splat.
         * @param index index of the {@code f_rest} attribute.
         * @return value.
         */
        float getHarmonic(final int splat, final int index) {
            return harmonics[index][splat];
        }

        /**
         * Indicates whether a set of attributes is in the summary, each one with 1 component.
         *
         * @param attributes components of the attributes by name.
         * @param names      function that gives the name of each one.
         * @param count      number of attributes of the set.
         * @return true if all are present.
         */
        private static boolean hasAll(final Map<String, Integer> attributes,
                                      final IntFunction<String> names, final int count) {
            for (var i = 0; i < count; i++) {
                final var components = attributes.get(names.apply(i));
                if (components == null || components != 1) {
                    return false;
                }
            }
            return true;
        }

        /**
         * Gets the values of a set of attributes of a chunk.
         *
         * @param chunk chunk.
         * @param names function that gives the name of each one.
         * @param count number of attributes of the set.
         * @return values of each attribute.
         */
        private static float[][] valuesOf(final DataChunk chunk, final IntFunction<String> names,
                                          final int count) {
            final var result = new float[count][];
            for (var i = 0; i < count; i++) {
                result[i] = chunk.getVertexAttribute(names.apply(i)).getValues();
            }
            return result;
        }
    }
}
