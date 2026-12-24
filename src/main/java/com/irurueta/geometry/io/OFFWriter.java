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

import java.io.BufferedWriter;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

/**
 * Writes a mesh as a text OFF file (Geomview, CGAL, ModelNet), either to a file or to a stream. The mesh is read once
 * from the loader and staged in a temporary file, as {@link AbstractStagedMeshWriter} explains, because the header
 * needs the number of vertices and faces.
 * <p>
 * The keyword of the header comes from the mesh: {@code OFF}, {@code COFF} (some chunk has colors), {@code NOFF} (some
 * chunk has normals) or {@code CNOFF} (both). Each vertex is written as {@code x y z}, then its normal and then its
 * color, as whole numbers from 0 to 255 with alpha (4 values) when some color is not opaque and 3 values otherwise.
 * Normals missing in some chunks are 0 and colors missing are opaque white. Real numbers are written with
 * {@link Float#toString(float)}. The number of edges of the header is 0. Each triangle is a face {@code 3 i j k} and
 * each line a face {@code 2 i j}. A source made only of points is written as a file of vertices without faces.
 * <p>
 * Transforms are applied. Triangles, lines, normals, colors (with alpha) and points (only when the source has nothing
 * else, so the points of a mesh with faces are lost) are held; texture coordinates, extra attributes, names,
 * materials, textures and the rest are reported through {@link #getLostFeatures()} (see {@link GeometryWriter}).
 * Float colors are written as 8-bit sRGB colors.
 */
public class OFFWriter extends AbstractStagedMeshWriter {

    /**
     * Features that OFF holds besides triangles and transforms.
     */
    private static final Set<GeometryFeature> HELD = Collections.unmodifiableSet(EnumSet.of(
            GeometryFeature.LINES, GeometryFeature.NORMALS, GeometryFeature.VERTEX_COLORS,
            GeometryFeature.COLOR_ALPHA, GeometryFeature.POINTS));

    /**
     * Number of vertices of a triangle.
     */
    private static final int TRIANGLE = 3;

    /**
     * Number of vertices of a line.
     */
    private static final int LINE = 2;

    /**
     * Number of values of a position or a normal.
     */
    private static final int XYZ = 3;

    /**
     * Line terminator.
     */
    private static final char EOL = '\n';

    /**
     * Separator of the values of a line.
     */
    private static final char SEPARATOR = ' ';

    /**
     * Constructor to write into a file.
     *
     * @param reader loader to load a 3D file.
     * @param file   file where the mesh is written.
     */
    public OFFWriter(final GeometryReader reader, final File file) {
        super(reader, file);
    }

    /**
     * Constructor to write into a file.
     *
     * @param reader   loader to load a 3D file.
     * @param file     file where the mesh is written.
     * @param listener listener to be notified of progress changes or when writing starts or finishes.
     */
    public OFFWriter(final GeometryReader reader, final File file, final GeometryWriterListener listener) {
        super(reader, file, listener);
    }

    /**
     * Constructor to write into a stream, which is flushed but not closed.
     *
     * @param reader loader to load a 3D file.
     * @param stream stream where the mesh is written.
     */
    public OFFWriter(final GeometryReader reader, final OutputStream stream) {
        super(reader, stream);
    }

    /**
     * Constructor to write into a stream, which is flushed but not closed.
     *
     * @param reader   loader to load a 3D file.
     * @param stream   stream where the mesh is written.
     * @param listener listener to be notified of progress changes or when writing starts or finishes.
     */
    public OFFWriter(final GeometryReader reader, final OutputStream stream, final GeometryWriterListener listener) {
        super(reader, stream, listener);
    }

    /**
     * Gets the features that OFF holds.
     *
     * @return lines, normals, colors, alpha and points.
     */
    @Override
    Set<GeometryFeature> getHeldFeatures() {
        return HELD;
    }

    /**
     * Writes the header, the vertices and the faces.
     *
     * @param out     output.
     * @param staged  temporary file where the chunks are.
     * @param summary totals and properties found while staging.
     * @throws GeometryIOException   if reading the temporary file fails.
     * @throws IOException           if an I/O error occurs.
     * @throws NotReadyException     if the loader is not ready.
     * @throws NotAvailableException if a chunk is not available.
     */
    @Override
    void writeFile(final OutputStream out, final File staged, final MeshSummary summary)
            throws GeometryIOException, IOException, NotReadyException, NotAvailableException {
        final var meshVertices = summary.getVertexCount() - summary.getPointCount();
        final var skipPoints = summary.getPointCount() > 0 && meshVertices > 0;
        if (skipPoints) {
            // points are vertices that no face uses, which this format cannot tell apart
            reportLost(GeometryFeature.POINTS);
        }
        final var vertices = skipPoints ? meshVertices : summary.getVertexCount();
        final var faces = summary.getTriangleCount() + summary.getLineCount();
        final var total = vertices + faces;

        final var writer = new BufferedWriter(new OutputStreamWriter(out, StandardCharsets.UTF_8));
        writer.write(keywordOf(summary));
        writer.write(EOL);
        writer.write(vertices + " " + faces + " 0");
        writer.write(EOL);

        var done = 0L;
        try (var stagedReader = openStaged(staged)) {
            final var iterator = stagedReader.read();
            while (iterator.hasNext()) {
                final var chunk = iterator.next();
                if (skipPoints && chunk.getPrimitiveType() == PrimitiveType.POINTS) {
                    continue;
                }
                writeVertices(writer, complete(chunk, summary), summary);
                done += chunk.getVerticesCoordinatesData().length / XYZ;
                notifyWritten(done, total);
            }
        }

        var offset = 0L;
        try (var stagedReader = openStaged(staged)) {
            final var iterator = stagedReader.read();
            while (iterator.hasNext()) {
                final var chunk = iterator.next();
                if (chunk.getPrimitiveType() == PrimitiveType.POINTS) {
                    if (!skipPoints) {
                        offset += chunk.getVerticesCoordinatesData().length / XYZ;
                    }
                    continue;
                }
                done += writeFaces(writer, chunk, offset);
                offset += chunk.getVerticesCoordinatesData().length / XYZ;
                notifyWritten(done, total);
            }
        }
        writer.flush();
    }

    /**
     * Gets the keyword of the header.
     *
     * @param summary summary of the mesh.
     * @return {@code OFF}, {@code COFF}, {@code NOFF} or {@code CNOFF}.
     */
    private static String keywordOf(final MeshSummary summary) {
        return (summary.hasColors() ? "C" : "") + (summary.hasNormals() ? "N" : "") + "OFF";
    }

    /**
     * Writes the vertices of a chunk.
     *
     * @param writer  output.
     * @param chunk   chunk that has everything that the summary says.
     * @param summary summary of the mesh.
     * @throws IOException if an I/O error occurs.
     */
    private static void writeVertices(final Writer writer, final DataChunk chunk, final MeshSummary summary)
            throws IOException {
        final var coords = chunk.getVerticesCoordinatesData();
        final var normals = summary.hasNormals() ? chunk.getNormalsData() : null;
        final var colors = summary.hasColors() ? chunk.getColorData() : null;
        final var components = chunk.getColorComponents();
        final var count = coords.length / XYZ;
        for (var i = 0; i < count; i++) {
            writeFloats(writer, coords, i * XYZ, false);
            if (normals != null) {
                writeFloats(writer, normals, i * XYZ, true);
            }
            if (colors != null) {
                for (var j = 0; j < components; j++) {
                    writer.write(SEPARATOR);
                    writer.write(Short.toString(colors[i * components + j]));
                }
            }
            writer.write(EOL);
        }
    }

    /**
     * Writes the 3 values of a position or a normal, separated by spaces.
     *
     * @param writer  output.
     * @param values  array of values.
     * @param start   index of the first value.
     * @param leading true to write a space before the first value.
     * @throws IOException if an I/O error occurs.
     */
    private static void writeFloats(final Writer writer, final float[] values, final int start,
                                    final boolean leading) throws IOException {
        for (var i = 0; i < XYZ; i++) {
            if (leading || i > 0) {
                writer.write(SEPARATOR);
            }
            writer.write(Float.toString(values[start + i]));
        }
    }

    /**
     * Writes the faces of a chunk of triangles or lines.
     *
     * @param writer output.
     * @param chunk  staged chunk.
     * @param offset index of the first vertex of the chunk in the file.
     * @return number of faces written.
     * @throws IOException if an I/O error occurs.
     */
    private static long writeFaces(final Writer writer, final DataChunk chunk, final long offset)
            throws IOException {
        final var indices = indicesOf(chunk);
        final var size = chunk.getPrimitiveType() == PrimitiveType.LINES ? LINE : TRIANGLE;
        final var count = indices.length / size;
        for (var i = 0; i < count; i++) {
            writer.write(Integer.toString(size));
            for (var j = 0; j < size; j++) {
                writer.write(SEPARATOR);
                writer.write(Long.toString(offset + indices[i * size + j]));
            }
            writer.write(EOL);
        }
        return count;
    }
}
