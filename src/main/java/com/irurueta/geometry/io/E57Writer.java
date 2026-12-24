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

import com.irurueta.geometry.io.internal.e57.E57Document;
import com.irurueta.geometry.io.internal.e57.E57Field;
import com.irurueta.geometry.io.internal.e57.E57Format;
import com.irurueta.geometry.io.internal.e57.E57PagedOutput;
import com.irurueta.geometry.io.internal.e57.E57Scan;
import com.irurueta.geometry.io.internal.e57.E57VectorEncoder;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Writes the points of a geometry that is read into an E57 file (ASTM E2807) with one scan.
 * <p>
 * The file is written in order and without going back: the header, the binary section of the points and the XML.
 * The fields of the scan are {@code cartesianX}, {@code cartesianY} and {@code cartesianZ} (single precision floats,
 * or double precision floats when the origin, see {@link #getOrigin()}, is not zero, so that coordinates with large
 * values keep their precision), {@code colorRed}, {@code colorGreen} and {@code colorBlue} (integers from 0 to 255)
 * when there are colors, {@code intensity} (single precision float) when there is an attribute with that name, and
 * {@code nor:normalX}, {@code nor:normalY} and {@code nor:normalZ} (single precision floats) when there are normals.
 * The scan has no pose, and its Cartesian bounds include the origin.
 * <p>
 * E57 holds {@code intensity} among the attributes: any other attribute, the alpha of colors and the names of the
 * chunks are reported as lost through {@link #getLostFeatures()}, as faces and lines are (see
 * {@link PointCloudWriter}).
 */
public class E57Writer extends PointCloudWriter {

    /**
     * Features held by E57, besides those that every point cloud writer holds.
     */
    private static final Set<GeometryFeature> HELD_FEATURES = Collections.unmodifiableSet(EnumSet.of(
            GeometryFeature.POINTS, GeometryFeature.TRANSFORMS, GeometryFeature.VERTEX_COLORS,
            GeometryFeature.NORMALS, GeometryFeature.EXTRA_ATTRIBUTES));

    /**
     * Name of the attribute that E57 holds.
     */
    private static final String ATTRIBUTE_INTENSITY = "intensity";

    /**
     * Name of the scan.
     */
    private static final String SCAN_NAME = "points";

    /**
     * Number of points written in each block.
     */
    private static final int BLOCK_POINTS = 4096;

    /**
     * Number of coordinates of a point.
     */
    private static final int AXES = 3;

    /**
     * Maximum value of a color channel.
     */
    private static final long MAX_COLOR = 255L;

    /**
     * Offset of the physical length of the file in the header.
     */
    private static final int FILE_LENGTH_OFFSET = 16;

    /**
     * Offset of the physical offset of the XML in the header.
     */
    private static final int XML_OFFSET_OFFSET = 24;

    /**
     * Offset of the logical length of the XML in the header.
     */
    private static final int XML_LENGTH_OFFSET = 32;

    /**
     * Offset of the page size in the header.
     */
    private static final int PAGE_SIZE_OFFSET = 40;

    /**
     * Offset of the minor version in the header.
     */
    private static final int MINOR_OFFSET = 12;

    /**
     * Offset of the major version in the header.
     */
    private static final int MAJOR_OFFSET = 8;

    /**
     * Supplier of the guid of the scan.
     */
    private Supplier<String> guidSupplier = () -> "{" + UUID.randomUUID() + "}";

    /**
     * Output of the pages being written.
     */
    private E57PagedOutput paged;

    /**
     * Encoder of the points being written.
     */
    private E57VectorEncoder encoder;

    /**
     * Bytes of the XML section.
     */
    private byte[] xml;

    /**
     * Constructor to write into a file.
     *
     * @param reader reader to read a 3D file.
     * @param file   file where the E57 is written.
     */
    public E57Writer(final GeometryReader reader, final File file) {
        super(reader, file);
    }

    /**
     * Constructor to write into a file.
     *
     * @param reader   reader to read a 3D file.
     * @param file     file where the E57 is written.
     * @param listener listener to be notified of progress changes or when writing starts or finishes.
     */
    public E57Writer(final GeometryReader reader, final File file, final GeometryWriterListener listener) {
        super(reader, file, listener);
    }

    /**
     * Constructor to write into a stream, which is flushed but not closed.
     *
     * @param reader reader to read a 3D file.
     * @param stream stream where the E57 is written.
     */
    public E57Writer(final GeometryReader reader, final OutputStream stream) {
        super(reader, stream);
    }

    /**
     * Constructor to write into a stream, which is flushed but not closed.
     *
     * @param reader   reader to read a 3D file.
     * @param stream   stream where the E57 is written.
     * @param listener listener to be notified of progress changes or when writing starts or finishes.
     */
    public E57Writer(final GeometryReader reader, final OutputStream stream, final GeometryWriterListener listener) {
        super(reader, stream, listener);
    }

    /**
     * Gets the features held by E57.
     *
     * @return features held.
     */
    @Override
    protected Set<GeometryFeature> getHeldFeatures() {
        return HELD_FEATURES;
    }

    /**
     * Indicates whether an attribute can be written. Only {@code intensity} is.
     *
     * @param name name of the attribute.
     * @return true for {@code intensity}, false for any other name.
     */
    @Override
    protected boolean holdsAttribute(final String name) {
        return ATTRIBUTE_INTENSITY.equals(name);
    }

    /**
     * Writes the header of the file and the header of the binary section. The XML is built first to know its
     * length.
     *
     * @param out     stream to write to.
     * @param summary summary of the data.
     * @throws GeometryDataException if the XML cannot be built.
     * @throws IOException           if an I/O error occurs.
     */
    @Override
    protected void writeHeader(final OutputStream out, final Summary summary)
            throws GeometryDataException, IOException {
        final var fields = fields(summary);
        final var count = summary.getPointCount();
        final var sectionLength = E57VectorEncoder.sectionLength(fields, count);
        final var sectionOffset = (long) E57Format.HEADER_LENGTH;
        xml = buildXml(summary, fields, sectionOffset);

        final var pageSize = E57Format.PAGE_SIZE;
        final var payload = pageSize - E57Format.CRC_LENGTH;
        final var xmlLogical = sectionOffset + sectionLength;
        final var xmlPhysical = xmlLogical / payload * pageSize + xmlLogical % payload;
        final var fileLength = E57PagedOutput.physicalLength(xmlLogical + xml.length, pageSize);

        final var header = new byte[E57Format.HEADER_LENGTH];
        final var buffer = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN);
        System.arraycopy(E57Format.SIGNATURE.getBytes(StandardCharsets.US_ASCII), 0, header, 0,
                E57Format.SIGNATURE_LENGTH);
        buffer.putInt(MAJOR_OFFSET, E57Format.MAJOR_VERSION);
        buffer.putInt(MINOR_OFFSET, E57Format.MINOR_VERSION);
        buffer.putLong(FILE_LENGTH_OFFSET, fileLength);
        buffer.putLong(XML_OFFSET_OFFSET, xmlPhysical);
        buffer.putLong(XML_LENGTH_OFFSET, xml.length);
        buffer.putLong(PAGE_SIZE_OFFSET, pageSize);

        paged = new E57PagedOutput(out, pageSize);
        paged.write(header);
        encoder = new E57VectorEncoder(paged, pageSize, fields, count);
    }

    /**
     * Writes the points of a chunk.
     *
     * @param out     stream to write to.
     * @param summary summary of the data.
     * @param chunk   chunk with all the data that the summary announces.
     * @throws IOException if an I/O error occurs.
     */
    @Override
    protected void writePoints(final OutputStream out, final Summary summary, final DataChunk chunk)
            throws IOException {
        final var origin = summary.getOrigin();
        final var coords = chunk.getVerticesCoordinatesData();
        final var normals = summary.hasNormals() ? chunk.getNormalsData() : null;
        final var colors = summary.hasColors() ? chunk.getColorData() : null;
        final var colorComponents = summary.hasColors() ? chunk.getColorComponents() : 0;
        final var intensity = summary.getAttributes().containsKey(ATTRIBUTE_INTENSITY)
                ? chunk.getVertexAttribute(ATTRIBUTE_INTENSITY) : null;
        final var total = coords.length / AXES;
        final var values = new double[fieldCount(summary)][Math.min(total, BLOCK_POINTS)];

        for (var start = 0; start < total; start += BLOCK_POINTS) {
            final var count = Math.min(total, start + BLOCK_POINTS) - start;
            for (var r = 0; r < count; r++) {
                final var point = start + r;
                var f = 0;
                for (var axis = 0; axis < AXES; axis++) {
                    values[f++][r] = coords[point * AXES + axis] + origin[axis];
                }
                if (colors != null) {
                    for (var c = 0; c < AXES; c++) {
                        values[f++][r] = colors[point * colorComponents + c];
                    }
                }
                if (intensity != null) {
                    values[f++][r] = intensity.getValues()[point * intensity.getComponents()];
                }
                if (normals != null) {
                    for (var axis = 0; axis < AXES; axis++) {
                        values[f++][r] = normals[point * AXES + axis];
                    }
                }
            }
            encoder.write(values, count);
        }
    }

    /**
     * Ends the file: finishes the binary section and writes the XML.
     *
     * @param out     stream to write to.
     * @param summary summary of the data.
     * @throws IOException if an I/O error occurs.
     */
    @Override
    protected void writeEnd(final OutputStream out, final Summary summary) throws IOException {
        encoder.finish();
        paged.write(xml);
        paged.finish();
        out.flush();
        encoder = null;
        paged = null;
        xml = null;
    }

    /**
     * Sets the supplier of the guid of the scan. It is meant for tests, which need a deterministic file.
     *
     * @param guidSupplier supplier of the guid, with its braces.
     */
    void setGuidSupplier(final Supplier<String> guidSupplier) {
        this.guidSupplier = guidSupplier;
    }

    /**
     * Gets the number of fields of the scan.
     *
     * @param summary summary of the data.
     * @return number of fields.
     */
    private static int fieldCount(final Summary summary) {
        return AXES + (summary.hasColors() ? AXES : 0)
                + (summary.getAttributes().containsKey(ATTRIBUTE_INTENSITY) ? 1 : 0)
                + (summary.hasNormals() ? AXES : 0);
    }

    /**
     * Gets the fields of the scan.
     *
     * @param summary summary of the data.
     * @return fields in the order that points are written.
     */
    private static List<E57Field> fields(final Summary summary) {
        final var origin = summary.getOrigin();
        final var wide = origin[0] != 0.0 || origin[1] != 0.0 || origin[2] != 0.0;
        final var result = new ArrayList<E57Field>();
        result.add(floatField(E57Format.CARTESIAN_X, wide));
        result.add(floatField(E57Format.CARTESIAN_Y, wide));
        result.add(floatField(E57Format.CARTESIAN_Z, wide));
        if (summary.hasColors()) {
            result.add(colorField(E57Format.COLOR_RED));
            result.add(colorField(E57Format.COLOR_GREEN));
            result.add(colorField(E57Format.COLOR_BLUE));
        }
        if (summary.getAttributes().containsKey(ATTRIBUTE_INTENSITY)) {
            result.add(floatField(E57Format.INTENSITY, false));
        }
        if (summary.hasNormals()) {
            final var prefix = E57Format.NORMALS_PREFIX + ":";
            result.add(floatField(prefix + E57Format.NORMAL_X, false));
            result.add(floatField(prefix + E57Format.NORMAL_Y, false));
            result.add(floatField(prefix + E57Format.NORMAL_Z, false));
        }
        return result;
    }

    /**
     * Creates a float field.
     *
     * @param name   name of the field.
     * @param doublePrecision true for double precision.
     * @return field.
     */
    private static E57Field floatField(final String name, final boolean doublePrecision) {
        return new E57Field(name, E57Field.Kind.FLOAT, doublePrecision, 0L, 0L, 1.0, 0.0);
    }

    /**
     * Creates the integer field of a color channel.
     *
     * @param name name of the field.
     * @return field with values from 0 to 255.
     */
    private static E57Field colorField(final String name) {
        return new E57Field(name, E57Field.Kind.INTEGER, false, 0L, MAX_COLOR, 1.0, 0.0);
    }

    /**
     * Builds the XML section.
     *
     * @param summary       summary of the data.
     * @param fields        fields of the scan.
     * @param sectionOffset physical offset of the binary section.
     * @return bytes of the XML.
     * @throws GeometryDataException if the XML cannot be written.
     */
    private byte[] buildXml(final Summary summary, final List<E57Field> fields, final long sectionOffset)
            throws GeometryDataException {
        final double[] bounds = summary.getPointCount() > 0 ? new double[]{summary.getMinX(), summary.getMaxX(),
                summary.getMinY(), summary.getMaxY(), summary.getMinZ(), summary.getMaxZ()} : null;
        final double[] colorLimits = summary.hasColors()
                ? new double[]{0.0, MAX_COLOR, 0.0, MAX_COLOR, 0.0, MAX_COLOR} : null;
        final var scan = new E57Scan(SCAN_NAME, guidSupplier.get(), null, null, bounds, colorLimits, null,
                sectionOffset, summary.getPointCount(), fields);
        final var result = new ByteArrayOutputStream();
        new E57Document(List.of(scan)).write(result);
        return result.toByteArray();
    }
}
