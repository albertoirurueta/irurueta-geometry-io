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

import com.irurueta.geometry.io.internal.las.LASFormat;
import com.irurueta.geometry.io.internal.las.LASHeader;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;

/**
 * Loads point clouds from LAS files (ASPRS LAS 1.0 to 1.4, point data record formats 0 to 10).
 * <p>
 * Every chunk has {@link PrimitiveType#POINTS}, no indices, the colours of the record formats that have them
 * (16-bit values are converted to 8 bits, see {@link LASColorDepth}) and the per point values selected with
 * {@link #setAttributes(Set)} as extra vertex attributes named like {@link LASAttribute#getAttributeName()}.
 * Values are stored as {@code float}, so {@link LASAttribute#GPS_TIME} loses precision.
 * <p>
 * Coordinates are computed in {@code double} as {@code integer * scale + offset}, then the origin of
 * {@link PointCloudReader} is subtracted before converting them to {@code float}.
 * <p>
 * Records are read in blocks of whole records, which are decoded from a little endian buffer, so no system call is
 * made for each value and the memory used does not depend on the number of points. Extra bytes of the records,
 * variable length records and waveform packets are skipped.
 * <p>
 * LAZ (compressed LAS) is not supported: loading it fails with a {@link GeometryDataException}.
 */
public class LASReader extends PointCloudReader {

    /**
     * Default attributes read: all of them except the classification flags, the scanner channel, the scan direction
     * and the edge of flight line.
     */
    public static final Set<LASAttribute> DEFAULT_ATTRIBUTES = Set.copyOf(EnumSet.of(LASAttribute.INTENSITY,
            LASAttribute.RETURN_NUMBER, LASAttribute.NUMBER_OF_RETURNS, LASAttribute.CLASSIFICATION,
            LASAttribute.SCAN_ANGLE, LASAttribute.USER_DATA, LASAttribute.POINT_SOURCE_ID, LASAttribute.GPS_TIME,
            LASAttribute.NIR));

    /**
     * Default colour depth.
     */
    public static final LASColorDepth DEFAULT_COLOR_DEPTH = LASColorDepth.AUTO;

    /**
     * Message of the error raised for LAZ files.
     */
    public static final String LAZ_NOT_SUPPORTED = "LAZ (compressed LAS) is not supported";

    /**
     * Number of points with a colour that are inspected by {@link LASColorDepth#AUTO}. Points whose colour is
     * (0, 0, 0) say nothing about the depth, so they are not counted.
     */
    public static final int AUTO_COLOR_SAMPLE_POINTS = 65536;

    /**
     * Fraction of the file that has to be read to notify a progress change.
     */
    public static final float PROGRESS_DELTA = 0.01f;

    /**
     * Extension of LAZ files.
     */
    private static final String LAZ_EXTENSION = ".laz";

    /**
     * Approximate size in bytes of a block of records.
     */
    private static final int BLOCK_BYTES = 1048576;

    /**
     * Number of coordinates and colour components of a point.
     */
    private static final int AXES = 3;

    /**
     * Largest value that fits in 8 bits.
     */
    private static final int MAX_8_BITS = 255;

    /**
     * Mask of an unsigned byte.
     */
    private static final int BYTE_MASK = 0xFF;

    /**
     * Mask of an unsigned short.
     */
    private static final int SHORT_MASK = 0xFFFF;

    /**
     * Shift that converts 16 bits to 8 bits.
     */
    private static final int SHIFT_16_TO_8 = 8;

    /**
     * Offset of the intensity in every record format.
     */
    private static final int INTENSITY_OFFSET = 12;

    /**
     * Offset of the first flags byte in every record format.
     */
    private static final int FLAGS_OFFSET = 14;

    /**
     * Offset of the second flags byte (legacy) or the classification flags (extended) in every record format.
     */
    private static final int FLAGS_2_OFFSET = 15;

    /**
     * Offset of the classification in extended formats and of the scan angle rank in legacy ones.
     */
    private static final int OFFSET_16 = 16;

    /**
     * Offset of the user data in every record format.
     */
    private static final int USER_DATA_OFFSET = 17;

    /**
     * Offset of the scan angle in extended formats and of the point source id in legacy ones.
     */
    private static final int OFFSET_18 = 18;

    /**
     * Offset of the point source id in extended formats.
     */
    private static final int POINT_SOURCE_OFFSET_EXTENDED = 20;

    /**
     * Number of bytes of each colour component.
     */
    private static final int COLOR_COMPONENT_BYTES = 2;

    /**
     * Attributes to be read.
     */
    private Set<LASAttribute> attributes = EnumSet.copyOf(DEFAULT_ATTRIBUTES);

    /**
     * Colour depth of the 16-bit colours.
     */
    private LASColorDepth colorDepth = DEFAULT_COLOR_DEPTH;

    /**
     * Constructor.
     */
    public LASReader() {
        super();
    }

    /**
     * Constructor.
     *
     * @param maxVerticesInChunk maximum number of vertices allowed in a chunk.
     * @throws IllegalArgumentException if provided value is lower than {@link #MIN_MAX_VERTICES_IN_CHUNK}.
     */
    public LASReader(final int maxVerticesInChunk) {
        super();
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
    }

    /**
     * Constructor.
     *
     * @param f file to be loaded.
     * @throws IOException if the file cannot be opened.
     */
    public LASReader(final File f) throws IOException {
        super(f);
    }

    /**
     * Constructor.
     *
     * @param f                  file to be loaded.
     * @param maxVerticesInChunk maximum number of vertices allowed in a chunk.
     * @throws IOException              if the file cannot be opened.
     * @throws IllegalArgumentException if provided value is lower than {@link #MIN_MAX_VERTICES_IN_CHUNK}.
     */
    public LASReader(final File f, final int maxVerticesInChunk) throws IOException {
        super(f);
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
    }

    /**
     * Constructor.
     *
     * @param listener listener to be notified of loading events.
     */
    public LASReader(final GeometryReaderListener listener) {
        super(listener);
    }

    /**
     * Constructor.
     *
     * @param listener           listener to be notified of loading events.
     * @param maxVerticesInChunk maximum number of vertices allowed in a chunk.
     * @throws IllegalArgumentException if provided value is lower than {@link #MIN_MAX_VERTICES_IN_CHUNK}.
     */
    public LASReader(final GeometryReaderListener listener, final int maxVerticesInChunk) {
        super(listener);
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
    }

    /**
     * Constructor.
     *
     * @param f        file to be loaded.
     * @param listener listener to be notified of loading events.
     * @throws IOException if the file cannot be opened.
     */
    public LASReader(final File f, final GeometryReaderListener listener) throws IOException {
        super(f, listener);
    }

    /**
     * Constructor.
     *
     * @param f                  file to be loaded.
     * @param listener           listener to be notified of loading events.
     * @param maxVerticesInChunk maximum number of vertices allowed in a chunk.
     * @throws IOException              if the file cannot be opened.
     * @throws IllegalArgumentException if provided value is lower than {@link #MIN_MAX_VERTICES_IN_CHUNK}.
     */
    public LASReader(final File f, final GeometryReaderListener listener, final int maxVerticesInChunk)
            throws IOException {
        super(f, listener);
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
    }

    /**
     * Gets the values that are read as vertex attributes, when the record format has them.
     *
     * @return copy of the selected attributes.
     */
    public Set<LASAttribute> getAttributes() {
        return EnumSet.copyOf(attributes);
    }

    /**
     * Sets the values to be read as vertex attributes. An empty set reads none. Values that the record format of a
     * file does not have are ignored.
     *
     * @param attributes attributes to be read. The default is {@link #DEFAULT_ATTRIBUTES}.
     * @throws LockedException          if this loader is locked.
     * @throws IllegalArgumentException if the set is null.
     */
    public void setAttributes(final Set<LASAttribute> attributes) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        if (attributes == null) {
            throw new IllegalArgumentException("attributes must not be null");
        }
        this.attributes = attributes.isEmpty() ? EnumSet.noneOf(LASAttribute.class) : EnumSet.copyOf(attributes);
    }

    /**
     * Gets the way 16-bit colours are converted to 8 bits.
     *
     * @return colour depth.
     */
    public LASColorDepth getColorDepth() {
        return colorDepth;
    }

    /**
     * Sets the way 16-bit colours are converted to 8 bits.
     *
     * @param colorDepth colour depth. The default is {@link LASColorDepth#AUTO}.
     * @throws LockedException          if this loader is locked.
     * @throws IllegalArgumentException if the value is null.
     */
    public void setColorDepth(final LASColorDepth colorDepth) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        if (colorDepth == null) {
            throw new IllegalArgumentException("colorDepth must not be null");
        }
        this.colorDepth = colorDepth;
    }

    /**
     * Indicates whether this loader is ready to load a file.
     *
     * @return true if a file has been set.
     */
    @Override
    public boolean isReady() {
        return hasFile();
    }

    /**
     * Gets the format handled by this loader.
     *
     * @return {@link GeometryFormat#LAS}.
     */
    @Override
    public GeometryFormat getGeometryFormat() {
        return GeometryFormat.LAS;
    }

    /**
     * Indicates whether the file has a readable LAS header and is not LAZ.
     *
     * @return true if the file can be loaded by this loader.
     * @throws LockedException if this loader is locked.
     * @throws IOException     if no file has been set or an I/O error occurs.
     */
    @Override
    public boolean isValidFile() throws LockedException, IOException {
        checkCanValidateFile();
        try {
            final var header = LASHeader.read(fileAccess, file.length());
            return !header.isLaz() && !hasLazExtension();
        } catch (final GeometryDataException e) {
            return false;
        } finally {
            fileAccess.seek(0);
        }
    }

    /**
     * Starts loading the file.
     *
     * @return iterator that returns the chunks of the file.
     * @throws LockedException       if this loader is locked.
     * @throws NotReadyException     if no file has been set.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is not a valid LAS file or it is LAZ.
     */
    @Override
    public DataChunkIterator read() throws LockedException, NotReadyException, IOException, GeometryDataException {
        prepareReading();

        final var iterator = readReleasingLockOnFailure(() -> new LASReaderIterator(this));
        iterator.setListener(createRestartingIteratorListener());
        if (!iterator.hasNext()) {
            // a file without points never calls next
            createRestartingIteratorListener().onIteratorFinished(iterator);
        }
        return iterator;
    }

    /**
     * Indicates whether the name of the file is that of a LAZ file.
     *
     * @return true for the extension {@code .laz}.
     */
    private boolean hasLazExtension() {
        return file.getName().toLowerCase(Locale.ROOT).endsWith(LAZ_EXTENSION);
    }

    /**
     * Iterator that reads the points of a LAS file in chunks.
     */
    private final class LASReaderIterator implements DataChunkIterator {

        /**
         * Header of the file.
         */
        private final LASHeader header;

        /**
         * Length of the file.
         */
        private final long fileLength;

        /**
         * Length of each record.
         */
        private final int recordLength;

        /**
         * Scale of each axis.
         */
        private final double[] scale;

        /**
         * Offset of each axis.
         */
        private final double[] offset;

        /**
         * Attributes that are read, in the order of {@link LASAttribute}.
         */
        private final LASAttribute[] activeAttributes;

        /**
         * Indicates whether records have colours.
         */
        private final boolean hasColor;

        /**
         * Indicates whether colours are taken as 8-bit values.
         */
        private final boolean colorsAre8Bit;

        /**
         * Indicates whether the record format is extended (6 to 10).
         */
        private final boolean extended;

        /**
         * Buffer that holds a block of whole records.
         */
        private final byte[] block;

        /**
         * Little endian view of the block.
         */
        private final ByteBuffer buffer;

        /**
         * Number of records of a block.
         */
        private final int blockRecords;

        /**
         * Origin subtracted from the coordinates.
         */
        private final double[] origin = new double[AXES];

        /**
         * Number of points not yet read.
         */
        private long remaining;

        /**
         * Number of points read.
         */
        private long read;

        /**
         * Position at which the notification of progress was last made.
         */
        private long previousPosition;

        /**
         * Listener notified when this iterator finishes.
         */
        private DataChunkIteratorListener listener;

        /**
         * Constructor. Reads the header, rejects LAZ and resolves the origin and the colour depth.
         *
         * @param reader loader that creates this iterator.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the file is not valid or it is LAZ.
         */
        LASReaderIterator(final LASReader reader) throws IOException, GeometryDataException {
            fileLength = file.length();
            header = LASHeader.read(fileAccess, fileLength);
            if (header.isLaz() || hasLazExtension()) {
                throw new GeometryDataException(LAZ_NOT_SUPPORTED);
            }
            recordLength = header.getRecordLength();
            scale = header.getScale();
            offset = header.getOffset();
            extended = LASFormat.isExtended(header.getRecordFormat());
            hasColor = header.hasColor();
            remaining = header.getNumberOfPoints();
            blockRecords = Math.max(1, BLOCK_BYTES / recordLength);
            block = new byte[blockRecords * recordLength];
            buffer = ByteBuffer.wrap(block).order(ByteOrder.LITTLE_ENDIAN);
            activeAttributes = selectAttributes(reader.attributes);

            if (remaining > 0) {
                fileAccess.seek(header.getOffsetToPoints());
                readBlock(1);
                resolveOrigin(coordinate(0, 0), coordinate(1, 0), coordinate(2, 0));
                origin[0] = originX();
                origin[1] = originY();
                origin[2] = originZ();
            } else {
                resolveOrigin(0.0, 0.0, 0.0);
            }
            colorsAre8Bit = hasColor && resolveColorDepth(reader.colorDepth);
            fileAccess.seek(header.getOffsetToPoints());
        }

        /**
         * Indicates whether more points can be read.
         *
         * @return true if a chunk is available.
         */
        @Override
        public boolean hasNext() {
            return remaining > 0;
        }

        /**
         * Reads the next chunk.
         *
         * @return chunk of points.
         * @throws NotAvailableException if no more points are available.
         * @throws GeometryDataException if the file is truncated.
         * @throws IOException           if an I/O error occurs.
         */
        @Override
        public DataChunk next() throws NotAvailableException, GeometryDataException, IOException {
            if (fileAccess == null) {
                throw new IOException();
            }
            if (!hasNext()) {
                throw new NotAvailableException();
            }
            return readChunkReleasingLockOnFailure(this::readNextChunk);
        }

        /**
         * Sets the listener notified when this iterator finishes.
         *
         * @param listener listener to be set.
         */
        void setListener(final DataChunkIteratorListener listener) {
            this.listener = listener;
        }

        /**
         * Reads the next chunk of points.
         *
         * @return chunk of points.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the file is truncated.
         */
        private DataChunk readNextChunk() throws IOException, GeometryDataException {
            final var points = (int) Math.min(getEffectiveMaxVerticesInChunk(), remaining);
            final var coords = new float[AXES * points];
            final var colors = hasColor ? new short[AXES * points] : null;
            final var values = new float[activeAttributes.length][points];
            final var min = new float[AXES];
            final var max = new float[AXES];
            Arrays.fill(min, Float.MAX_VALUE);
            Arrays.fill(max, -Float.MAX_VALUE);

            final var progressStep = Math.max((long) (PROGRESS_DELTA * fileLength), 1);
            var done = 0;
            while (done < points) {
                final var count = Math.min(points - done, blockRecords);
                readBlock(count);
                decodeCoordinates(count, coords, done, min, max);
                if (hasColor) {
                    decodeColors(count, colors, done);
                }
                for (var i = 0; i < activeAttributes.length; i++) {
                    decodeAttribute(activeAttributes[i], count, values[i], done);
                }
                done += count;
                read += count;

                final var position = header.getOffsetToPoints() + read * recordLength;
                if (LASReader.this.listener != null && position - previousPosition >= progressStep) {
                    previousPosition = position;
                    LASReader.this.listener.onReadProgressChange(LASReader.this, (float) position / fileLength);
                }
            }
            remaining -= points;

            final var chunk = new DataChunk();
            chunk.setPrimitiveType(PrimitiveType.POINTS);
            chunk.setVerticesCoordinatesData(coords);
            chunk.setMinX(min[0]);
            chunk.setMinY(min[1]);
            chunk.setMinZ(min[2]);
            chunk.setMaxX(max[0]);
            chunk.setMaxY(max[1]);
            chunk.setMaxZ(max[2]);
            if (colors != null) {
                chunk.setColorData(colors);
                chunk.setColorComponents(AXES);
            }
            for (var i = 0; i < activeAttributes.length; i++) {
                chunk.addVertexAttribute(new VertexAttribute(activeAttributes[i].getAttributeName(), 1, values[i]));
            }

            if (!hasNext() && listener != null) {
                listener.onIteratorFinished(this);
            }
            return chunk;
        }

        /**
         * Selects the requested attributes that the record format has.
         *
         * @param requested requested attributes.
         * @return selected attributes in the order of {@link LASAttribute}.
         */
        private LASAttribute[] selectAttributes(final Set<LASAttribute> requested) {
            final var selected = EnumSet.noneOf(LASAttribute.class);
            for (final var attribute : requested) {
                final var available = switch (attribute) {
                    case GPS_TIME -> header.hasGpsTime();
                    case NIR -> header.hasNir();
                    case CLASSIFICATION_FLAGS, SCANNER_CHANNEL -> extended;
                    default -> true;
                };
                if (available) {
                    selected.add(attribute);
                }
            }
            return selected.toArray(new LASAttribute[0]);
        }

        /**
         * Decides whether colours are 8-bit values. Points without colour (0, 0, 0) are read and skipped until
         * {@link #AUTO_COLOR_SAMPLE_POINTS} points with a colour have been inspected, so a file that starts with
         * uncoloured points is not taken as 8-bit by mistake.
         *
         * @param depth requested depth.
         * @return true for 8-bit colours.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the file is truncated.
         */
        private boolean resolveColorDepth(final LASColorDepth depth) throws IOException, GeometryDataException {
            if (depth != LASColorDepth.AUTO) {
                return depth == LASColorDepth.BITS_8;
            }
            var left = remaining;
            var colored = 0;
            fileAccess.seek(header.getOffsetToPoints());
            final var colorOffset = header.getColorOffset();
            while (left > 0 && colored < AUTO_COLOR_SAMPLE_POINTS) {
                final var count = (int) Math.min(left, blockRecords);
                readBlock(count);
                for (var i = 0; i < count; i++) {
                    final var at = i * recordLength + colorOffset;
                    var largest = 0;
                    for (var c = 0; c < AXES; c++) {
                        largest = Math.max(largest, buffer.getShort(at + c * COLOR_COMPONENT_BYTES) & SHORT_MASK);
                    }
                    if (largest > MAX_8_BITS) {
                        return false;
                    }
                    if (largest > 0) {
                        colored++;
                    }
                }
                left -= count;
            }
            return true;
        }

        /**
         * Reads whole records into the block.
         *
         * @param count number of records.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the file ends before the records.
         */
        private void readBlock(final int count) throws IOException, GeometryDataException {
            final var length = count * recordLength;
            var done = 0;
            while (done < length) {
                final var n = fileAccess.read(block, done, length - done);
                if (n <= 0) {
                    throw new GeometryDataException("Truncated LAS points");
                }
                done += n;
            }
        }

        /**
         * Gets a coordinate of a record of the block.
         *
         * @param axis   axis (0 to 2).
         * @param record index of the record in the block.
         * @return coordinate with scale and offset applied.
         */
        private double coordinate(final int axis, final int record) {
            return buffer.getInt(record * recordLength + axis * Integer.BYTES) * scale[axis] + offset[axis];
        }

        /**
         * Decodes the coordinates of the block, subtracting the origin, and updates the bounds.
         *
         * @param count  number of records in the block.
         * @param coords destination array.
         * @param first  index of the first point of the block in the chunk.
         * @param min    minimum of each axis of the chunk, updated.
         * @param max    maximum of each axis of the chunk, updated.
         */
        private void decodeCoordinates(final int count, final float[] coords, final int first,
                                       final float[] min, final float[] max) {
            for (var i = 0; i < count; i++) {
                final var base = (first + i) * AXES;
                for (var axis = 0; axis < AXES; axis++) {
                    final var value = (float) (coordinate(axis, i) - origin[axis]);
                    coords[base + axis] = value;
                    if (value < min[axis]) {
                        min[axis] = value;
                    }
                    if (value > max[axis]) {
                        max[axis] = value;
                    }
                }
            }
        }

        /**
         * Decodes the colours of the block.
         *
         * @param count  number of records in the block.
         * @param colors destination array.
         * @param first  index of the first point of the block in the chunk.
         */
        private void decodeColors(final int count, final short[] colors, final int first) {
            final var colorOffset = header.getColorOffset();
            for (var i = 0; i < count; i++) {
                final var at = i * recordLength + colorOffset;
                final var base = (first + i) * AXES;
                for (var c = 0; c < AXES; c++) {
                    final var value = buffer.getShort(at + c * COLOR_COMPONENT_BYTES) & SHORT_MASK;
                    colors[base + c] = (short) (colorsAre8Bit ? Math.min(value, MAX_8_BITS)
                            : value >> SHIFT_16_TO_8);
                }
            }
        }

        /**
         * Decodes one attribute of the records of the block.
         *
         * @param attribute attribute to be decoded.
         * @param count     number of records in the block.
         * @param dest      destination array.
         * @param first     index of the first point of the block in the chunk.
         */
        private void decodeAttribute(final LASAttribute attribute, final int count, final float[] dest,
                                     final int first) {
            for (var i = 0; i < count; i++) {
                dest[first + i] = decodeValue(attribute, i * recordLength);
            }
        }

        /**
         * Decodes the value of an attribute of a record.
         *
         * @param attribute attribute to be decoded.
         * @param at        position of the record in the block.
         * @return value as float.
         */
        private float decodeValue(final LASAttribute attribute, final int at) {
            return switch (attribute) {
                case INTENSITY -> buffer.getShort(at + INTENSITY_OFFSET) & SHORT_MASK;
                case RETURN_NUMBER -> buffer.get(at + FLAGS_OFFSET)
                        & (extended ? LASFormat.RETURN_NUMBER_MASK_EXTENDED : LASFormat.RETURN_NUMBER_MASK);
                case NUMBER_OF_RETURNS -> extended
                        ? (buffer.get(at + FLAGS_OFFSET) & BYTE_MASK) >> LASFormat.NUMBER_OF_RETURNS_SHIFT_EXTENDED
                        : (buffer.get(at + FLAGS_OFFSET) >> LASFormat.NUMBER_OF_RETURNS_SHIFT)
                        & LASFormat.NUMBER_OF_RETURNS_MASK;
                case CLASSIFICATION -> extended ? buffer.get(at + OFFSET_16) & BYTE_MASK
                        : buffer.get(at + FLAGS_2_OFFSET) & LASFormat.CLASSIFICATION_MASK_LEGACY;
                case SCAN_ANGLE -> extended ? buffer.getShort(at + OFFSET_18) * LASFormat.SCAN_ANGLE_FACTOR
                        : buffer.get(at + OFFSET_16);
                case USER_DATA -> buffer.get(at + USER_DATA_OFFSET) & BYTE_MASK;
                case POINT_SOURCE_ID -> buffer.getShort(at + (extended ? POINT_SOURCE_OFFSET_EXTENDED : OFFSET_18))
                        & SHORT_MASK;
                case GPS_TIME -> (float) buffer.getDouble(at + header.getGpsTimeOffset());
                case NIR -> buffer.getShort(at + header.getNirOffset()) & SHORT_MASK;
                case CLASSIFICATION_FLAGS -> buffer.get(at + FLAGS_2_OFFSET) & LASFormat.CLASSIFICATION_FLAGS_MASK;
                case SCANNER_CHANNEL -> ((buffer.get(at + FLAGS_2_OFFSET) & BYTE_MASK)
                        >> LASFormat.SCANNER_CHANNEL_SHIFT) & LASFormat.SCANNER_CHANNEL_MASK;
                case SCAN_DIRECTION -> flag(at, LASFormat.SCAN_DIRECTION_BIT);
                case EDGE_OF_FLIGHT_LINE -> flag(at, LASFormat.EDGE_OF_FLIGHT_LINE_BIT);
            };
        }

        /**
         * Reads a bit of a flags byte.
         *
         * @param at   position of the record in the block.
         * @param mask bit mask.
         * @return 1 when the bit is set, otherwise 0.
         */
        private float flag(final int at, final int mask) {
            final var flagsOffset = extended ? FLAGS_2_OFFSET : FLAGS_OFFSET;
            return (buffer.get(at + flagsOffset) & mask) != 0 ? 1.0f : 0.0f;
        }
    }
}
