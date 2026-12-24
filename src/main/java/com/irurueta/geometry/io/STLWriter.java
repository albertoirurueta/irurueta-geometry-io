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
package com.irurueta.geometry.io;

import com.irurueta.geometry.io.internal.core.ChunkChecks;
import com.irurueta.geometry.io.internal.core.GeometryFeatures;
import com.irurueta.geometry.io.internal.core.GeometryOutput;
import com.irurueta.geometry.io.internal.core.WriterHooks;
import java.io.BufferedOutputStream;
import java.io.BufferedWriter;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.EnumSet;

/**
 * Reads a 3D object and writes it as an STL file, either binary (default) or ASCII.
 * <p>
 * STL is a triangle soup: only the positions of the vertices and a normal for each facet are written. Normals, names
 * (ASCII only, as the solid name) and colours are the only other data that STL can hold. Everything else that the
 * source has is dropped and reported (see {@link #getLostFeatures()}), or makes {@link #write()} fail when this writer
 * is strict. Chunks of points and lines cannot be written: they are skipped and reported as lost.
 * <p>
 * The normal of a facet is the normal of its three vertices when they are equal and not zero. Otherwise it is the
 * normalised cross product of its edges (zero for a degenerate facet), and the normals are reported as lost when the
 * three normals of the source differ. Transforms of the chunks are applied to a copy of the chunk, so the geometry is
 * kept and transforms are not reported.
 * <p>
 * Binary files have an 80 byte header that does not start with {@code solid} and has neither {@code COLOR=} nor
 * {@code MATERIAL=}, a facet count and 50 bytes for each facet, in little-endian order. Facet colours are written when
 * enabled with the VisCAM convention (bit 15 set, then red, green and blue with 5 bits each), and a colour that changes
 * when stored (because the vertices of a facet differ or it does not fit in 5 bits) is reported as lost. When writing
 * to a file the facet count is patched at the end, and when writing to a stream the facets are staged in a temporary
 * file, which is deleted when writing ends. Memory is bounded by a small buffer, never by the size of the mesh.
 * <p>
 * ASCII files hold a solid for each run of chunks with the same name, and no colours.
 * <p>
 * If writing fails, the output is left incomplete. When writing to a file, it can not be the file read by the loader.
 */
public class STLWriter extends GeometryWriter {

    /**
     * Default value of the ASCII option: binary files are written.
     */
    public static final boolean DEFAULT_ASCII_ENABLED = false;

    /**
     * Default value of the facet colours option: colours are not written, and are reported as lost.
     */
    public static final boolean DEFAULT_FACET_COLORS_ENABLED = false;

    /**
     * Size in bytes of the header of a binary file.
     */
    private static final int HEADER_SIZE = 80;

    /**
     * Size in bytes of the facet count of a binary file.
     */
    private static final int COUNT_SIZE = 4;

    /**
     * Size in bytes of a facet of a binary file.
     */
    private static final int FACET_SIZE = 50;

    /**
     * Number of facets that fit in the buffer used to write binary files.
     */
    private static final int FACETS_IN_BUFFER = 1024;

    /**
     * Maximum number of facets that a binary file can hold.
     */
    private static final long MAX_FACETS = 0xFFFFFFFFL;

    /**
     * Text of the header of binary files.
     */
    private static final String BINARY_HEADER = "Binary STL written by irurueta-geometry-io";

    /**
     * Prefix of the temporary files used to stage facets.
     */
    private static final String TEMPORARY_PREFIX = "stl";

    /**
     * Suffix of the temporary files used to stage facets.
     */
    private static final String TEMPORARY_SUFFIX = ".tmp";

    /**
     * Keyword that starts a solid of ASCII files.
     */
    private static final String SOLID = "solid";

    /**
     * Keyword that ends a solid of ASCII files.
     */
    private static final String END_SOLID = "endsolid";

    /**
     * Line separator of ASCII files.
     */
    private static final String NEW_LINE = "\n";

    /**
     * Line separator of ASCII files as a character.
     */
    private static final char NEW_LINE_CHAR = '\n';

    /**
     * Number of coordinates of a vertex or components of a normal.
     */
    private static final int XYZ = 3;

    /**
     * Number of vertices of a facet.
     */
    private static final int VERTICES_PER_FACET = 3;

    /**
     * Bit of the attribute of a facet that tells that it has a colour.
     */
    private static final int ATTRIBUTE_COLOR_FLAG = 0x8000;

    /**
     * Number of bits of each colour channel of the attribute of a facet.
     */
    private static final int ATTRIBUTE_CHANNEL_BITS = 5;

    /**
     * Maximum value of a colour channel of the attribute of a facet.
     */
    private static final float ATTRIBUTE_CHANNEL_MAX = 31.0f;

    /**
     * Maximum value of a colour channel.
     */
    private static final float COLOR_MAX = 255.0f;

    /**
     * Minimum number of color components needed to have separate red, green and blue values.
     */
    private static final int RGB_COMPONENTS = 3;

    /**
     * Features that STL never holds, other than the ones that depend on the chunk or the options.
     */
    private static final EnumSet<GeometryFeature> ALWAYS_LOST = EnumSet.complementOf(EnumSet.of(GeometryFeature.NORMALS,
            GeometryFeature.NAMES, GeometryFeature.VERTEX_COLORS, GeometryFeature.TRANSFORMS, GeometryFeature.POINTS,
            GeometryFeature.LINES, GeometryFeature.TRIANGLES));

    /**
     * File where trans-coded data will be written to, or null when writing to a stream.
     */
    private final File file;

    /**
     * Indicates whether ASCII files are written instead of binary ones.
     */
    private boolean asciiEnabled = DEFAULT_ASCII_ENABLED;

    /**
     * Indicates whether facet colours are written in binary files.
     */
    private boolean facetColorsEnabled = DEFAULT_FACET_COLORS_ENABLED;

    /**
     * Folder where facets are staged when writing a binary file to a stream, or null to use the one of the system.
     */
    private File temporaryFolder;

    /**
     * Constructor.
     *
     * @param loader loader to load a 3D file.
     * @param file   file where trans-coded data will be written to. It is truncated if it exists.
     */
    public STLWriter(final GeometryLoader loader, final File file) {
        super(loader, null);
        this.file = file;
    }

    /**
     * Constructor.
     *
     * @param loader   loader to load a 3D file.
     * @param file     file where trans-coded data will be written to. It is truncated if it exists.
     * @param listener listener to be notified of progress changes, of lost features, or when transcoding process
     *                 starts or finishes.
     */
    public STLWriter(final GeometryLoader loader, final File file, final GeometryWriterListener listener) {
        super(loader, null, listener);
        this.file = file;
    }

    /**
     * Constructor.
     *
     * @param loader loader to load a 3D file.
     * @param stream stream where trans-coded data will be written to. It is flushed but never closed.
     */
    public STLWriter(final GeometryLoader loader, final OutputStream stream) {
        super(loader, stream);
        this.file = null;
    }

    /**
     * Constructor.
     *
     * @param loader   loader to load a 3D file.
     * @param stream   stream where trans-coded data will be written to. It is flushed but never closed.
     * @param listener listener to be notified of progress changes, of lost features, or when transcoding process
     *                 starts or finishes.
     */
    public STLWriter(final GeometryLoader loader, final OutputStream stream, final GeometryWriterListener listener) {
        super(loader, stream, listener);
        this.file = null;
    }

    /**
     * Gets the file where trans-coded data will be written to.
     *
     * @return output file, or null if this writer writes to a stream.
     */
    public File getFile() {
        return file;
    }

    /**
     * Indicates whether this writer has a loader and either a file or a stream.
     *
     * @return true if ready to write, false otherwise.
     */
    @Override
    public boolean isReady() {
        return loader != null && (file != null || stream != null);
    }

    /**
     * Indicates whether ASCII files are written instead of binary ones.
     *
     * @return true to write ASCII files, false (default) to write binary files.
     */
    public boolean isAsciiEnabled() {
        return asciiEnabled;
    }

    /**
     * Sets whether ASCII files are written instead of binary ones.
     *
     * @param asciiEnabled true to write ASCII files, false to write binary files.
     * @throws LockedException if this writer is writing.
     */
    public void setAsciiEnabled(final boolean asciiEnabled) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        this.asciiEnabled = asciiEnabled;
    }

    /**
     * Indicates whether the colour of each facet is written in binary files, using the VisCAM convention. If disabled,
     * the colours of the source are reported as lost. ASCII files never hold colours.
     *
     * @return true if facet colours are written, false (default) otherwise.
     */
    public boolean isFacetColorsEnabled() {
        return facetColorsEnabled;
    }

    /**
     * Sets whether the colour of each facet is written in binary files.
     *
     * @param facetColorsEnabled true to write facet colours.
     * @throws LockedException if this writer is writing.
     */
    public void setFacetColorsEnabled(final boolean facetColorsEnabled) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        this.facetColorsEnabled = facetColorsEnabled;
    }

    /**
     * Gets the folder where facets are staged when a binary file is written to a stream.
     *
     * @return temporary folder, or null (default) to use the one of the system.
     */
    public File getTemporaryFolder() {
        return temporaryFolder;
    }

    /**
     * Sets the folder where facets are staged when a binary file is written to a stream. It needs free space of about
     * the size of the output.
     *
     * @param temporaryFolder temporary folder, or null to use the one of the system.
     * @throws LockedException if this writer is writing.
     */
    public void setTemporaryFolder(final File temporaryFolder) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        this.temporaryFolder = temporaryFolder;
    }

    /**
     * Processes input file provided to loader and writes it trans-coded into the output.
     * <p>
     * If writing fails, the output is left incomplete. The loader is unlocked when this method ends, so it can be
     * configured and used again also after a failure.
     *
     * @throws GeometryDataException if 3D file loading fails, a chunk is inconsistent, a binary file would need more
     *                               than 2^32 - 1 facets, or a feature is lost and this writer is strict
     *                               ({@link LostDataException}).
     * @throws IOException           if an I/O error occurs, or the output file is the file read by the loader.
     * @throws NotReadyException     if this writer is not ready because either a loader or an output has not been
     *                               provided.
     * @throws LockedException       if this writer is locked processing a file.
     */
    @Override
    public void write() throws GeometryDataException, IOException, NotReadyException, LockedException {
        checkCanWrite();
        if (file != null && isLoaderFile(file)) {
            throw new IOException("The output file is the file read by the loader");
        }

        runWriting(() -> {
            final var output = file != null ? new GeometryOutput(file) : new GeometryOutput(stream);
            if (asciiEnabled) {
                writeAscii(output);
            } else if (file != null) {
                writeBinaryToFile(output);
            } else {
                writeBinaryToStream(output);
            }
        });
    }

    /**
     * Textures are not held by STL, so images are ignored. They are reported as lost with the chunks that use them.
     *
     * @param texture     reference to texture.
     * @param textureFile file where texture is temporarily copied.
     */
    @Override
    protected void processTextureFile(final Texture texture, final File textureFile) {
        // STL has no textures
    }

    /**
     * Gets the material library of an OBJ file from the folder of the source file when there is no listener, so
     * the materials of the source are found and reported as lost, as STL holds none of them.
     *
     * @param sourceLoader OBJ loader requesting the material library.
     * @param path         path of the material library as found in the OBJ file.
     * @return material loader, or null if the library does not exist.
     */
    @Override
    OBJMaterialLoader defaultMaterialLoader(final OBJLoader sourceLoader, final String path) {
        try {
            return new OBJMaterialLoader(WriterHooks.resolveMaterialLibrary(sourceLoader.file, path),
                    (MaterialLoaderListener) getInternalListeners());
        } catch (final IOException ex) {
            return null;
        }
    }

    /**
     * Writes an ASCII file.
     *
     * @param output destination.
     * @throws GeometryIOException if loading or writing fails.
     * @throws IOException         if an I/O error occurs.
     * @throws NotReadyException   if the loader is not ready.
     * @throws NotAvailableException if a chunk is not available.
     */
    private void writeAscii(final GeometryOutput output) throws GeometryIOException, IOException, NotReadyException,
            NotAvailableException {
        try (var out = new BufferedWriter(new OutputStreamWriter(output.open(), StandardCharsets.UTF_8))) {
            final var sink = new AsciiSink(out);
            writeChunks(sink);
            sink.finish();
        }
    }

    /**
     * Writes a binary file, whose facet count is patched at the end.
     *
     * @param output destination.
     * @throws GeometryIOException if loading or writing fails.
     * @throws IOException         if an I/O error occurs.
     * @throws NotReadyException   if the loader is not ready.
     * @throws NotAvailableException if a chunk is not available.
     */
    private void writeBinaryToFile(final GeometryOutput output) throws GeometryIOException, IOException,
            NotReadyException, NotAvailableException {
        final long count;
        try (var out = output.open()) {
            out.write(header(0L));
            final var sink = new BinarySink(out);
            writeChunks(sink);
            sink.finish();
            count = sink.count;
        }

        try (var access = new RandomAccessFile(file, "rw")) {
            access.seek(HEADER_SIZE);
            access.write(countBytes(count));
        }
    }

    /**
     * Writes a binary file to a stream, staging the facets in a temporary file to know their count.
     *
     * @param output destination.
     * @throws GeometryIOException if loading or writing fails.
     * @throws IOException         if an I/O error occurs.
     * @throws NotReadyException   if the loader is not ready.
     * @throws NotAvailableException if a chunk is not available.
     */
    private void writeBinaryToStream(final GeometryOutput output) throws GeometryIOException, IOException,
            NotReadyException, NotAvailableException {
        final var staged = File.createTempFile(TEMPORARY_PREFIX, TEMPORARY_SUFFIX, temporaryFolder);
        try {
            final long count;
            try (var out = new BufferedOutputStream(Files.newOutputStream(staged.toPath()),
                    GeometryOutput.BUFFER_SIZE)) {
                final var sink = new BinarySink(out);
                writeChunks(sink);
                sink.finish();
                count = sink.count;
            }

            try (var out = output.open()) {
                out.write(header(count));
                Files.copy(staged.toPath(), out);
            }
        } finally {
            Files.deleteIfExists(staged.toPath());
        }
    }

    /**
     * Loads the mesh and writes the facets of every chunk of triangles.
     *
     * @param sink destination of facets.
     * @throws GeometryIOException if loading or writing fails.
     * @throws IOException         if an I/O error occurs.
     * @throws NotReadyException   if the loader is not ready.
     * @throws NotAvailableException if a chunk is not available.
     */
    private void writeChunks(final FacetSink sink) throws GeometryIOException, IOException, NotReadyException,
            NotAvailableException {
        final var iter = loader.load();
        while (iter.hasNext()) {
            final var chunk = iter.next();
            if (listener != null) {
                listener.onChunkAvailable(this, chunk);
            }

            throwPendingLoss();
            final var vertexCount = ChunkChecks.check(chunk);
            reportLostFeatures(chunk);
            if (chunk.getPrimitiveType() == PrimitiveType.TRIANGLES) {
                writeTriangles(chunk.withTransformApplied(), vertexCount, sink);
            }
        }
    }

    /**
     * Reports the features of a chunk that STL cannot hold, except the colours that change when stored, which are
     * checked when facets are encoded. Chunks that are skipped (points and lines) report their primitive type and the
     * features that STL never holds, but not the names and colours, which STL could have held.
     *
     * @param chunk chunk about to be written.
     * @throws LostDataException if this writer is strict and a feature is lost.
     */
    private void reportLostFeatures(final DataChunk chunk) throws LostDataException {
        final var skipped = chunk.getPrimitiveType() != PrimitiveType.TRIANGLES;
        for (final var feature : GeometryFeatures.of(chunk)) {
            final boolean lost = switch (feature) {
                case POINTS, LINES -> true;
                case NAMES -> !skipped && !asciiEnabled;
                case VERTEX_COLORS -> !skipped && !isBinaryWithFacetColors();
                default -> ALWAYS_LOST.contains(feature);
            };
            if (lost) {
                reportLost(feature);
            }
        }
    }

    /**
     * Indicates whether the colours of facets are written.
     *
     * @return true if the output is binary and facet colours are enabled.
     */
    private boolean isBinaryWithFacetColors() {
        return !asciiEnabled && facetColorsEnabled;
    }

    /**
     * Writes the facets of a chunk of triangles.
     *
     * @param chunk       chunk with the transform applied.
     * @param vertexCount number of vertices of the chunk.
     * @param sink        destination of facets.
     * @throws GeometryIOException if the number of facets is too large.
     * @throws IOException         if an I/O error occurs.
     */
    private void writeTriangles(final DataChunk chunk, final int vertexCount, final FacetSink sink)
            throws GeometryIOException, IOException {
        final var coords = chunk.getVerticesCoordinatesData();
        final var normals = chunk.getNormalsData();
        final var indices = chunk.getIndicesData();
        final var colors = isBinaryWithFacetColors() && chunk.isColorDataAvailable() ? chunk.getColorData() : null;
        final var colorComponents = chunk.getColorComponents();

        sink.startChunk(chunk.isNameAvailable() ? sanitize(chunk.getName()) : "");

        final var facetCount = (indices != null ? indices.length : vertexCount) / VERTICES_PER_FACET;
        final var normal = new float[XYZ];
        final var vertices = new int[VERTICES_PER_FACET];
        for (var facet = 0; facet < facetCount; facet++) {
            for (var k = 0; k < VERTICES_PER_FACET; k++) {
                final var position = facet * VERTICES_PER_FACET + k;
                vertices[k] = indices != null ? indices[position] : position;
            }

            if (facetNormal(coords, normals, vertices, normal)) {
                reportLost(GeometryFeature.NORMALS);
            }
            final var attribute = colors != null ? facetAttribute(colors, colorComponents, vertices) : 0;
            sink.facet(normal, coords, vertices, attribute);
        }
    }

    /**
     * Computes the normal of a facet.
     *
     * @param coords   coordinates of the vertices.
     * @param normals  normals of the vertices, or null.
     * @param vertices indices of the three vertices of the facet.
     * @param result   array where the normal is stored.
     * @return true if the source has normals and the three of them differ.
     */
    private static boolean facetNormal(final float[] coords, final float[] normals, final int[] vertices,
                                       final float[] result) {
        var differ = false;
        if (normals != null) {
            final var first = vertices[0] * XYZ;
            final var second = vertices[1] * XYZ;
            final var third = vertices[2] * XYZ;
            final var equal = same(normals, first, second) && same(normals, first, third);
            differ = !equal;
            final var zero = normals[first] == 0.0f && normals[first + 1] == 0.0f && normals[first + 2] == 0.0f;
            if (equal && !zero) {
                System.arraycopy(normals, first, result, 0, XYZ);
                return false;
            }
        }

        crossProduct(coords, vertices, result);
        return differ;
    }

    /**
     * Indicates whether two normals are equal.
     *
     * @param normals normals of the vertices.
     * @param a       offset of the first normal.
     * @param b       offset of the second normal.
     * @return true if equal.
     */
    private static boolean same(final float[] normals, final int a, final int b) {
        return normals[a] == normals[b] && normals[a + 1] == normals[b + 1] && normals[a + 2] == normals[b + 2];
    }

    /**
     * Computes the normalised cross product of the edges of a facet.
     *
     * @param coords   coordinates of the vertices.
     * @param vertices indices of the three vertices of the facet.
     * @param result   array where the normal is stored, which is zero for a degenerate facet.
     */
    private static void crossProduct(final float[] coords, final int[] vertices, final float[] result) {
        final var o = vertices[0] * XYZ;
        final var p = vertices[1] * XYZ;
        final var q = vertices[2] * XYZ;
        final double ux = (double) coords[p] - coords[o];
        final double uy = (double) coords[p + 1] - coords[o + 1];
        final double uz = (double) coords[p + 2] - coords[o + 2];
        final double vx = (double) coords[q] - coords[o];
        final double vy = (double) coords[q + 1] - coords[o + 1];
        final double vz = (double) coords[q + 2] - coords[o + 2];

        final var nx = uy * vz - uz * vy;
        final var ny = uz * vx - ux * vz;
        final var nz = ux * vy - uy * vx;
        final var norm = Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (norm > 0.0 && Double.isFinite(norm)) {
            result[0] = (float) (nx / norm);
            result[1] = (float) (ny / norm);
            result[2] = (float) (nz / norm);
        } else {
            result[0] = 0.0f;
            result[1] = 0.0f;
            result[2] = 0.0f;
        }
    }

    /**
     * Computes the attribute bytes of a facet using the VisCAM convention, and reports the colours as lost when they
     * change.
     *
     * @param colors     colours of the vertices.
     * @param components colour components of each vertex.
     * @param vertices   indices of the three vertices of the facet.
     * @return attribute bytes.
     * @throws LostDataException if this writer is strict and the colour changes.
     */
    private int facetAttribute(final short[] colors, final int components, final int[] vertices)
            throws LostDataException {
        var attribute = ATTRIBUTE_COLOR_FLAG;
        var changes = false;
        for (var channel = 0; channel < RGB_COMPONENTS; channel++) {
            final var component = components >= RGB_COMPONENTS ? channel : 0;
            final var first = channelValue(colors, components, vertices[0], component);
            var sum = (double) first;
            for (var k = 1; k < VERTICES_PER_FACET; k++) {
                final var value = channelValue(colors, components, vertices[k], component);
                changes |= value != first;
                sum += value;
            }
            final var quantized = Math.round((float) (sum / VERTICES_PER_FACET) * ATTRIBUTE_CHANNEL_MAX / COLOR_MAX);
            changes |= Math.round(quantized * COLOR_MAX / ATTRIBUTE_CHANNEL_MAX) != first;
            // red goes in the highest bits and blue in the lowest ones
            attribute |= quantized << ((RGB_COMPONENTS - 1 - channel) * ATTRIBUTE_CHANNEL_BITS);
        }
        if (changes) {
            reportLost(GeometryFeature.VERTEX_COLORS);
        }
        return attribute;
    }

    /**
     * Gets a colour component of a vertex clamped to the range 0-255.
     *
     * @param colors     colours of the vertices.
     * @param components colour components of each vertex.
     * @param vertex     index of the vertex.
     * @param component  component to read.
     * @return value between 0 and 255.
     */
    private static int channelValue(final short[] colors, final int components, final int vertex,
                                    final int component) {
        return Math.max(0, Math.min((int) COLOR_MAX, colors[vertex * components + component]));
    }

    /**
     * Replaces control characters of a name, which would break the lines of an ASCII file.
     *
     * @param name name of a chunk.
     * @return name without control characters.
     */
    private static String sanitize(final String name) {
        if (name == null) {
            return "";
        }
        final var builder = new StringBuilder(name.length());
        for (var i = 0; i < name.length(); i++) {
            final var c = name.charAt(i);
            builder.append(Character.isISOControl(c) ? ' ' : c);
        }
        return builder.toString();
    }

    /**
     * Builds the header and facet count of a binary file.
     *
     * @param count number of facets.
     * @return 84 bytes.
     */
    private static byte[] header(final long count) {
        final var result = new byte[HEADER_SIZE + COUNT_SIZE];
        final var text = BINARY_HEADER.getBytes(StandardCharsets.US_ASCII);
        System.arraycopy(text, 0, result, 0, text.length);
        System.arraycopy(countBytes(count), 0, result, HEADER_SIZE, COUNT_SIZE);
        return result;
    }

    /**
     * Encodes a facet count as an unsigned little-endian integer.
     *
     * @param count number of facets, up to 2^32 - 1.
     * @return 4 bytes.
     */
    private static byte[] countBytes(final long count) {
        return ByteBuffer.allocate(COUNT_SIZE).order(ByteOrder.LITTLE_ENDIAN).putInt((int) count).array();
    }

    /**
     * Destination of the facets of the chunks.
     */
    private interface FacetSink {

        /**
         * Starts a chunk of triangles.
         *
         * @param name name of the chunk, empty if it has none.
         * @throws IOException if an I/O error occurs.
         */
        void startChunk(String name) throws IOException;

        /**
         * Writes a facet.
         *
         * @param normal    normal of the facet.
         * @param coords    coordinates of the vertices of the chunk.
         * @param vertices  indices of the three vertices of the facet.
         * @param attribute attribute bytes (binary files only).
         * @throws GeometryIOException if the number of facets is too large.
         * @throws IOException         if an I/O error occurs.
         */
        void facet(float[] normal, float[] coords, int[] vertices, int attribute)
                throws GeometryIOException, IOException;

        /**
         * Finishes the output.
         *
         * @throws IOException if an I/O error occurs.
         */
        void finish() throws IOException;
    }

    /**
     * Writes facets of a binary file through a reused buffer.
     */
    private static final class BinarySink implements FacetSink {

        /**
         * Stream receiving the facets.
         */
        private final OutputStream out;

        /**
         * Reused buffer.
         */
        private final ByteBuffer buffer = ByteBuffer.allocate(FACETS_IN_BUFFER * FACET_SIZE)
                .order(ByteOrder.LITTLE_ENDIAN);

        /**
         * Number of facets written.
         */
        private long count;

        /**
         * Constructor.
         *
         * @param out stream receiving the facets.
         */
        BinarySink(final OutputStream out) {
            this.out = out;
        }

        /**
         * Does nothing, as binary files hold no names.
         *
         * @param name name of the chunk.
         */
        @Override
        public void startChunk(final String name) {
            // no names in binary files
        }

        /**
         * Writes a facet.
         *
         * @param normal    normal of the facet.
         * @param coords    coordinates of the vertices of the chunk.
         * @param vertices  indices of the three vertices of the facet.
         * @param attribute attribute bytes.
         * @throws GeometryIOException if more than 2^32 - 1 facets are written.
         * @throws IOException         if an I/O error occurs.
         */
        @Override
        public void facet(final float[] normal, final float[] coords, final int[] vertices, final int attribute)
                throws GeometryIOException, IOException {
            if (++count > MAX_FACETS) {
                throw new GeometryDataException("Binary STL files hold at most 2^32 - 1 facets");
            }
            if (buffer.remaining() < FACET_SIZE) {
                flush();
            }
            for (final var value : normal) {
                buffer.putFloat(value);
            }
            for (final var vertex : vertices) {
                final var offset = vertex * XYZ;
                buffer.putFloat(coords[offset]).putFloat(coords[offset + 1]).putFloat(coords[offset + 2]);
            }
            buffer.putShort((short) attribute);
        }

        /**
         * Writes what is left in the buffer.
         *
         * @throws IOException if an I/O error occurs.
         */
        @Override
        public void finish() throws IOException {
            flush();
        }

        /**
         * Writes the buffer and clears it.
         *
         * @throws IOException if an I/O error occurs.
         */
        private void flush() throws IOException {
            out.write(buffer.array(), 0, buffer.position());
            buffer.clear();
        }
    }

    /**
     * Writes facets of an ASCII file.
     */
    private static final class AsciiSink implements FacetSink {

        /**
         * Writer receiving the text.
         */
        private final BufferedWriter out;

        /**
         * Name of the solid being written, or null if there is none.
         */
        private String solidName;

        /**
         * Constructor.
         *
         * @param out writer receiving the text.
         */
        AsciiSink(final BufferedWriter out) {
            this.out = out;
        }

        /**
         * Starts a new solid if the name changes.
         *
         * @param name name of the chunk, empty if it has none.
         * @throws IOException if an I/O error occurs.
         */
        @Override
        public void startChunk(final String name) throws IOException {
            if (name.equals(solidName)) {
                return;
            }
            endSolid();
            out.write(name.isEmpty() ? SOLID + NEW_LINE : SOLID + ' ' + name + NEW_LINE);
            solidName = name;
        }

        /**
         * Writes a facet.
         *
         * @param normal    normal of the facet.
         * @param coords    coordinates of the vertices of the chunk.
         * @param vertices  indices of the three vertices of the facet.
         * @param attribute ignored, as ASCII files hold no colours.
         * @throws IOException if an I/O error occurs.
         */
        @Override
        public void facet(final float[] normal, final float[] coords, final int[] vertices, final int attribute)
                throws IOException {
            out.write("facet normal ");
            writeVector(normal, 0);
            out.write(NEW_LINE + "outer loop" + NEW_LINE);
            for (final var vertex : vertices) {
                out.write("vertex ");
                writeVector(coords, vertex * XYZ);
                out.write(NEW_LINE_CHAR);
            }
            out.write("endloop" + NEW_LINE + "endfacet" + NEW_LINE);
        }

        /**
         * Ends the last solid, writing an empty one if there were none.
         *
         * @throws IOException if an I/O error occurs.
         */
        @Override
        public void finish() throws IOException {
            if (solidName == null) {
                startChunk("");
            }
            endSolid();
        }

        /**
         * Ends the solid being written, if any.
         *
         * @throws IOException if an I/O error occurs.
         */
        private void endSolid() throws IOException {
            if (solidName != null) {
                out.write(solidName.isEmpty() ? END_SOLID + NEW_LINE : END_SOLID + ' ' + solidName + NEW_LINE);
                solidName = null;
            }
        }

        /**
         * Writes three values separated by spaces.
         *
         * @param values array of values.
         * @param offset position of the first value.
         * @throws IOException if an I/O error occurs.
         */
        private void writeVector(final float[] values, final int offset) throws IOException {
            out.write(Float.toString(values[offset]));
            out.write(' ');
            out.write(Float.toString(values[offset + 1]));
            out.write(' ');
            out.write(Float.toString(values[offset + 2]));
        }
    }
}
