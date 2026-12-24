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

import com.irurueta.geometry.io.internal.pcd.PCDDataKind;
import com.irurueta.geometry.io.internal.pcd.PCDField;
import com.irurueta.geometry.io.internal.pcd.PCDFormat;
import com.irurueta.geometry.io.internal.pcd.PCDHeader;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Writes the points of a geometry that is read into a PCD file (Point Cloud Library), version 0.7, as
 * {@code DATA ascii} or {@code DATA binary} ({@code binary_compressed} is not written).
 * <p>
 * The fields are {@code x y z}, {@code normal_x normal_y normal_z} when there are normals, {@code rgb} (4 bytes of
 * type {@code F} holding {@code 0x00RRGGBB}) or {@code rgba} (4 bytes of type {@code U} holding {@code 0xAARRGGBB},
 * when some alpha is not opaque) when there are colors, and each attribute as a 4 byte {@code F} field whose
 * components are its {@code COUNT}. White space in an attribute name becomes {@code _}, and two fields with the same
 * name are a {@link GeometryDataException}. {@code x y z} are 4 byte fields, or 8 byte fields when the origin (see
 * {@link #getOrigin()}) is not zero, so that coordinates with large values keep their precision. The cloud is
 * unorganized: {@code WIDTH} is the number of points, {@code HEIGHT} is 1 and the viewpoint is the identity.
 * <p>
 * Faces (and lines) cannot be held by PCD: only the vertices of a mesh are written and the features that are lost are
 * reported through {@link #getLostFeatures()} (see {@link PointCloudWriter}).
 */
public class PCDWriter extends PointCloudWriter {

    /**
     * Default storage mode.
     */
    public static final PCDStorageMode DEFAULT_STORAGE_MODE = PCDStorageMode.BINARY;

    /**
     * Features held by PCD, besides those that every point cloud writer holds.
     */
    private static final Set<GeometryFeature> HELD_FEATURES = Collections.unmodifiableSet(EnumSet.of(
            GeometryFeature.POINTS, GeometryFeature.TRANSFORMS, GeometryFeature.VERTEX_COLORS,
            GeometryFeature.NORMALS, GeometryFeature.COLOR_ALPHA, GeometryFeature.EXTRA_ATTRIBUTES));

    /**
     * Number of points written in each block.
     */
    private static final int BLOCK_POINTS = 4096;

    /**
     * Number of coordinates of a point.
     */
    private static final int COMPONENTS_3D = 3;

    /**
     * Number of components of an RGB color.
     */
    private static final int RGB_COMPONENTS = 3;

    /**
     * Number of components of an RGBA color.
     */
    private static final int RGBA_COMPONENTS = 4;

    /**
     * Mask of a color channel.
     */
    private static final int CHANNEL_MASK = 0xFF;

    /**
     * Shift of the red channel.
     */
    private static final int RED_SHIFT = 16;

    /**
     * Shift of the green channel.
     */
    private static final int GREEN_SHIFT = 8;

    /**
     * Shift of the alpha channel.
     */
    private static final int ALPHA_SHIFT = 24;

    /**
     * Text of a value that is not a number.
     */
    private static final String NAN = "nan";

    /**
     * Text of a positive infinity.
     */
    private static final String INFINITY = "inf";

    /**
     * Text of a negative infinity.
     */
    private static final String NEGATIVE_INFINITY = "-inf";

    /**
     * Storage mode.
     */
    private PCDStorageMode storageMode = DEFAULT_STORAGE_MODE;

    /**
     * Constructor to write into a file.
     *
     * @param reader reader to read a 3D file.
     * @param file   file where the PCD is written.
     */
    public PCDWriter(final GeometryReader reader, final File file) {
        super(reader, file);
    }

    /**
     * Constructor to write into a file.
     *
     * @param reader   reader to read a 3D file.
     * @param file     file where the PCD is written.
     * @param listener listener to be notified of progress changes or when writing starts or finishes.
     */
    public PCDWriter(final GeometryReader reader, final File file, final GeometryWriterListener listener) {
        super(reader, file, listener);
    }

    /**
     * Constructor to write into a stream, which is flushed but not closed.
     *
     * @param reader reader to read a 3D file.
     * @param stream stream where the PCD is written.
     */
    public PCDWriter(final GeometryReader reader, final OutputStream stream) {
        super(reader, stream);
    }

    /**
     * Constructor to write into a stream, which is flushed but not closed.
     *
     * @param reader   reader to read a 3D file.
     * @param stream   stream where the PCD is written.
     * @param listener listener to be notified of progress changes or when writing starts or finishes.
     */
    public PCDWriter(final GeometryReader reader, final OutputStream stream, final GeometryWriterListener listener) {
        super(reader, stream, listener);
    }

    /**
     * Gets the storage mode of the PCD file.
     *
     * @return storage mode ({@link #DEFAULT_STORAGE_MODE} by default).
     */
    public PCDStorageMode getStorageMode() {
        return storageMode;
    }

    /**
     * Sets the storage mode of the PCD file.
     *
     * @param storageMode storage mode.
     * @throws LockedException          if this writer is locked because it is processing a file.
     * @throws IllegalArgumentException if the storage mode is null.
     */
    public void setStorageMode(final PCDStorageMode storageMode) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        if (storageMode == null) {
            throw new IllegalArgumentException("storageMode is required");
        }
        this.storageMode = storageMode;
    }

    /**
     * Gets the features held by PCD.
     *
     * @return features held.
     */
    @Override
    protected Set<GeometryFeature> getHeldFeatures() {
        return HELD_FEATURES;
    }

    /**
     * Indicates whether an attribute can be written. Every attribute is written as a field.
     *
     * @param name name of the attribute.
     * @return always true.
     */
    @Override
    protected boolean holdsAttribute(final String name) {
        return true;
    }

    /**
     * Writes the header.
     *
     * @param out     stream to write to.
     * @param summary summary of the data.
     * @throws GeometryDataException if two fields have the same name.
     * @throws IOException           if an I/O error occurs.
     */
    @Override
    protected void writeHeader(final OutputStream out, final Summary summary)
            throws GeometryDataException, IOException {
        final var fields = fields(summary);
        final var kind = storageMode == PCDStorageMode.ASCII ? PCDDataKind.ASCII : PCDDataKind.BINARY;
        final var count = summary.getPointCount();
        new PCDHeader(fields, count, 1L, count, kind).write(out);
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
        final var wide = isWide(origin);
        final var coords = chunk.getVerticesCoordinatesData();
        final var total = coords.length / COMPONENTS_3D;
        final var attributes = new ArrayList<float[]>();
        final var components = new ArrayList<Integer>();
        for (final var entry : summary.getAttributes().entrySet()) {
            attributes.add(chunk.getVertexAttribute(entry.getKey()).getValues());
            components.add(entry.getValue());
        }
        final var layout = new Layout(origin, wide, summary.hasNormals() ? chunk.getNormalsData() : null,
                summary.hasColors() ? chunk.getColorData() : null, summary.hasAlpha(), attributes, components);

        for (var start = 0; start < total; start += BLOCK_POINTS) {
            final var end = Math.min(total, start + BLOCK_POINTS);
            if (storageMode == PCDStorageMode.ASCII) {
                out.write(asciiBlock(coords, layout, start, end).getBytes(StandardCharsets.US_ASCII));
            } else {
                out.write(binaryBlock(coords, layout, start, end));
            }
        }
    }

    /**
     * Ends the file. Nothing follows the points of a PCD file.
     *
     * @param out     stream to write to.
     * @param summary summary of the data.
     * @throws IOException if an I/O error occurs.
     */
    @Override
    protected void writeEnd(final OutputStream out, final Summary summary) throws IOException {
        out.flush();
    }

    /**
     * Gets the fields of the file.
     *
     * @param summary summary of the data.
     * @return fields of each record.
     * @throws GeometryDataException if two fields have the same name.
     */
    private static ArrayList<PCDField> fields(final Summary summary) throws GeometryDataException {
        final var names = new HashSet<String>();
        final var result = new ArrayList<PCDField>();
        final var size = isWide(summary.getOrigin()) ? PCDFormat.SIZE_8 : PCDFormat.SIZE_4;
        add(result, names, PCDFormat.FIELD_X, size, PCDFormat.TYPE_FLOAT, 1);
        add(result, names, PCDFormat.FIELD_Y, size, PCDFormat.TYPE_FLOAT, 1);
        add(result, names, PCDFormat.FIELD_Z, size, PCDFormat.TYPE_FLOAT, 1);
        if (summary.hasNormals()) {
            add(result, names, PCDFormat.FIELD_NORMAL_X, PCDFormat.SIZE_4, PCDFormat.TYPE_FLOAT, 1);
            add(result, names, PCDFormat.FIELD_NORMAL_Y, PCDFormat.SIZE_4, PCDFormat.TYPE_FLOAT, 1);
            add(result, names, PCDFormat.FIELD_NORMAL_Z, PCDFormat.SIZE_4, PCDFormat.TYPE_FLOAT, 1);
        }
        if (summary.hasColors()) {
            if (summary.hasAlpha()) {
                add(result, names, PCDFormat.FIELD_RGBA, PCDFormat.SIZE_4, PCDFormat.TYPE_UNSIGNED, 1);
            } else {
                add(result, names, PCDFormat.FIELD_RGB, PCDFormat.SIZE_4, PCDFormat.TYPE_FLOAT, 1);
            }
        }
        for (final var entry : summary.getAttributes().entrySet()) {
            final var name = entry.getKey().replaceAll("\\s", "_");
            add(result, names, name, PCDFormat.SIZE_4, PCDFormat.TYPE_FLOAT, entry.getValue());
        }
        return result;
    }

    /**
     * Adds a field to the list, checking that its name is not repeated.
     *
     * @param fields list of fields.
     * @param names  names already used.
     * @param name   name of the field.
     * @param size   size in bytes of each element.
     * @param type   type of the elements.
     * @param count  number of elements.
     * @throws GeometryDataException if the name is already used.
     */
    private static void add(final ArrayList<PCDField> fields, final Set<String> names, final String name,
                            final int size, final char type, final int count) throws GeometryDataException {
        if (!names.add(name)) {
            throw new GeometryDataException("PCD field name is repeated: " + name);
        }
        fields.add(new PCDField(name, size, type, count, 0));
    }

    /**
     * Indicates whether coordinates need 8 bytes, which is when the origin is not zero.
     *
     * @param origin origin.
     * @return true if the origin is not zero.
     */
    private static boolean isWide(final double[] origin) {
        return origin[0] != 0.0 || origin[1] != 0.0 || origin[2] != 0.0;
    }

    /**
     * Packs the color of a point.
     *
     * @param colors colors of the chunk.
     * @param point  index of the point.
     * @param alpha  true if colors have alpha.
     * @return color as {@code 0xAARRGGBB} (or {@code 0x00RRGGBB} without alpha).
     */
    private static int packColor(final short[] colors, final int point, final boolean alpha) {
        final var base = point * (alpha ? RGBA_COMPONENTS : RGB_COMPONENTS);
        var bits = ((colors[base] & CHANNEL_MASK) << RED_SHIFT) | ((colors[base + 1] & CHANNEL_MASK) << GREEN_SHIFT)
                | (colors[base + 2] & CHANNEL_MASK);
        if (alpha) {
            bits |= (colors[base + RGB_COMPONENTS] & CHANNEL_MASK) << ALPHA_SHIFT;
        }
        return bits;
    }

    /**
     * Gets the text of a value of a field of type {@code F}.
     *
     * @param value value.
     * @return text, using {@code nan} and {@code inf} for the values that are not finite.
     */
    private static String text(final float value) {
        if (Float.isNaN(value)) {
            return NAN;
        }
        if (Float.isInfinite(value)) {
            return value > 0 ? INFINITY : NEGATIVE_INFINITY;
        }
        return Float.toString(value);
    }

    /**
     * Gets the text of a coordinate with the origin added.
     *
     * @param value  value of the chunk.
     * @param origin origin of the axis.
     * @param wide   true for 8 byte fields.
     * @return text.
     */
    private static String text(final float value, final double origin, final boolean wide) {
        return wide ? Double.toString(value + origin) : text(value);
    }

    /**
     * Builds the text of a block of points.
     *
     * @param coords coordinates of the chunk.
     * @param layout data of the points besides the coordinates.
     * @param start  first point.
     * @param end    point after the last one.
     * @return text lines.
     */
    private static String asciiBlock(final float[] coords, final Layout layout, final int start, final int end) {
        final var builder = new StringBuilder();
        for (var point = start; point < end; point++) {
            final var base = COMPONENTS_3D * point;
            for (var axis = 0; axis < COMPONENTS_3D; axis++) {
                if (axis > 0) {
                    builder.append(' ');
                }
                builder.append(text(coords[base + axis], layout.origin()[axis], layout.wide()));
            }
            if (layout.normals() != null) {
                for (var axis = 0; axis < COMPONENTS_3D; axis++) {
                    builder.append(' ').append(text(layout.normals()[base + axis]));
                }
            }
            if (layout.colors() != null) {
                builder.append(' ').append(Integer.toUnsignedString(packColor(layout.colors(), point, layout.alpha())));
            }
            for (var i = 0; i < layout.attributes().size(); i++) {
                final var count = layout.components().get(i);
                for (var c = 0; c < count; c++) {
                    builder.append(' ').append(text(layout.attributes().get(i)[count * point + c]));
                }
            }
            builder.append('\n');
        }
        return builder.toString();
    }

    /**
     * Builds the binary records of a block of points.
     *
     * @param coords coordinates of the chunk.
     * @param layout data of the points besides the coordinates.
     * @param start  first point.
     * @param end    point after the last one.
     * @return little endian records.
     */
    private static byte[] binaryBlock(final float[] coords, final Layout layout, final int start, final int end) {
        var recordSize = layout.wide() ? PCDFormat.SIZE_8 * COMPONENTS_3D : PCDFormat.SIZE_4 * COMPONENTS_3D;
        if (layout.normals() != null) {
            recordSize += PCDFormat.SIZE_4 * COMPONENTS_3D;
        }
        if (layout.colors() != null) {
            recordSize += PCDFormat.SIZE_4;
        }
        for (final var count : layout.components()) {
            recordSize += PCDFormat.SIZE_4 * count;
        }
        final var buffer = ByteBuffer.allocate(recordSize * (end - start)).order(ByteOrder.LITTLE_ENDIAN);
        for (var point = start; point < end; point++) {
            final var base = COMPONENTS_3D * point;
            for (var axis = 0; axis < COMPONENTS_3D; axis++) {
                if (layout.wide()) {
                    buffer.putDouble(coords[base + axis] + layout.origin()[axis]);
                } else {
                    buffer.putFloat(coords[base + axis]);
                }
            }
            if (layout.normals() != null) {
                for (var axis = 0; axis < COMPONENTS_3D; axis++) {
                    buffer.putFloat(layout.normals()[base + axis]);
                }
            }
            if (layout.colors() != null) {
                buffer.putInt(packColor(layout.colors(), point, layout.alpha()));
            }
            for (var i = 0; i < layout.attributes().size(); i++) {
                final var count = layout.components().get(i);
                for (var c = 0; c < count; c++) {
                    buffer.putFloat(layout.attributes().get(i)[count * point + c]);
                }
            }
        }
        return buffer.array();
    }

    /**
     * Data of the points of a chunk besides their coordinates.
     *
     * @param origin     origin added to the coordinates.
     * @param wide       true if coordinates are 8 byte fields.
     * @param normals    normals, or null if none are written.
     * @param colors     colors, or null if none are written.
     * @param alpha      true if colors have alpha.
     * @param attributes values of each attribute.
     * @param components number of components of each attribute.
     */
    private record Layout(double[] origin, boolean wide, float[] normals, short[] colors, boolean alpha,
                          List<float[]> attributes, List<Integer> components) {
    }
}
