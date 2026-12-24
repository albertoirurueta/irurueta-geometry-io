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

import com.irurueta.geometry.io.internal.binary.BinaryV3Writer;
import com.irurueta.geometry.io.internal.core.ChunkChecks;
import com.irurueta.geometry.io.internal.core.GeometryFeatures;
import com.irurueta.geometry.io.internal.core.StagedWriting;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Base of the writers of meshes whose headers need totals (vertices, faces, lines, points) and the data that exists
 * before the data itself. A source is read only once, so writing has two steps, as {@link PLYWriter} and
 * {@link PointCloudWriter} do: the source is staged in a temporary binary (version 3) file made of what the format
 * holds, and then the subclass writes its output from a {@link MeshSummary} and each staged chunk. Transforms of
 * chunks are applied. The features that the format cannot hold, which {@link #getHeldFeatures()} declares, are
 * reported as lost (and fail the writing in strict mode). The temporary file needs about the size of the mesh and
 * is deleted when writing ends, also after a failure. A partly written output file is deleted too.
 * <p>
 * Float colors are written as 8-bit sRGB colors when a chunk has no other colors. Textures are never written: this
 * base does not request the images of the source.
 */
abstract class AbstractStagedMeshWriter extends GeometryWriter {

    /**
     * Features that no format needs to declare.
     */
    private static final Set<GeometryFeature> ALWAYS_HELD = Collections.unmodifiableSet(EnumSet.of(
            GeometryFeature.TRIANGLES, GeometryFeature.TRANSFORMS));

    /**
     * Prefix of the temporary file.
     */
    private static final String TEMPORARY_PREFIX = "mesh-staging-";

    /**
     * Number of values of a position or a normal.
     */
    private static final int XYZ = 3;

    /**
     * Number of values of a texture coordinate.
     */
    private static final int UV = 2;

    /**
     * Number of vertices of a triangle.
     */
    private static final int TRIANGLE = 3;

    /**
     * Number of vertices of a line.
     */
    private static final int LINE = 2;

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
     * File where the mesh is written, or null when it is written to a stream.
     */
    private final File file;

    /**
     * Folder of the temporary file, or null to use the default one.
     */
    private File temporaryFolder;

    /**
     * Constructor to write into a file.
     *
     * @param loader loader to load a 3D file.
     * @param file   file where the mesh is written.
     */
    protected AbstractStagedMeshWriter(final GeometryLoader loader, final File file) {
        super(loader, null);
        this.file = file;
    }

    /**
     * Constructor to write into a file.
     *
     * @param loader   loader to load a 3D file.
     * @param file     file where the mesh is written.
     * @param listener listener to be notified of progress changes or when writing starts or finishes.
     */
    protected AbstractStagedMeshWriter(final GeometryLoader loader, final File file,
                                       final GeometryWriterListener listener) {
        super(loader, null, listener);
        this.file = file;
    }

    /**
     * Constructor to write into a stream, which is flushed but not closed.
     *
     * @param loader loader to load a 3D file.
     * @param stream stream where the mesh is written.
     */
    protected AbstractStagedMeshWriter(final GeometryLoader loader, final OutputStream stream) {
        super(loader, stream);
        file = null;
    }

    /**
     * Constructor to write into a stream, which is flushed but not closed.
     *
     * @param loader   loader to load a 3D file.
     * @param stream   stream where the mesh is written.
     * @param listener listener to be notified of progress changes or when writing starts or finishes.
     */
    protected AbstractStagedMeshWriter(final GeometryLoader loader, final OutputStream stream,
                                       final GeometryWriterListener listener) {
        super(loader, stream, listener);
        file = null;
    }

    /**
     * Gets the file where the mesh is written.
     *
     * @return output file, or null if the mesh is written to a stream.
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
     * Gets the folder of the temporary file that stages the mesh.
     *
     * @return temporary folder, or null (default) to use the folder of the output file or, when writing to a stream,
     * the temporary folder of the system.
     */
    public File getTemporaryFolder() {
        return temporaryFolder;
    }

    /**
     * Sets the folder of the temporary file that stages the mesh, which needs about the size of the mesh.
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
     * Loads the mesh and writes it.
     *
     * @throws GeometryDataException if loading fails, the mesh cannot be written or a lost feature is found and this
     *                               writer is strict.
     * @throws IOException           if an I/O error occurs, or the output file is the file read by the loader.
     * @throws NotReadyException     if a loader or an output has not been provided.
     * @throws LockedException       if this writer is locked processing a file.
     */
    @Override
    public void write() throws GeometryDataException, IOException, NotReadyException, LockedException {
        checkCanWrite();
        if (file != null && isLoaderFile(file)) {
            throw new IOException("The output file is the file read by the loader");
        }
        runWriting(() -> StagedWriting.run(file, stream, temporaryFolder, TEMPORARY_PREFIX, this::stage,
                this::writeFile));
    }

    /**
     * Textures are lost, so nothing is done with their images.
     *
     * @param texture     reference to texture.
     * @param textureFile file containing the image.
     */
    @Override
    protected void processTextureFile(final Texture texture, final File textureFile) {
        // no action: textures are lost
    }


    /**
     * Gets the features that the format holds, besides triangles and transforms (which are always held): points,
     * lines, names, colors, alpha, normals, texture coordinates and extra attributes.
     *
     * @return features that are not lost.
     */
    abstract Set<GeometryFeature> getHeldFeatures();

    /**
     * Writes the output from the staged mesh.
     *
     * @param out     output.
     * @param staged  temporary file where the chunks are, in the order of the source. Open it with
     *                {@link #openStaged(File)}.
     * @param summary totals and properties found while staging.
     * @throws GeometryIOException   if reading the temporary file fails.
     * @throws IOException           if an I/O error occurs.
     * @throws NotReadyException     if the loader is not ready.
     * @throws NotAvailableException if a chunk is not available.
     */
    abstract void writeFile(OutputStream out, File staged, MeshSummary summary)
            throws GeometryIOException, IOException, NotReadyException, NotAvailableException;

    /**
     * Opens the temporary file, whose chunks are returned whole.
     *
     * @param staged temporary file.
     * @return loader of the temporary file.
     * @throws IOException     if the file cannot be opened.
     * @throws LockedException never, as the loader is new.
     */
    static BinaryLoader openStaged(final File staged) throws IOException, LockedException {
        final var result = new BinaryLoader(staged);
        result.setMaxVerticesInChunk(GeometryLoader.UNLIMITED_VERTICES);
        return result;
    }

    /**
     * Gets the indices of a staged chunk, which are consecutive when it has none.
     *
     * @param chunk chunk read from the temporary file.
     * @return indices.
     */
    static int[] indicesOf(final DataChunk chunk) {
        final var indices = chunk.getIndicesData();
        if (indices != null) {
            return indices;
        }
        final var result = new int[chunk.getVerticesCoordinatesData().length / XYZ];
        Arrays.setAll(result, i -> i);
        return result;
    }

    /**
     * Gets a copy of a staged chunk that has everything that the summary says that some chunk has: missing normals
     * and texture coordinates are 0, missing colors are white (and opaque), and missing attributes are 0.
     *
     * @param chunk   chunk read from the temporary file.
     * @param summary summary of the mesh.
     * @return completed chunk, which shares the arrays that it does not change.
     */
    static DataChunk complete(final DataChunk chunk, final MeshSummary summary) {
        final var coords = chunk.getVerticesCoordinatesData();
        final var count = coords.length / XYZ;
        final var result = new DataChunk();
        result.setVerticesCoordinatesData(coords);
        result.setPrimitiveType(chunk.getPrimitiveType());
        if (chunk.getIndicesData() != null) {
            result.setIndicesData(chunk.getIndicesData());
        }

        if (summary.hasNormals()) {
            result.setNormalsData(chunk.isNormalsDataAvailable() ? chunk.getNormalsData() : new float[coords.length]);
        }
        if (summary.hasTextureCoordinates()) {
            result.setTextureCoordinatesData(chunk.isTextureCoordinatesDataAvailable()
                    ? chunk.getTextureCoordinatesData() : new float[count * UV]);
        }
        if (summary.hasColors()) {
            final var required = summary.hasAlpha() ? RGBA : RGB;
            final short[] colors;
            if (chunk.isColorDataAvailable()) {
                colors = PointCloudWriter.reduceColors(chunk.getColorData(), chunk.getColorComponents(), required);
            } else {
                colors = new short[count * required];
                Arrays.fill(colors, MAX_LEVEL);
            }
            result.setColorComponents(required);
            result.setColorData(colors);
        }
        for (final var entry : summary.getAttributes().entrySet()) {
            final var components = entry.getValue();
            result.addVertexAttribute(new VertexAttribute(entry.getKey(), components,
                    PointCloudWriter.completeAttribute(chunk.getVertexAttribute(entry.getKey()), count, components)));
        }
        return result;
    }

    /**
     * Notifies the progress of the second step.
     *
     * @param done  number of vertices (or any unit) written.
     * @param total total number of units.
     */
    final void notifyWritten(final long done, final long total) {
        if (listener != null && total > 0) {
            listener.onWriteProgressChange(this, (float) done / total);
        }
    }

    /**
     * First step: reports lost features, applies transforms and stores what the format holds in the temporary file.
     *
     * @param staged temporary file.
     * @return totals and properties found.
     * @throws GeometryIOException   if loading fails or a feature is lost in strict mode.
     * @throws IOException           if an I/O error occurs.
     * @throws NotReadyException     if the loader is not ready.
     * @throws NotAvailableException if a chunk is not available.
     */
    private MeshSummary stage(final File staged) throws GeometryIOException, IOException, NotReadyException,
            NotAvailableException {
        final var summary = new MeshSummary();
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
                if (vertexCount > 0) {
                    writer.writeChunk(reduce(chunk.withTransformApplied(), vertexCount, summary));
                }
            }
            writer.finish();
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
            if (!ALWAYS_HELD.contains(feature) && !held.contains(feature)) {
                reportLost(feature);
            }
        }
    }

    /**
     * Gets a chunk made only of the data that the format holds, and adds it to the summary.
     *
     * @param chunk       chunk with its transform applied.
     * @param vertexCount number of vertices of the chunk.
     * @param summary     summary where the chunk is added.
     * @return reduced chunk, which shares the arrays of the chunk.
     * @throws LostDataException if the alpha of the colors is lost in strict mode.
     */
    private DataChunk reduce(final DataChunk chunk, final int vertexCount, final MeshSummary summary)
            throws LostDataException {
        final var held = getHeldFeatures();
        final var result = new DataChunk();
        result.setVerticesCoordinatesData(chunk.getVerticesCoordinatesData());
        result.setPrimitiveType(chunk.getPrimitiveType());
        if (chunk.getIndicesData() != null) {
            result.setIndicesData(chunk.getIndicesData());
        }
        if (held.contains(GeometryFeature.NORMALS) && chunk.isNormalsDataAvailable()) {
            result.setNormalsData(chunk.getNormalsData());
        }
        if (held.contains(GeometryFeature.TEXTURE_COORDINATES) && chunk.isTextureCoordinatesDataAvailable()) {
            result.setTextureCoordinatesData(chunk.getTextureCoordinatesData());
        }

        var alpha = false;
        if (held.contains(GeometryFeature.VERTEX_COLORS)) {
            final var components = chunk.getColorComponents();
            final var colors = chunk.isColorDataAvailable() ? chunk.getColorData()
                    : PointCloudWriter.colorsOfFloats(chunk);
            if (colors != null) {
                final var alphaFound = components == RGBA && PointCloudWriter.hasTransparency(colors);
                alpha = alphaFound && held.contains(GeometryFeature.COLOR_ALPHA);
                result.setColorComponents(alpha ? RGBA : RGB);
                result.setColorData(PointCloudWriter.reduceColors(colors, components, alpha ? RGBA : RGB));
            }
        }
        if (held.contains(GeometryFeature.EXTRA_ATTRIBUTES)) {
            for (final var attribute : chunk.getVertexAttributes()) {
                result.addVertexAttribute(attribute);
            }
        }
        summary.add(result, vertexCount, alpha);
        return result;
    }

    /**
     * Totals and properties found while staging the mesh.
     */
    static final class MeshSummary {

        /**
         * Number of vertices of all the chunks.
         */
        private long vertexCount;

        /**
         * Number of vertices of the chunks of points.
         */
        private long pointCount;

        /**
         * Number of triangles.
         */
        private long triangleCount;

        /**
         * Number of lines.
         */
        private long lineCount;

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
         * True if any chunk has texture coordinates.
         */
        private boolean textureCoordinates;

        /**
         * Number of components of each extra attribute, by name, in order of appearance.
         */
        private final Map<String, Integer> attributes = new LinkedHashMap<>();

        /**
         * Constructor.
         */
        private MeshSummary() {
        }

        /**
         * Gets the number of vertices of all the chunks, including the points.
         *
         * @return number of vertices.
         */
        long getVertexCount() {
            return vertexCount;
        }

        /**
         * Gets the number of points (vertices of the chunks of points).
         *
         * @return number of points.
         */
        long getPointCount() {
            return pointCount;
        }

        /**
         * Gets the number of triangles.
         *
         * @return number of triangles.
         */
        long getTriangleCount() {
            return triangleCount;
        }

        /**
         * Gets the number of lines.
         *
         * @return number of lines.
         */
        long getLineCount() {
            return lineCount;
        }

        /**
         * Indicates whether any chunk has normals.
         *
         * @return true if normals are written.
         */
        boolean hasNormals() {
            return normals;
        }

        /**
         * Indicates whether any chunk has colors.
         *
         * @return true if colors are written.
         */
        boolean hasColors() {
            return colors;
        }

        /**
         * Indicates whether any chunk has colors with alpha.
         *
         * @return true if colors have 4 components.
         */
        boolean hasAlpha() {
            return alpha;
        }

        /**
         * Indicates whether any chunk has texture coordinates.
         *
         * @return true if texture coordinates are written.
         */
        boolean hasTextureCoordinates() {
            return textureCoordinates;
        }

        /**
         * Gets the extra attributes.
         *
         * @return number of components of each attribute by name, in order of appearance, not modifiable.
         */
        Map<String, Integer> getAttributes() {
            return Collections.unmodifiableMap(attributes);
        }

        /**
         * Adds the data of a chunk.
         *
         * @param chunk         reduced chunk.
         * @param chunkVertices number of vertices of the chunk.
         * @param chunkAlpha    true if the chunk has colors with alpha.
         */
        private void add(final DataChunk chunk, final int chunkVertices, final boolean chunkAlpha) {
            vertexCount += chunkVertices;
            final var indices = chunk.getIndicesData();
            final var length = indices != null ? indices.length : chunkVertices;
            switch (chunk.getPrimitiveType()) {
                case POINTS -> pointCount += chunkVertices;
                case LINES -> lineCount += length / LINE;
                default -> triangleCount += length / TRIANGLE;
            }
            normals |= chunk.isNormalsDataAvailable();
            colors |= chunk.isColorDataAvailable();
            alpha |= chunkAlpha;
            textureCoordinates |= chunk.isTextureCoordinatesDataAvailable();
            for (final var attribute : chunk.getVertexAttributes()) {
                attributes.merge(attribute.getName(), attribute.getComponents(), Math::max);
            }
        }
    }
}
