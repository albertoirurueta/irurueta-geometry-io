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

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Base class of the writers of point cloud formats (XYZ, PCD, E57 and LAS).
 * <p>
 * Point cloud formats hold points, and optionally normals, colors and attributes, but no faces. Only the vertices of
 * a mesh are written (also those that no face uses) and the features that the format cannot hold, such as
 * {@link GeometryFeature#TRIANGLES} or {@link GeometryFeature#LINES}, are reported through
 * {@link #getLostFeatures()}. Transforms of chunks are applied. Float colors are written as 8-bit sRGB colors when a
 * chunk has no other colors (and {@link GeometryFeature#FLOAT_COLORS} is reported as lost).
 * <p>
 * The headers of these formats need the number of points and their bounds before the points, and a source is read
 * only once. As {@link PLYWriter} does, writing has two steps: the source is staged in a temporary binary (version 3)
 * file made of the data that the format holds, and then the subclass writes its header from a {@link Summary} and
 * each staged chunk. The temporary file needs about the size of the points and is deleted when writing ends, also
 * after a failure. A partly written output file is deleted too.
 * <p>
 * Coordinates of chunks are relative to the origin of their source (see {@link PointCloudLoader}). Writers add an
 * origin back: the one set with {@link #setOrigin(double, double, double)}, otherwise the one of the source when it
 * is a {@link PointCloudLoader}, otherwise zeros. Chunks that lack data that other chunks have get 0 in normals and
 * attributes, and white in colors.
 */
public abstract class PointCloudWriter extends GeometryWriter {

    /**
     * Features that every point cloud format holds.
     */
    private static final Set<GeometryFeature> ALWAYS_HELD = Collections.unmodifiableSet(EnumSet.of(
            GeometryFeature.POINTS, GeometryFeature.TRANSFORMS, GeometryFeature.VERTEX_COLORS));

    /**
     * Prefix of the temporary file.
     */
    private static final String TEMPORARY_PREFIX = "pointcloud-staging-";

    /**
     * Suffix of the temporary file.
     */
    private static final String TEMPORARY_SUFFIX = ".tmp";

    /**
     * Number of values of a position or a normal.
     */
    private static final int XYZ = 3;

    /**
     * Number of color components without alpha.
     */
    private static final int RGB = 3;

    /**
     * Number of color components with alpha.
     */
    private static final int RGBA = 4;

    /**
     * Maximum value of an 8-bit color component.
     */
    private static final short MAX_LEVEL = 255;

    /**
     * File where the points are written, or null when they are written to a stream.
     */
    private final File file;

    /**
     * Folder of the temporary file, or null to use the default one.
     */
    private File temporaryFolder;

    /**
     * Indicates whether the origin has been set.
     */
    private boolean originSet;

    /**
     * X coordinate of the origin that has been set.
     */
    private double originX;

    /**
     * Y coordinate of the origin that has been set.
     */
    private double originY;

    /**
     * Z coordinate of the origin that has been set.
     */
    private double originZ;

    /**
     * Constructor to write into a file.
     *
     * @param loader loader to load a 3D file.
     * @param file   file where the points are written.
     */
    protected PointCloudWriter(final GeometryLoader loader, final File file) {
        super(loader, null);
        this.file = file;
    }

    /**
     * Constructor to write into a file.
     *
     * @param loader   loader to load a 3D file.
     * @param file     file where the points are written.
     * @param listener listener to be notified of progress changes or when writing starts or finishes.
     */
    protected PointCloudWriter(final GeometryLoader loader, final File file, final GeometryWriterListener listener) {
        super(loader, null, listener);
        this.file = file;
    }

    /**
     * Constructor to write into a stream, which is flushed but not closed.
     *
     * @param loader loader to load a 3D file.
     * @param stream stream where the points are written.
     */
    protected PointCloudWriter(final GeometryLoader loader, final OutputStream stream) {
        super(loader, stream);
        file = null;
    }

    /**
     * Constructor to write into a stream, which is flushed but not closed.
     *
     * @param loader   loader to load a 3D file.
     * @param stream   stream where the points are written.
     * @param listener listener to be notified of progress changes or when writing starts or finishes.
     */
    protected PointCloudWriter(final GeometryLoader loader, final OutputStream stream,
            final GeometryWriterListener listener) {
        super(loader, stream, listener);
        file = null;
    }

    /**
     * Gets the file where the points are written.
     *
     * @return output file, or null if the points are written to a stream.
     */
    public File getFile() {
        return file;
    }

    /**
     * Indicates if this writer is ready because a loader and an output have been provided.
     *
     * @return true if ready, false otherwise.
     */
    @Override
    public boolean isReady() {
        return loader != null && (file != null || stream != null);
    }

    /**
     * Gets the folder of the temporary file that stages the points.
     *
     * @return temporary folder, or null (default) to use the folder of the output file or, when writing to a stream,
     * the temporary folder of the system.
     */
    public File getTemporaryFolder() {
        return temporaryFolder;
    }

    /**
     * Sets the folder of the temporary file that stages the points, which needs about the size of the points.
     *
     * @param temporaryFolder temporary folder, or null to use the folder of the output file or, when writing to a
     *                        stream, the temporary folder of the system.
     * @throws LockedException if this writer is locked because it is processing a file.
     */
    public void setTemporaryFolder(final File temporaryFolder) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        this.temporaryFolder = temporaryFolder;
    }

    /**
     * Sets the origin that is added back to the coordinates of chunks, instead of the one of the source.
     *
     * @param x X coordinate of the origin.
     * @param y Y coordinate of the origin.
     * @param z Z coordinate of the origin.
     * @throws LockedException          if this writer is locked because it is processing a file.
     * @throws IllegalArgumentException if any value is not finite.
     */
    public void setOrigin(final double x, final double y, final double z) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) {
            throw new IllegalArgumentException("origin must be finite");
        }
        originX = x;
        originY = y;
        originZ = z;
        originSet = true;
    }

    /**
     * Clears the origin that has been set, so that the one of the source is used again.
     *
     * @throws LockedException if this writer is locked because it is processing a file.
     */
    public void clearOrigin() throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        originX = 0.0;
        originY = 0.0;
        originZ = 0.0;
        originSet = false;
    }

    /**
     * Indicates whether the origin has been set with {@link #setOrigin(double, double, double)}.
     *
     * @return true if the origin has been set, false if the one of the source is used.
     */
    public boolean isOriginSet() {
        return originSet;
    }

    /**
     * Gets the origin that is added back to the coordinates of chunks: the one that has been set, otherwise the one of
     * a {@link PointCloudLoader} source (known after its first chunk), otherwise zeros.
     *
     * @return a copy of the origin as an array with X, Y and Z.
     */
    public double[] getOrigin() {
        if (originSet) {
            return new double[]{originX, originY, originZ};
        }
        if (loader instanceof final PointCloudLoader source) {
            return source.getOrigin();
        }
        return new double[XYZ];
    }

    /**
     * Loads the points and writes them.
     *
     * @throws LoaderException   if loading fails, writing fails or a lost feature is found and this writer is strict.
     * @throws IOException       if an I/O error occurs, or the output file is the file read by the loader.
     * @throws NotReadyException if a loader or an output has not been provided.
     * @throws LockedException   if this writer is locked processing a file.
     */
    @Override
    public void write() throws LoaderException, IOException, NotReadyException, LockedException {
        checkCanWrite();
        if (file != null && isLoaderFile(file)) {
            throw new IOException("The output file is the file read by the loader");
        }
        runWriting(this::writeAll);
    }

    /**
     * Gets the features, besides points, transforms and vertex colors, that the format holds: normals, alpha of
     * colors and extra attributes. The others are reported as lost when a chunk has them.
     *
     * @return features that the format holds.
     */
    protected abstract Set<GeometryFeature> getHeldFeatures();

    /**
     * Indicates whether the format holds an extra attribute. It is only called when {@link #getHeldFeatures()}
     * contains {@link GeometryFeature#EXTRA_ATTRIBUTES}.
     *
     * @param name name of the attribute.
     * @return true if the attribute is held, false if it is lost.
     */
    protected abstract boolean holdsAttribute(String name);

    /**
     * Writes the header of the output.
     *
     * @param out     output.
     * @param summary totals found while staging the points.
     * @throws LoaderException if the points cannot be written in this format.
     * @throws IOException     if an I/O error occurs.
     */
    protected abstract void writeHeader(OutputStream out, Summary summary) throws LoaderException, IOException;

    /**
     * Writes the points of a staged chunk. Its coordinates are relative to the origin of the summary, and it has
     * normals when {@link Summary#hasNormals()}, colors (with alpha when {@link Summary#hasAlpha()}, otherwise
     * without it) when {@link Summary#hasColors()}, and every attribute of {@link Summary#getAttributes()} in the
     * same order and with the same number of components.
     *
     * @param out     output.
     * @param summary totals found while staging the points.
     * @param chunk   chunk of points whose missing data have been completed.
     * @throws LoaderException if the points cannot be written in this format.
     * @throws IOException     if an I/O error occurs.
     */
    protected abstract void writePoints(OutputStream out, Summary summary, DataChunk chunk)
            throws LoaderException, IOException;

    /**
     * Writes the end of the output, after all the points.
     *
     * @param out     output.
     * @param summary totals found while staging the points.
     * @throws LoaderException if the output cannot be finished.
     * @throws IOException     if an I/O error occurs.
     */
    protected abstract void writeEnd(OutputStream out, Summary summary) throws LoaderException, IOException;

    /**
     * Point clouds have no textures, so there is nothing to process.
     *
     * @param texture     reference to texture.
     * @param textureFile file where texture is temporarily copied.
     */
    @Override
    protected void processTextureFile(final Texture texture, final File textureFile) {
        // no action: textures are lost
    }

    /**
     * Loads the points into the temporary file and writes the output from it.
     *
     * @throws GeometryIOException   if loading or writing fails.
     * @throws IOException           if an I/O error occurs.
     * @throws NotReadyException     if the loader is not ready.
     * @throws NotAvailableException if a chunk is not available.
     */
    private void writeAll() throws GeometryIOException, IOException, NotReadyException, NotAvailableException {
        final var staged = createTemporaryFile();
        var opened = false;
        var finished = false;
        try {
            final var summary = stage(staged);
            final var output = file != null ? new GeometryOutput(file) : new GeometryOutput(stream);
            try (var out = output.open()) {
                opened = true;
                writeFile(out, staged, summary);
            }
            finished = true;
        } finally {
            Files.deleteIfExists(staged.toPath());
            if (opened && !finished && file != null) {
                Files.deleteIfExists(file.toPath());
            }
        }
    }

    /**
     * Creates the temporary file.
     *
     * @return created file.
     * @throws IOException if the file cannot be created.
     */
    private File createTemporaryFile() throws IOException {
        final File folder;
        if (temporaryFolder != null) {
            folder = temporaryFolder;
        } else if (file != null) {
            folder = file.getAbsoluteFile().getParentFile();
        } else {
            folder = null;
        }
        return File.createTempFile(TEMPORARY_PREFIX, TEMPORARY_SUFFIX, folder);
    }

    /**
     * First step: reports lost features, applies transforms and stores what the format holds in the temporary file.
     *
     * @param staged temporary file.
     * @return totals and data found.
     * @throws GeometryIOException   if loading fails or a feature is lost in strict mode.
     * @throws IOException           if an I/O error occurs.
     * @throws NotReadyException     if the loader is not ready.
     * @throws NotAvailableException if a chunk is not available.
     */
    private Summary stage(final File staged) throws GeometryIOException, IOException, NotReadyException,
            NotAvailableException {
        final var summary = new Summary();
        var first = true;
        try (var writer = new BinaryV3Writer(staged, ByteOrder.LITTLE_ENDIAN, false)) {
            final var iter = loader.load();
            while (iter.hasNext()) {
                final var chunk = iter.next();
                if (listener != null) {
                    listener.onChunkAvailable(this, chunk);
                }

                throwPendingLoss();
                final var vertexCount = ChunkChecks.check(chunk);
                reportLostFeatures(chunk);
                if (first) {
                    // loaders resolve their origin when they return their first chunk
                    summary.setOrigin(getOrigin());
                    first = false;
                }
                if (vertexCount > 0) {
                    final var applied = chunk.withTransformApplied();
                    writer.writeChunk(reduce(applied, vertexCount, summary));
                }
            }
            writer.finish();
        }

        if (first) {
            summary.setOrigin(originSet ? getOrigin() : new double[XYZ]);
        }
        return summary;
    }

    /**
     * Reports the features of a chunk that the format cannot hold.
     *
     * @param chunk chunk to be inspected.
     * @throws LostDataException if a feature is lost in strict mode.
     */
    private void reportLostFeatures(final DataChunk chunk) throws LostDataException {
        final var held = getHeldFeatures();
        for (final var feature : GeometryFeatures.of(chunk)) {
            if (ALWAYS_HELD.contains(feature)) {
                continue;
            }
            if (feature == GeometryFeature.EXTRA_ATTRIBUTES && held.contains(feature)) {
                for (final var attribute : chunk.getVertexAttributes()) {
                    if (!holdsAttribute(attribute.getName())) {
                        reportLost(feature);
                    }
                }
            } else if (!held.contains(feature)) {
                reportLost(feature);
            }
        }
    }

    /**
     * Gets a chunk of points made only of the data that the format holds, and adds it to the summary.
     *
     * @param chunk       chunk with its transform applied.
     * @param vertexCount number of vertices of the chunk.
     * @param summary     summary to be updated.
     * @return reduced chunk, which shares the arrays of the chunk when possible.
     * @throws LostDataException if the alpha of float colors is lost in strict mode.
     */
    private DataChunk reduce(final DataChunk chunk, final int vertexCount, final Summary summary)
            throws LostDataException {
        final var held = getHeldFeatures();
        final var result = new DataChunk();
        final var coords = chunk.getVerticesCoordinatesData();
        result.setVerticesCoordinatesData(coords);
        result.setPrimitiveType(PrimitiveType.POINTS);
        summary.addBounds(coords, result);

        if (held.contains(GeometryFeature.NORMALS) && chunk.isNormalsDataAvailable()) {
            result.setNormalsData(chunk.getNormalsData());
        }

        var alpha = false;
        final var components = chunk.getColorComponents();
        final var colors = chunk.isColorDataAvailable() ? chunk.getColorData() : colorsOfFloats(chunk);
        if (colors != null) {
            final var alphaFound = components == RGBA && hasTransparency(colors);
            if (alphaFound && !held.contains(GeometryFeature.COLOR_ALPHA)) {
                reportLost(GeometryFeature.COLOR_ALPHA);
            }
            alpha = alphaFound && held.contains(GeometryFeature.COLOR_ALPHA);
            final var reduced = reduceColors(colors, components, alpha ? RGBA : RGB);
            result.setColorComponents(alpha ? RGBA : RGB);
            result.setColorData(reduced);
        }

        if (held.contains(GeometryFeature.EXTRA_ATTRIBUTES)) {
            for (final var attribute : chunk.getVertexAttributes()) {
                if (holdsAttribute(attribute.getName())) {
                    result.addVertexAttribute(attribute);
                }
            }
        }

        summary.add(vertexCount, result, alpha);
        return result;
    }

    /**
     * Converts the float colors of a chunk into 8-bit sRGB colors.
     *
     * @param chunk chunk with float colors.
     * @return colors with the same number of components, or null if the chunk has no float colors.
     */
    private static short[] colorsOfFloats(final DataChunk chunk) {
        final var floats = chunk.getFloatColorData();
        if (floats == null) {
            return null;
        }
        final var components = chunk.getColorComponents();
        final var result = new short[floats.length];
        for (var i = 0; i < floats.length; i++) {
            final var isAlpha = components == RGBA && i % RGBA == RGBA - 1;
            result[i] = isAlpha ? toLevel(floats[i]) : MaterialConverter.toSrgb(floats[i]);
        }
        return result;
    }

    /**
     * Converts a linear component from 0 to 1 into an 8-bit one; a value that is not finite is 0.
     *
     * @param value component.
     * @return value from 0 to 255.
     */
    private static short toLevel(final float value) {
        if (!Float.isFinite(value)) {
            return 0;
        }
        return (short) Math.round(Math.min(Math.max(value, 0.0f), 1.0f) * MAX_LEVEL);
    }

    /**
     * Indicates whether any alpha component of colors with 4 components is not fully opaque.
     *
     * @param colors colors with 4 components.
     * @return true if any alpha is not 255.
     */
    private static boolean hasTransparency(final short[] colors) {
        for (var i = RGBA - 1; i < colors.length; i += RGBA) {
            if (colors[i] != MAX_LEVEL) {
                return true;
            }
        }
        return false;
    }

    /**
     * Gets colors with 3 or 4 components from colors with any number of them: colors with fewer than 3 components are
     * grey, and the alpha is 255 when it is required but missing.
     *
     * @param colors     colors.
     * @param components number of components of the colors.
     * @param required   number of components required, 3 or 4.
     * @return colors with the required number of components.
     */
    private static short[] reduceColors(final short[] colors, final int components, final int required) {
        if (components == required) {
            return colors;
        }
        final var count = colors.length / components;
        final var result = new short[count * required];
        for (var i = 0; i < count; i++) {
            final var source = i * components;
            final var target = i * required;
            for (var c = 0; c < RGB; c++) {
                result[target + c] = colors[source + (components >= RGB ? c : 0)];
            }
            if (required == RGBA) {
                result[target + RGB] = components == RGBA ? colors[source + RGB] : MAX_LEVEL;
            }
        }
        return result;
    }

    /**
     * Second step: writes the header, then the points read from the temporary file, and then the end.
     *
     * @param out     output.
     * @param staged  temporary file.
     * @param summary totals and data found.
     * @throws GeometryIOException   if reading the temporary file or writing fails.
     * @throws IOException           if an I/O error occurs.
     * @throws NotReadyException     if the loader is not ready.
     * @throws NotAvailableException if a chunk is not available.
     */
    private void writeFile(final OutputStream out, final File staged, final Summary summary)
            throws GeometryIOException, IOException, NotReadyException, NotAvailableException {
        writeHeader(out, summary);
        try (var reader = new BinaryLoader(staged)) {
            reader.setMaxVerticesInChunk(GeometryLoader.UNLIMITED_VERTICES);
            final var iter = reader.load();
            var written = 0L;
            while (iter.hasNext()) {
                final var chunk = complete(iter.next(), summary);
                writePoints(out, summary, chunk);
                written += chunk.getVerticesCoordinatesData().length / XYZ;
                if (listener != null && summary.pointCount > 0) {
                    listener.onWriteProgressChange(this, (float) written / summary.pointCount);
                }
            }
        }
        writeEnd(out, summary);
    }

    /**
     * Completes a staged chunk with the data that other chunks have: zeros in normals and attributes, and white
     * colors, with alpha as the summary says.
     *
     * @param chunk   staged chunk.
     * @param summary totals and data found.
     * @return completed chunk.
     */
    private static DataChunk complete(final DataChunk chunk, final Summary summary) {
        final var coords = chunk.getVerticesCoordinatesData();
        final var count = coords.length / XYZ;
        final var result = new DataChunk();
        result.setVerticesCoordinatesData(coords);
        result.setPrimitiveType(PrimitiveType.POINTS);

        if (summary.normals) {
            result.setNormalsData(chunk.isNormalsDataAvailable() ? chunk.getNormalsData() : new float[coords.length]);
        }

        if (summary.colors) {
            final var required = summary.alpha ? RGBA : RGB;
            final short[] colors;
            if (chunk.isColorDataAvailable()) {
                colors = reduceColors(chunk.getColorData(), chunk.getColorComponents(), required);
            } else {
                colors = new short[count * required];
                Arrays.fill(colors, MAX_LEVEL);
            }
            result.setColorComponents(required);
            result.setColorData(colors);
        }

        for (final var entry : summary.attributes.entrySet()) {
            final var components = entry.getValue();
            final var existing = chunk.getVertexAttribute(entry.getKey());
            result.addVertexAttribute(new VertexAttribute(entry.getKey(), components,
                    complete(existing, count, components)));
        }
        return result;
    }

    /**
     * Gets the values of an attribute with a number of components, padded with zeros.
     *
     * @param attribute  attribute of the chunk, or null if the chunk lacks it.
     * @param count      number of vertices.
     * @param components number of components required.
     * @return values with the required number of components.
     */
    private static float[] complete(final VertexAttribute attribute, final int count, final int components) {
        if (attribute == null) {
            return new float[count * components];
        }
        if (attribute.getComponents() == components) {
            return attribute.getValues();
        }
        final var source = attribute.getComponents();
        final var values = attribute.getValues();
        final var result = new float[count * components];
        for (var i = 0; i < count; i++) {
            System.arraycopy(values, i * source, result, i * components, source);
        }
        return result;
    }

    /**
     * Totals and data found while staging the points. The coordinates of staged chunks are relative to the origin,
     * while the bounds already have it added.
     */
    protected static final class Summary {

        /**
         * Number of points.
         */
        private long pointCount;

        /**
         * Origin that is added back to the coordinates.
         */
        private double[] origin = new double[XYZ];

        /**
         * Minimum coordinates with the origin added.
         */
        private final double[] min = {Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY};

        /**
         * Maximum coordinates with the origin added.
         */
        private final double[] max = {Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY};

        /**
         * True if any chunk has normals.
         */
        private boolean normals;

        /**
         * True if any chunk has colors.
         */
        private boolean colors;

        /**
         * True if any chunk has colors with alpha.
         */
        private boolean alpha;

        /**
         * Number of components of each attribute, by name, in order of appearance.
         */
        private final Map<String, Integer> attributes = new LinkedHashMap<>();

        /**
         * Constructor.
         */
        private Summary() {
        }

        /**
         * Gets the number of points.
         *
         * @return number of points.
         */
        public long getPointCount() {
            return pointCount;
        }

        /**
         * Gets the origin that is added back to the coordinates of chunks.
         *
         * @return a copy of the origin as an array with X, Y and Z.
         */
        public double[] getOrigin() {
            return origin.clone();
        }

        /**
         * Gets the minimum X coordinate of the points, with the origin added.
         *
         * @return minimum X, or 0 if there are no points.
         */
        public double getMinX() {
            return pointCount > 0 ? min[0] : 0.0;
        }

        /**
         * Gets the minimum Y coordinate of the points, with the origin added.
         *
         * @return minimum Y, or 0 if there are no points.
         */
        public double getMinY() {
            return pointCount > 0 ? min[1] : 0.0;
        }

        /**
         * Gets the minimum Z coordinate of the points, with the origin added.
         *
         * @return minimum Z, or 0 if there are no points.
         */
        public double getMinZ() {
            return pointCount > 0 ? min[2] : 0.0;
        }

        /**
         * Gets the maximum X coordinate of the points, with the origin added.
         *
         * @return maximum X, or 0 if there are no points.
         */
        public double getMaxX() {
            return pointCount > 0 ? max[0] : 0.0;
        }

        /**
         * Gets the maximum Y coordinate of the points, with the origin added.
         *
         * @return maximum Y, or 0 if there are no points.
         */
        public double getMaxY() {
            return pointCount > 0 ? max[1] : 0.0;
        }

        /**
         * Gets the maximum Z coordinate of the points, with the origin added.
         *
         * @return maximum Z, or 0 if there are no points.
         */
        public double getMaxZ() {
            return pointCount > 0 ? max[2] : 0.0;
        }

        /**
         * Indicates whether any chunk has normals.
         *
         * @return true if the points have normals.
         */
        public boolean hasNormals() {
            return normals;
        }

        /**
         * Indicates whether any chunk has colors.
         *
         * @return true if the points have colors.
         */
        public boolean hasColors() {
            return colors;
        }

        /**
         * Indicates whether any chunk has colors with alpha.
         *
         * @return true if colors have 4 components.
         */
        public boolean hasAlpha() {
            return alpha;
        }

        /**
         * Gets the number of components of each attribute that the format holds, by name, in order of appearance.
         *
         * @return unmodifiable map from the name of an attribute to its number of components.
         */
        public Map<String, Integer> getAttributes() {
            return Collections.unmodifiableMap(attributes);
        }

        /**
         * Sets the origin.
         *
         * @param newOrigin origin as an array with X, Y and Z.
         */
        private void setOrigin(final double[] newOrigin) {
            origin = newOrigin.clone();
        }

        /**
         * Accumulates the bounds of the coordinates of a chunk, and sets them (without the origin) in the chunk.
         *
         * @param coords coordinates of the chunk.
         * @param chunk  chunk whose bounds are set.
         */
        private void addBounds(final float[] coords, final DataChunk chunk) {
            final var localMin = new float[XYZ];
            final var localMax = new float[XYZ];
            Arrays.fill(localMin, Float.POSITIVE_INFINITY);
            Arrays.fill(localMax, Float.NEGATIVE_INFINITY);
            for (var i = 0; i < coords.length; i++) {
                final var axis = i % XYZ;
                localMin[axis] = Math.min(localMin[axis], coords[i]);
                localMax[axis] = Math.max(localMax[axis], coords[i]);
            }
            for (var axis = 0; axis < XYZ; axis++) {
                min[axis] = Math.min(min[axis], localMin[axis] + origin[axis]);
                max[axis] = Math.max(max[axis], localMax[axis] + origin[axis]);
            }
            chunk.setMinX(localMin[0]);
            chunk.setMinY(localMin[1]);
            chunk.setMinZ(localMin[2]);
            chunk.setMaxX(localMax[0]);
            chunk.setMaxY(localMax[1]);
            chunk.setMaxZ(localMax[2]);
        }

        /**
         * Adds the data of a reduced chunk.
         *
         * @param vertexCount number of points of the chunk.
         * @param chunk       reduced chunk.
         * @param chunkAlpha  true if the colors of the chunk have alpha.
         */
        private void add(final int vertexCount, final DataChunk chunk, final boolean chunkAlpha) {
            pointCount += vertexCount;
            normals |= chunk.isNormalsDataAvailable();
            colors |= chunk.isColorDataAvailable();
            alpha |= chunkAlpha;
            for (final var attribute : chunk.getVertexAttributes()) {
                attributes.merge(attribute.getName(), attribute.getComponents(), Math::max);
            }
        }
    }
}
