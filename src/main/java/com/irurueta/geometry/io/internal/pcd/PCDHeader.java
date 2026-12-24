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
package com.irurueta.geometry.io.internal.pcd;

import com.irurueta.geometry.io.AbstractFileAccess;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.internal.core.TextLines;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Header of a PCD (Point Cloud Library) file, versions 0.5 to 0.7. It can be read from a file up to the
 * {@code DATA} line and written to a stream.
 * Local implementation because no irurueta dependency covers this format.
 */
public final class PCDHeader {

    /**
     * Maximum size in bytes of a record. It bounds the memory used for a point, so that a malformed header cannot
     * drive huge allocations.
     */
    static final int MAX_RECORD_SIZE = 1_048_576;

    /**
     * Prefix of the messages about a line of the header.
     */
    private static final String PCD_PREFIX = "PCD ";

    /**
     * Prefix of the messages about a field.
     */
    private static final String FIELD_PREFIX = "PCD field ";

    /**
     * Separator between a message and its detail.
     */
    private static final String SEPARATOR = ": ";

    /**
     * Version of the file, or null if the header has no {@code VERSION} line.
     */
    private final String version;

    /**
     * Fields of each record.
     */
    private final List<PCDField> fields;

    /**
     * Size in bytes of a record.
     */
    private final int recordSize;

    /**
     * Width of the cloud.
     */
    private final long width;

    /**
     * Height of the cloud.
     */
    private final long height;

    /**
     * Number of points.
     */
    private final long points;

    /**
     * Way in which the points are stored.
     */
    private final PCDDataKind data;

    /**
     * Position in the file where the data starts.
     */
    private final long dataPosition;

    /**
     * Constructor to write a header. The offsets of the given fields are recomputed.
     *
     * @param fields fields of each record, in order.
     * @param width  width of the cloud.
     * @param height height of the cloud.
     * @param points number of points.
     * @param data   way in which the points are stored.
     * @throws GeometryDataException if a field is not valid or a value is negative.
     */
    public PCDHeader(final List<PCDField> fields, final long width, final long height, final long points,
              final PCDDataKind data) throws GeometryDataException {
        this(PCDFormat.VERSION_WRITTEN, fields, width, height, points, data, 0L);
    }

    /**
     * Constructor.
     *
     * @param version      version of the file.
     * @param fields       fields of each record, in order.
     * @param width        width of the cloud.
     * @param height       height of the cloud.
     * @param points       number of points.
     * @param data         way in which the points are stored.
     * @param dataPosition position in the file where the data starts.
     * @throws GeometryDataException if a field is not valid, a value is negative or there are no fields.
     */
    private PCDHeader(final String version, final List<PCDField> fields, final long width, final long height,
                      final long points, final PCDDataKind data, final long dataPosition) throws GeometryDataException {
        if (fields.isEmpty()) {
            throw new GeometryDataException("PCD header has no fields");
        }
        if (width < 0 || height < 0 || points < 0) {
            throw new GeometryDataException("PCD header has a negative WIDTH, HEIGHT or POINTS");
        }
        final var list = new ArrayList<PCDField>(fields.size());
        var offset = 0;
        for (final var field : fields) {
            checkField(field);
            final var placed = new PCDField(field.name(), field.size(), field.type(), field.count(), offset);
            list.add(placed);
            offset += placed.bytes();
            if (offset > MAX_RECORD_SIZE) {
                throw new GeometryDataException("PCD record is larger than " + MAX_RECORD_SIZE + " bytes");
            }
        }
        this.version = version;
        this.fields = List.copyOf(list);
        this.recordSize = offset;
        this.width = width;
        this.height = height;
        this.points = points;
        this.data = data;
        this.dataPosition = dataPosition;
    }

    /**
     * Reads a header up to the end of the {@code DATA} line. Lines starting with {@code #} and empty lines are
     * skipped. {@code COLUMNS} is accepted as {@code FIELDS}, a missing {@code COUNT} is 1 for every field and a
     * missing {@code POINTS} is {@code WIDTH * HEIGHT}.
     *
     * @param fileAccess file access positioned at the start of the file.
     * @return the header, whose {@link #getDataPosition()} is the position of the first byte of data.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the header is not valid: no {@code FIELDS}, lists of different lengths, a size
     *                               that the type does not allow, a negative count, a number that cannot be read, an
     *                               unknown {@code DATA} or no {@code DATA} line.
     */
    public static PCDHeader read(final AbstractFileAccess fileAccess) throws IOException, GeometryDataException {
        String version = null;
        String[] names = null;
        String[] sizes = null;
        String[] types = null;
        String[] counts = null;
        long width = -1L;
        long height = -1L;
        long points = -1L;

        while (true) {
            final var line = fileAccess.readLine();
            if (line == null) {
                throw new GeometryDataException("PCD header has no DATA line");
            }
            final var tokens = TextLines.split(line);
            if (tokens.length == 0 || tokens[0].charAt(0) == PCDFormat.COMMENT) {
                continue;
            }
            final var keyword = tokens[0].toUpperCase(Locale.ROOT);
            if (PCDFormat.KEY_DATA.equals(keyword)) {
                if (tokens.length < 2) {
                    throw new GeometryDataException("PCD DATA line has no value");
                }
                final var data = PCDDataKind.of(tokens[1]);
                if (data == null) {
                    throw new GeometryDataException("Unknown PCD DATA value: " + tokens[1]);
                }
                return build(new RawLines(version, names, sizes, types, counts, width, height, points), data,
                        fileAccess.getPosition());
            }
            switch (keyword) {
                case PCDFormat.KEY_VERSION -> version = tokens.length > 1 ? tokens[1] : null;
                case PCDFormat.KEY_FIELDS, PCDFormat.KEY_COLUMNS -> names = rest(tokens);
                case PCDFormat.KEY_SIZE -> sizes = rest(tokens);
                case PCDFormat.KEY_TYPE -> types = rest(tokens);
                case PCDFormat.KEY_COUNT -> counts = rest(tokens);
                case PCDFormat.KEY_WIDTH -> width = number(tokens, keyword);
                case PCDFormat.KEY_HEIGHT -> height = number(tokens, keyword);
                case PCDFormat.KEY_POINTS -> points = number(tokens, keyword);
                default -> {
                    // VIEWPOINT and unknown keywords are ignored
                }
            }
        }
    }

    /**
     * Gets the fields of each record.
     *
     * @return fields, in order, with their offsets.
     */
    public List<PCDField> getFields() {
        return fields;
    }

    /**
     * Gets the size of a record.
     *
     * @return size in bytes of a record.
     */
    public int getRecordSize() {
        return recordSize;
    }

    /**
     * Gets the number of points.
     *
     * @return number of points.
     */
    public long getPoints() {
        return points;
    }

    /**
     * Gets the way in which the points are stored.
     *
     * @return kind of data.
     */
    public PCDDataKind getData() {
        return data;
    }

    /**
     * Gets the position where the data starts.
     *
     * @return position in the file of the first byte after the {@code DATA} line; 0 for a header that was not
     * read from a file.
     */
    public long getDataPosition() {
        return dataPosition;
    }

    /**
     * Finds a field by name.
     *
     * @param name name of the field.
     * @return the field, or null if there is none with that name.
     */
    public PCDField find(final String name) {
        for (final var field : fields) {
            if (field.name().equals(name)) {
                return field;
            }
        }
        return null;
    }

    /**
     * Writes this header, ending with the {@code DATA} line, in ASCII with LF line endings.
     *
     * @param out stream to write to.
     * @throws IOException if an I/O error occurs.
     */
    public void write(final OutputStream out) throws IOException {
        final var builder = new StringBuilder();
        builder.append(PCDFormat.MAGIC).append('\n');
        builder.append(PCDFormat.KEY_VERSION).append(' ').append(PCDFormat.VERSION_WRITTEN).append('\n');
        builder.append(PCDFormat.KEY_FIELDS);
        for (final var field : fields) {
            builder.append(' ').append(field.name());
        }
        builder.append('\n').append(PCDFormat.KEY_SIZE);
        for (final var field : fields) {
            builder.append(' ').append(field.size());
        }
        builder.append('\n').append(PCDFormat.KEY_TYPE);
        for (final var field : fields) {
            builder.append(' ').append(field.type());
        }
        builder.append('\n').append(PCDFormat.KEY_COUNT);
        for (final var field : fields) {
            builder.append(' ').append(field.count());
        }
        builder.append('\n');
        builder.append(PCDFormat.KEY_WIDTH).append(' ').append(width).append('\n');
        builder.append(PCDFormat.KEY_HEIGHT).append(' ').append(height).append('\n');
        builder.append(PCDFormat.KEY_VIEWPOINT).append(' ').append(PCDFormat.VIEWPOINT_IDENTITY).append('\n');
        builder.append(PCDFormat.KEY_POINTS).append(' ').append(points).append('\n');
        builder.append(PCDFormat.KEY_DATA).append(' ').append(data.getKeyword()).append('\n');
        out.write(builder.toString().getBytes(StandardCharsets.US_ASCII));
    }

    /**
     * Gets the version of the file.
     *
     * @return the version, or null if the header had no {@code VERSION} line.
     */
    String getVersion() {
        return version;
    }

    /**
     * Gets the width of the cloud.
     *
     * @return width.
     */
    long getWidth() {
        return width;
    }

    /**
     * Gets the height of the cloud.
     *
     * @return height.
     */
    long getHeight() {
        return height;
    }

    /**
     * Builds a header from the lines that were read.
     *
     * @param lines        values of the lines that were read.
     * @param data         kind of data.
     * @param dataPosition position where the data starts.
     * @return the header.
     * @throws GeometryDataException if the header is not valid.
     */
    private static PCDHeader build(final RawLines lines, final PCDDataKind data,
                                   final long dataPosition) throws GeometryDataException {
        final var names = lines.names();
        final var sizes = lines.sizes();
        final var types = lines.types();
        final var counts = lines.counts();
        if (names == null || names.length == 0) {
            throw new GeometryDataException("PCD header has no FIELDS");
        }
        if (sizes == null || types == null) {
            throw new GeometryDataException("PCD header has no SIZE or TYPE");
        }
        final var n = names.length;
        if (sizes.length != n || types.length != n || (counts != null && counts.length != n)) {
            throw new GeometryDataException("PCD header lists have different lengths");
        }

        final var list = new ArrayList<PCDField>(n);
        for (var i = 0; i < n; i++) {
            if (types[i].length() != 1) {
                throw new GeometryDataException("Invalid PCD TYPE: " + types[i]);
            }
            final var size = (int) parse(sizes[i], PCDFormat.KEY_SIZE);
            final var count = counts != null ? (int) parse(counts[i], PCDFormat.KEY_COUNT) : 1;
            list.add(new PCDField(names[i], size, Character.toUpperCase(types[i].charAt(0)), count, 0));
        }

        var w = lines.width();
        var h = lines.height();
        var p = lines.points();
        if (w < 0 && h < 0 && p < 0) {
            throw new GeometryDataException("PCD header has no WIDTH, HEIGHT nor POINTS");
        }
        if (w < 0) {
            w = p >= 0 ? p : 1L;
        }
        if (h < 0) {
            h = 1L;
        }
        if (p < 0) {
            try {
                p = Math.multiplyExact(w, h);
            } catch (final ArithmeticException e) {
                throw new GeometryDataException("PCD WIDTH * HEIGHT is too large", e);
            }
        }
        return new PCDHeader(lines.version(), list, w, h, p, data, dataPosition);
    }

    /**
     * Checks that a field is valid.
     *
     * @param field field to check.
     * @throws GeometryDataException if the name is empty, the type is unknown, the size is not allowed by the type or
     *                         the count is below 1 or too large.
     */
    private static void checkField(final PCDField field) throws GeometryDataException {
        if (field.name() == null || field.name().isEmpty()) {
            throw new GeometryDataException("PCD field has no name");
        }
        if (field.count() < 1) {
            throw new GeometryDataException(FIELD_PREFIX + field.name() + " has a COUNT below 1");
        }
        if (field.count() > MAX_RECORD_SIZE) {
            throw new GeometryDataException(FIELD_PREFIX + field.name() + " has a COUNT that is too large");
        }
        final var size = field.size();
        final var valid = switch (field.type()) {
            case PCDFormat.TYPE_FLOAT -> size == PCDFormat.SIZE_4 || size == PCDFormat.SIZE_8;
            case PCDFormat.TYPE_SIGNED, PCDFormat.TYPE_UNSIGNED -> size == PCDFormat.SIZE_1
                    || size == PCDFormat.SIZE_2 || size == PCDFormat.SIZE_4 || size == PCDFormat.SIZE_8;
            default -> throw new GeometryDataException(
                    "Invalid PCD TYPE of field " + field.name() + SEPARATOR + field.type());
        };
        if (!valid) {
            throw new GeometryDataException(FIELD_PREFIX + field.name() + " of type " + field.type()
                    + " cannot have SIZE " + size);
        }
    }

    /**
     * Gets the tokens after the keyword.
     *
     * @param tokens tokens of a line.
     * @return the tokens after the first one.
     */
    private static String[] rest(final String[] tokens) {
        final var result = new String[tokens.length - 1];
        System.arraycopy(tokens, 1, result, 0, result.length);
        return result;
    }

    /**
     * Reads the number of a line such as {@code WIDTH 100}.
     *
     * @param tokens  tokens of the line.
     * @param keyword keyword of the line.
     * @return the number.
     * @throws GeometryDataException if there is no number or it is not a non-negative whole number.
     */
    private static long number(final String[] tokens, final String keyword) throws GeometryDataException {
        if (tokens.length < 2) {
            throw new GeometryDataException(PCD_PREFIX + keyword + " line has no value");
        }
        final var value = parse(tokens[1], keyword);
        if (value < 0) {
            throw new GeometryDataException(PCD_PREFIX + keyword + " is negative");
        }
        return value;
    }

    /**
     * Parses a whole number.
     *
     * @param text    text to parse.
     * @param keyword keyword of the line, for the message.
     * @return the number; it can be negative.
     * @throws GeometryDataException if the text is not a whole number in the range of an {@code int}, or for
     *                         {@code WIDTH}, {@code HEIGHT} and {@code POINTS}, of a {@code long}.
     */
    private static long parse(final String text, final String keyword) throws GeometryDataException {
        try {
            final var value = Long.parseLong(text);
            final var isSmall = PCDFormat.KEY_SIZE.equals(keyword) || PCDFormat.KEY_COUNT.equals(keyword);
            if (isSmall && (value > Integer.MAX_VALUE || value < Integer.MIN_VALUE)) {
                throw new GeometryDataException(PCD_PREFIX + keyword + " is out of range: " + text);
            }
            return value;
        } catch (final NumberFormatException e) {
            throw new GeometryDataException("Invalid PCD " + keyword + SEPARATOR + text, e);
        }
    }

    /**
     * Values of the lines of a header, as read before the {@code DATA} line.
     *
     * @param version version line value, or null.
     * @param names   field names, or null.
     * @param sizes   field sizes, or null.
     * @param types   field types, or null.
     * @param counts  field counts, or null.
     * @param width   width, or -1 if missing.
     * @param height  height, or -1 if missing.
     * @param points  number of points, or -1 if missing.
     */
    private record RawLines(String version, String[] names, String[] sizes, String[] types, String[] counts,
                            long width, long height, long points) {
    }
}
