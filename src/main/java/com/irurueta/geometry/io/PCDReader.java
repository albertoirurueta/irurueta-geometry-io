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

import com.irurueta.geometry.io.internal.core.TextLines;
import com.irurueta.geometry.io.internal.pcd.PCDDataKind;
import com.irurueta.geometry.io.internal.pcd.PCDField;
import com.irurueta.geometry.io.internal.pcd.PCDFormat;
import com.irurueta.geometry.io.internal.pcd.PCDHeader;
import com.irurueta.geometry.io.internal.pcd.PCDLzf;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Loads point clouds stored in PCD files (Point Cloud Library), with ASCII, binary and {@code binary_compressed}
 * data. Data is loaded in chunks containing a limited number of points.
 * <p>
 * Fields {@code x}, {@code y} and {@code z} are required (with a count of 1) and give the coordinates, which
 * can be stored as {@code I}, {@code U} or {@code F} of 1, 2, 4 or 8 bytes. The fields {@code normal_x},
 * {@code normal_y} and {@code normal_z} give the normals, {@code rgb} and {@code rgba} (4 bytes) give the colours
 * (0-255, with 4 components for {@code rgba}) and any other field that is not padding ({@code _}) is returned as a
 * {@link VertexAttribute} named as the field, with as many components as its count (for instance {@code intensity}).
 * Attributes can be disabled with {@link #setExtraAttributesEnabled(boolean)}.
 * <p>
 * The colour of {@code rgb} is stored as {@code 0x00RRGGBB} in a 4 byte field of type {@code F} or {@code U}. In
 * ASCII files a value of 1 or more is that number (as a whole number or as a decimal such as {@code 4.2108e+06}),
 * and any other value is a {@code float} whose bits are the colour.
 * <p>
 * Points with coordinates that are not finite (organised clouds use NaN) are skipped. The viewpoint of the header is
 * not applied. Coordinates are returned relative to an origin, see {@link PointCloudReader}. A file that ends before
 * the number of points declared in its header is a corrupted file.
 * <p>
 * {@code binary_compressed} data is decoded into a temporary file, which is deleted when loading finishes, when it
 * fails, when it is abandoned and when this loader is closed.
 */
public class PCDReader extends PointCloudReader {

    /**
     * Default value of whether the fields that are not coordinates, normals or colours are returned as vertex
     * attributes.
     */
    public static final boolean DEFAULT_EXTRA_ATTRIBUTES_ENABLED = true;

    /**
     * Amount of progress variation (1%) used to notify progress.
     */
    private static final float PROGRESS_DELTA = 0.01f;

    /**
     * Maximum number of points that are decoded from a block of binary data.
     */
    private static final int BLOCK_POINTS = 4096;

    /**
     * Maximum number of bytes of a block of binary data, unless a single record is larger.
     */
    private static final int BLOCK_BYTES = 4 * 1024 * 1024;

    /**
     * Maximum number of values (coordinates, colours, normals and attributes) that a chunk holds, unless a single
     * point has more. It bounds the memory of a chunk when the records are very wide.
     */
    private static final int MAX_CHUNK_VALUES = 16 * 1024 * 1024;

    /**
     * Number of bytes of the first bytes of a file that are checked to be text by {@link #isValidFile()}.
     */
    private static final int PROBE_SIZE = 32;

    /**
     * Number of bytes of the sizes at the start of {@code binary_compressed} data (compressed and uncompressed).
     */
    private static final int COMPRESSED_PREFIX_SIZE = 8;

    /**
     * Prefix of the name of temporary files.
     */
    private static final String TEMPORARY_PREFIX = "pcd-";

    /**
     * Suffix of the name of temporary files.
     */
    private static final String TEMPORARY_SUFFIX = ".tmp";

    /**
     * Number of coordinates of a point and of components of a normal.
     */
    private static final int COMPONENTS_3D = 3;

    /**
     * Number of components of the colour of {@code rgb} fields.
     */
    private static final int RGB_COMPONENTS = 3;

    /**
     * Number of components of the colour of {@code rgba} fields.
     */
    private static final int RGBA_COMPONENTS = 4;

    /**
     * Mask of a colour channel.
     */
    private static final int CHANNEL_MASK = 0xFF;

    /**
     * Mask to read an unsigned 16 bit value.
     */
    private static final int UNSIGNED_SHORT_MASK = 0xFFFF;

    /**
     * Message of the exception thrown when the data ends before the declared number of points.
     */
    private static final String TRUNCATED_MESSAGE = "PCD data is truncated";

    /**
     * Mask of 32 bits.
     */
    private static final long UNSIGNED_INT_MASK = 0xFFFFFFFFL;

    /**
     * Bits to shift the red channel.
     */
    private static final int RED_SHIFT = 16;

    /**
     * Bits to shift the green channel.
     */
    private static final int GREEN_SHIFT = 8;

    /**
     * Bits to shift the alpha channel.
     */
    private static final int ALPHA_SHIFT = 24;

    /**
     * Length of the words {@code nan} and {@code inf}.
     */
    private static final int SPECIAL_LENGTH = 3;

    /**
     * Iterator in charge of loading file data in chunks.
     */
    private PCDReaderIterator readerIterator;

    /**
     * Indicates whether the fields that are not coordinates, normals or colours are returned as vertex attributes.
     */
    private boolean extraAttributesEnabled = DEFAULT_EXTRA_ATTRIBUTES_ENABLED;

    /**
     * Folder of the temporary files, or null for the default one of the system.
     */
    private File temporaryFolder;

    /**
     * Constructor.
     */
    public PCDReader() {
        super();
    }

    /**
     * Constructor.
     *
     * @param maxVerticesInChunk Maximum number of vertices allowed in a chunk.
     *                           Once this value is exceeded when loading a file, a new chunk of data is
     *                           created.
     * @throws IllegalArgumentException if maximum number of vertices allowed in
     *                                  a chunk is lower than 1.
     */
    public PCDReader(final int maxVerticesInChunk) {
        super();
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
    }

    /**
     * Constructor.
     *
     * @param f file to be loaded.
     * @throws IOException if an I/O error occurs.
     */
    public PCDReader(final File f) throws IOException {
        super(f);
    }

    /**
     * Constructor.
     *
     * @param f                  file to be loaded.
     * @param maxVerticesInChunk Maximum number of vertices allowed in a chunk.
     *                           Once this value is exceeded when loading a file, a new chunk of data is
     *                           created.
     * @throws IllegalArgumentException if maximum number of vertices allowed in
     *                                  a chunk is lower than 1.
     * @throws IOException              if an I/O error occurs.
     */
    public PCDReader(final File f, final int maxVerticesInChunk) throws IOException {
        super(f);
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
    }

    /**
     * Constructor.
     *
     * @param listener listener to be notified of loading progress and when
     *                 loading process starts or finishes.
     */
    public PCDReader(final GeometryReaderListener listener) {
        super(listener);
    }

    /**
     * Constructor.
     *
     * @param listener           listener to be notified of loading progress and when
     *                           loading process starts or finishes.
     * @param maxVerticesInChunk Maximum number of vertices allowed in a chunk.
     *                           Once this value is exceeded when loading a file, a new chunk of data is
     *                           created.
     * @throws IllegalArgumentException if maximum number of vertices allowed in
     *                                  a chunk is lower than 1.
     */
    public PCDReader(final GeometryReaderListener listener, final int maxVerticesInChunk) {
        super(listener);
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
    }

    /**
     * Constructor.
     *
     * @param f        file to be loaded.
     * @param listener listener to be notified of loading progress and when
     *                 loading process starts or finishes.
     * @throws IOException if an I/O error occurs.
     */
    public PCDReader(final File f, final GeometryReaderListener listener) throws IOException {
        super(f, listener);
    }

    /**
     * Constructor.
     *
     * @param f                  file to be loaded.
     * @param listener           listener to be notified of loading progress and when
     *                           loading process starts or finishes.
     * @param maxVerticesInChunk Maximum number of vertices allowed in a chunk.
     *                           Once this value is exceeded when loading a file, a new chunk of data is
     *                           created.
     * @throws IllegalArgumentException if maximum number of vertices allowed in
     *                                  a chunk is lower than 1.
     * @throws IOException              if an I/O error occurs.
     */
    public PCDReader(final File f, final GeometryReaderListener listener, final int maxVerticesInChunk)
            throws IOException {
        super(f, listener);
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
    }

    /**
     * Indicates whether the fields that are not coordinates, normals or colours (such as {@code intensity}) are
     * returned as vertex attributes.
     * By default, this is {@link #DEFAULT_EXTRA_ATTRIBUTES_ENABLED}.
     *
     * @return true if attributes are returned, false otherwise.
     */
    public boolean isExtraAttributesEnabled() {
        return extraAttributesEnabled;
    }

    /**
     * Sets whether the fields that are not coordinates, normals or colours (such as {@code intensity}) are
     * returned as vertex attributes.
     *
     * @param extraAttributesEnabled true to return attributes, false to ignore them.
     * @throws LockedException raised if this instance is already locked.
     */
    public void setExtraAttributesEnabled(final boolean extraAttributesEnabled) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        this.extraAttributesEnabled = extraAttributesEnabled;
    }

    /**
     * Gets the folder where the temporary file of {@code binary_compressed} data is created.
     *
     * @return temporary folder, or null if the default one of the system is used.
     */
    public File getTemporaryFolder() {
        return temporaryFolder;
    }

    /**
     * Sets the folder where the temporary file of {@code binary_compressed} data is created.
     *
     * @param temporaryFolder temporary folder, or null to use the default one of the system.
     * @throws LockedException raised if this instance is already locked.
     */
    public void setTemporaryFolder(final File temporaryFolder) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        this.temporaryFolder = temporaryFolder;
    }

    /**
     * Determines if this loader is ready to start loading a file.
     * This is true once a file has been provided.
     *
     * @return true if ready to start loading a file, false otherwise.
     */
    @Override
    public boolean isReady() {
        return hasFile();
    }

    /**
     * Returns the format supported by this class, which is {@link GeometryFormat#PCD}.
     *
     * @return format supported by this class.
     */
    @Override
    public GeometryFormat getGeometryFormat() {
        return GeometryFormat.PCD;
    }

    /**
     * Determines if provided file is a valid file that can be read by this loader.
     * A file is valid if it starts with text, its header can be read up to the {@code DATA} line and it has the
     * fields {@code x}, {@code y} and {@code z}. Data is not checked.
     * The file access is left at the start of the file, so the file can be validated several times and loaded
     * afterwards.
     *
     * @return true if file is valid, false otherwise.
     * @throws LockedException raised if this instance is already locked.
     * @throws IOException     if an I/O error occurs.
     */
    @Override
    public boolean isValidFile() throws LockedException, IOException {
        checkCanValidateFile();
        try {
            fileAccess.seek(0);
            if (!startsWithText()) {
                return false;
            }
            fileAccess.seek(0);
            if (!startsWithKeyword()) {
                return false;
            }
            fileAccess.seek(0);
            checkCoordinates(PCDHeader.read(fileAccess));
            return true;
        } catch (final GeometryDataException e) {
            return false;
        } finally {
            fileAccess.seek(0);
        }
    }

    /**
     * Starts the loading process of provided file.
     * This method returns a DataChunkIterator to start the iterative process to
     * load a file in small chunks of data.
     *
     * @return a loader iterator to read the file in a step-by-step process.
     * @throws LockedException       raised if this instance is already locked.
     * @throws NotReadyException     raised if this instance is not yet ready.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if file is corrupted or cannot be interpreted.
     */
    @Override
    public DataChunkIterator read() throws LockedException, NotReadyException, IOException, GeometryDataException {
        prepareReading();

        // do not leave this loader locked if file cannot be loaded
        readerIterator = readReleasingLockOnFailure(() -> new PCDReaderIterator(this));
        readerIterator.setListener(createRestartingIteratorListener());
        return readerIterator;
    }

    /**
     * Closes file provided to this loader and deletes the temporary file, if any.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Override
    public void close() throws IOException {
        releaseIterator();
        super.close();
    }

    /**
     * Abandons the loading process, if any, and deletes the temporary file.
     */
    @Override
    void abandonReading() {
        releaseIterator();
        super.abandonReading();
    }

    /**
     * Releases the resources of the current iterator, if any.
     */
    private void releaseIterator() {
        if (readerIterator != null) {
            readerIterator.release();
        }
    }

    /**
     * Checks that the first bytes of the file are text.
     * The file access position is undefined after this method returns.
     *
     * @return true if the first bytes are text.
     * @throws IOException if an I/O error occurs.
     */
    private boolean startsWithText() throws IOException {
        final var probe = new byte[(int) Math.min(PROBE_SIZE, file.length())];
        final var read = fileAccess.read(probe);
        for (var i = 0; i < read; i++) {
            final var b = probe[i];
            final var isControl = b < ' ' && b != '\t' && b != '\n' && b != '\r';
            if (isControl || b == Byte.MAX_VALUE) {
                return false;
            }
        }
        return read > 0;
    }

    /**
     * Checks that the first line that is not blank nor a comment starts with a keyword that a header begins with.
     * The file access position is undefined after this method returns.
     *
     * @return true if the keyword is found.
     * @throws IOException if an I/O error occurs.
     */
    private boolean startsWithKeyword() throws IOException {
        String line;
        while ((line = fileAccess.readLine()) != null) {
            final var tokens = TextLines.split(line);
            if (tokens.length > 0 && tokens[0].charAt(0) != PCDFormat.COMMENT) {
                final var keyword = tokens[0].toUpperCase(Locale.ROOT);
                return PCDFormat.KEY_VERSION.equals(keyword) || PCDFormat.KEY_FIELDS.equals(keyword)
                        || PCDFormat.KEY_COLUMNS.equals(keyword);
            }
        }
        return false;
    }

    /**
     * Checks that the header has the fields {@code x}, {@code y} and {@code z} with a count of 1.
     *
     * @param header header to be checked.
     * @throws GeometryDataException if any of them is missing or has another count.
     */
    private static void checkCoordinates(final PCDHeader header) throws GeometryDataException {
        for (final var name : List.of(PCDFormat.FIELD_X, PCDFormat.FIELD_Y, PCDFormat.FIELD_Z)) {
            final var field = header.find(name);
            if (field == null) {
                throw new GeometryDataException("PCD header has no field " + name);
            }
            if (field.count() != 1) {
                throw new GeometryDataException("PCD field " + name + " must have a COUNT of 1");
            }
        }
    }

    /**
     * Reads exactly the requested bytes.
     *
     * @param source file access to read from.
     * @param buffer array where bytes are stored.
     * @param length number of bytes to read.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if data ends before the requested bytes.
     */
    private static void readFully(final AbstractFileAccess source, final byte[] buffer, final int length)
            throws IOException, GeometryDataException {
        var done = 0;
        while (done < length) {
            final var n = source.read(buffer, done, length - done);
            if (n < 0) {
                throw new GeometryDataException(TRUNCATED_MESSAGE);
            }
            done += n;
        }
    }

    /**
     * Decodes a value of a binary field.
     *
     * @param buffer little endian buffer.
     * @param pos    position of the value.
     * @param type   type of the field ({@code I}, {@code U} or {@code F}).
     * @param size   size in bytes of the value.
     * @return the value.
     */
    private static double decode(final ByteBuffer buffer, final int pos, final char type, final int size) {
        return switch (type) {
            case PCDFormat.TYPE_FLOAT -> size == PCDFormat.SIZE_4 ? buffer.getFloat(pos) : buffer.getDouble(pos);
            case PCDFormat.TYPE_SIGNED -> switch (size) {
                case PCDFormat.SIZE_1 -> buffer.get(pos);
                case PCDFormat.SIZE_2 -> buffer.getShort(pos);
                case PCDFormat.SIZE_4 -> buffer.getInt(pos);
                default -> (double) buffer.getLong(pos);
            };
            default -> switch (size) {
                case PCDFormat.SIZE_1 -> buffer.get(pos) & CHANNEL_MASK;
                case PCDFormat.SIZE_2 -> buffer.getShort(pos) & UNSIGNED_SHORT_MASK;
                case PCDFormat.SIZE_4 -> buffer.getInt(pos) & UNSIGNED_INT_MASK;
                default -> unsignedToDouble(buffer.getLong(pos));
            };
        };
    }

    /**
     * Converts an unsigned 64-bit value to {@code double}.
     *
     * @param value value whose bits are an unsigned number.
     * @return the number.
     */
    private static double unsignedToDouble(final long value) {
        return value >= 0 ? (double) value : (double) (value >>> 1) * 2.0 + (value & 1L);
    }

    /**
     * Parses a number of an ASCII file, which can be {@code nan} or {@code inf}.
     *
     * @param line  line with the token.
     * @param start index of the first character of the token.
     * @param end   index after the last character of the token.
     * @return the number.
     * @throws GeometryDataException if the token is not a number.
     */
    private static double parseNumber(final String line, final int start, final int end) throws GeometryDataException {
        final var token = line.substring(start, end);
        final var signed = token.charAt(0) == '-' || token.charAt(0) == '+';
        final var first = token.charAt(signed ? Math.min(1, token.length() - 1) : 0);
        if (first == 'n' || first == 'N' || first == 'i' || first == 'I') {
            final var word = signed ? token.substring(1) : token;
            if (word.length() == SPECIAL_LENGTH && "nan".equalsIgnoreCase(word)) {
                return Double.NaN;
            }
            if (word.length() == SPECIAL_LENGTH && "inf".equalsIgnoreCase(word)) {
                return token.charAt(0) == '-' ? Double.NEGATIVE_INFINITY : Double.POSITIVE_INFINITY;
            }
        }
        try {
            return Double.parseDouble(token);
        } catch (final NumberFormatException e) {
            throw new GeometryDataException("Invalid PCD number: " + token, e);
        }
    }

    /**
     * Iterator that loads the points of a PCD file in chunks.
     */
    private class PCDReaderIterator implements DataChunkIterator {

        /**
         * Reference to the loader.
         */
        private final PCDReader reader;

        /**
         * Header of the file.
         */
        private final PCDHeader header;

        /**
         * Number of points declared in the header.
         */
        private final long points;

        /**
         * Number of columns (values of a point) in ASCII files.
         */
        private final int totalValues;

        /**
         * Field of each column.
         */
        private final int[] columnField;

        /**
         * Component of the field of each column.
         */
        private final int[] columnComponent;

        /**
         * Indicates whether each column is read.
         */
        private final boolean[] columnUsed;

        /**
         * Columns that are read.
         */
        private final int[] usedColumns;

        /**
         * Index of the first column of each field.
         */
        private final int[] fieldFirstColumn;

        /**
         * Columns of x, y and z.
         */
        private final int[] coordinateColumns = new int[COMPONENTS_3D];

        /**
         * Columns of the normal, or null when there are no normals.
         */
        private int[] normalColumns;

        /**
         * Column of the colour, or -1 when there is no colour.
         */
        private int colorColumn = -1;

        /**
         * Number of components of the colour.
         */
        private int colorComponents;

        /**
         * Names of the attributes.
         */
        private final List<String> attributeNames = new ArrayList<>();

        /**
         * Number of components of each attribute.
         */
        private final List<Integer> attributeComponents = new ArrayList<>();

        /**
         * First column of each attribute.
         */
        private final List<Integer> attributeColumns = new ArrayList<>();

        /**
         * Values of a point.
         */
        private final double[] row;

        /**
         * Buffer of each field in binary data.
         */
        private final ByteBuffer[] fieldBuffers;

        /**
         * Position in its buffer of the first value of each field.
         */
        private final int[] fieldBase;

        /**
         * Distance in bytes between the values of a field in consecutive points.
         */
        private final int[] fieldStride;

        /**
         * Bytes of a block of binary records, or null.
         */
        private byte[] recordBytes;

        /**
         * Bytes of each field in a block of {@code binary_compressed} data, or null.
         */
        private byte[][] fieldBytes;

        /**
         * File access to the decoded temporary file of {@code binary_compressed} data, or null.
         */
        private AbstractFileAccess dataAccess;

        /**
         * Temporary file of {@code binary_compressed} data, or null.
         */
        private File temporaryFile;

        /**
         * Listener notified when the iterator finishes.
         */
        private DataChunkIteratorListener listener;

        /**
         * Length of the file.
         */
        private final long fileLength;

        /**
         * Number of points read, valid or not.
         */
        private long pointsRead;

        /**
         * Indicates whether the origin has been resolved with the first point.
         */
        private boolean originResolved;

        /**
         * Indicates whether the last chunk has been returned.
         */
        private boolean finished;

        /**
         * Last progress notified.
         */
        private float lastProgress;

        /**
         * Coordinates of the chunk being built.
         */
        private float[] coords;

        /**
         * Normals of the chunk being built.
         */
        private float[] normals;

        /**
         * Colours of the chunk being built.
         */
        private short[] colors;

        /**
         * Attributes of the chunk being built.
         */
        private float[][] attributes;

        /**
         * Number of points of the chunk being built.
         */
        private int count;

        /**
         * Bounds of the chunk being built.
         */
        private final float[] bounds = new float[2 * COMPONENTS_3D];

        /**
         * Constructor.
         *
         * @param reader reference to the loader.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the file is corrupted or cannot be understood.
         */
        PCDReaderIterator(final PCDReader reader) throws IOException, GeometryDataException {
            this.reader = reader;
            fileAccess.seek(0);
            header = PCDHeader.read(fileAccess);
            checkCoordinates(header);
            points = header.getPoints();
            fileLength = file.length();

            final var fields = header.getFields();
            var columns = 0;
            fieldFirstColumn = new int[fields.size()];
            for (var i = 0; i < fields.size(); i++) {
                fieldFirstColumn[i] = columns;
                columns += fields.get(i).count();
            }
            totalValues = columns;
            columnField = new int[totalValues];
            columnComponent = new int[totalValues];
            columnUsed = new boolean[totalValues];
            for (var i = 0; i < fields.size(); i++) {
                for (var c = 0; c < fields.get(i).count(); c++) {
                    columnField[fieldFirstColumn[i] + c] = i;
                    columnComponent[fieldFirstColumn[i] + c] = c;
                }
            }
            row = new double[totalValues];
            mapFields(fields);

            final var used = new ArrayList<Integer>();
            for (var i = 0; i < totalValues; i++) {
                if (columnUsed[i]) {
                    used.add(i);
                }
            }
            usedColumns = used.stream().mapToInt(Integer::intValue).toArray();

            fieldBuffers = new ByteBuffer[fields.size()];
            fieldBase = new int[fields.size()];
            fieldStride = new int[fields.size()];
            try {
                setUpData();
            } catch (final IOException | GeometryDataException | RuntimeException e) {
                release();
                throw e;
            }
        }

        /**
         * Sets the listener notified when the iterator finishes.
         *
         * @param listener listener of this iterator.
         */
        public void setListener(final DataChunkIteratorListener listener) {
            this.listener = listener;
        }

        /**
         * Indicates if there is another chunk of data to be loaded.
         *
         * @return true if there is another chunk of data, false otherwise.
         */
        @Override
        public boolean hasNext() {
            return !finished;
        }

        /**
         * Loads and returns next chunk of data, if available.
         *
         * @return next chunk of data.
         * @throws NotAvailableException thrown if no more data is available.
         * @throws GeometryDataException if file data is corrupt or cannot be understood.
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

            // do not leave loader locked if file cannot be read
            try {
                return readChunkReleasingLockOnFailure(this::readNextChunk);
            } catch (final IOException | GeometryDataException | NotAvailableException | RuntimeException e) {
                release();
                throw e;
            }
        }

        /**
         * Closes the file access to the temporary file and deletes it.
         */
        void release() {
            if (dataAccess != null) {
                try {
                    dataAccess.close();
                } catch (final IOException ignored) {
                    // this is the best effort operation, if it fails it is ignored
                }
                dataAccess = null;
            }
            if (temporaryFile != null) {
                try {
                    Files.deleteIfExists(temporaryFile.toPath());
                } catch (final IOException ignored) {
                    // this is the best effort operation, if it fails it is ignored
                }
                temporaryFile = null;
            }
        }

        /**
         * Finds the columns of coordinates, normals, colour and attributes.
         *
         * @param fields fields of the header.
         */
        private void mapFields(final List<PCDField> fields) {
            final var handled = new boolean[fields.size()];
            for (var i = 0; i < fields.size(); i++) {
                final var name = fields.get(i).name();
                switch (name) {
                    case PCDFormat.FIELD_X -> useCoordinate(handled, i, 0);
                    case PCDFormat.FIELD_Y -> useCoordinate(handled, i, 1);
                    case PCDFormat.FIELD_Z -> useCoordinate(handled, i, 2);
                    default -> {
                        // not a coordinate
                    }
                }
            }
            mapNormals(handled);
            for (var i = 0; i < fields.size() && colorColumn < 0; i++) {
                final var field = fields.get(i);
                final var isRgb = PCDFormat.FIELD_RGB.equals(field.name());
                final var isRgba = PCDFormat.FIELD_RGBA.equals(field.name());
                if ((isRgb || isRgba) && field.count() == 1 && field.size() == PCDFormat.SIZE_4) {
                    handled[i] = true;
                    colorColumn = fieldFirstColumn[i];
                    colorComponents = isRgb ? RGB_COMPONENTS : RGBA_COMPONENTS;
                    columnUsed[colorColumn] = true;
                }
            }
            for (var i = 0; i < fields.size(); i++) {
                final var field = fields.get(i);
                if (handled[i] || field.isPadding()) {
                    continue;
                }
                if (extraAttributesEnabled) {
                    attributeNames.add(field.name());
                    attributeComponents.add(field.count());
                    attributeColumns.add(fieldFirstColumn[i]);
                    for (var c = 0; c < field.count(); c++) {
                        columnUsed[fieldFirstColumn[i] + c] = true;
                    }
                }
            }
        }

        /**
         * Marks a field as one of the coordinates.
         *
         * @param handled fields that are already used.
         * @param field   index of the field.
         * @param axis    0 for x, 1 for y and 2 for z.
         */
        private void useCoordinate(final boolean[] handled, final int field, final int axis) {
            handled[field] = true;
            coordinateColumns[axis] = fieldFirstColumn[field];
            columnUsed[fieldFirstColumn[field]] = true;
        }

        /**
         * Finds the normals, which need the three fields with a count of 1.
         *
         * @param handled fields that are already used.
         */
        private void mapNormals(final boolean[] handled) {
            final var names = List.of(PCDFormat.FIELD_NORMAL_X, PCDFormat.FIELD_NORMAL_Y, PCDFormat.FIELD_NORMAL_Z);
            final var columns = new int[COMPONENTS_3D];
            final var indices = new int[COMPONENTS_3D];
            for (var axis = 0; axis < COMPONENTS_3D; axis++) {
                final var field = header.find(names.get(axis));
                if (field == null || field.count() != 1) {
                    return;
                }
                indices[axis] = header.getFields().indexOf(field);
                columns[axis] = fieldFirstColumn[indices[axis]];
            }
            for (var axis = 0; axis < COMPONENTS_3D; axis++) {
                handled[indices[axis]] = true;
                columnUsed[columns[axis]] = true;
            }
            normalColumns = columns;
        }

        /**
         * Prepares the reading of the data section.
         *
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if data is corrupted.
         */
        private void setUpData() throws IOException, GeometryDataException {
            if (points == 0) {
                return;
            }
            final var recordSize = header.getRecordSize();
            final var dataPosition = header.getDataPosition();
            fileAccess.seek(dataPosition);
            switch (header.getData()) {
                case ASCII -> {
                    // lines are read as chunks are requested
                }
                case BINARY -> {
                    if (expectedBytes() > fileLength - dataPosition) {
                        throw new GeometryDataException(TRUNCATED_MESSAGE);
                    }
                    recordBytes = new byte[blockPoints() * recordSize];
                    final var buffer = ByteBuffer.wrap(recordBytes).order(ByteOrder.LITTLE_ENDIAN);
                    for (var i = 0; i < fieldBuffers.length; i++) {
                        fieldBuffers[i] = buffer;
                        fieldBase[i] = header.getFields().get(i).offset();
                        fieldStride[i] = recordSize;
                    }
                }
                case BINARY_COMPRESSED -> setUpCompressed();
                default -> throw new GeometryDataException("Unsupported PCD data");
            }
        }

        /**
         * Computes the size of the binary data.
         *
         * @return size in bytes of the data of all points.
         * @throws GeometryDataException if the size is too large.
         */
        private long expectedBytes() throws GeometryDataException {
            try {
                return Math.multiplyExact(points, (long) header.getRecordSize());
            } catch (final ArithmeticException e) {
                throw new GeometryDataException("PCD data is too large", e);
            }
        }

        /**
         * Decodes {@code binary_compressed} data into a temporary file and opens it.
         *
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if data is corrupted.
         */
        private void setUpCompressed() throws IOException, GeometryDataException {
            final var dataPosition = header.getDataPosition();
            if (fileLength - dataPosition < COMPRESSED_PREFIX_SIZE) {
                throw new GeometryDataException(TRUNCATED_MESSAGE);
            }
            final var compressedSize = fileAccess.readUnsignedInt(EndianType.LITTLE_ENDIAN_TYPE);
            final var uncompressedSize = fileAccess.readUnsignedInt(EndianType.LITTLE_ENDIAN_TYPE);
            if (uncompressedSize != expectedBytes()) {
                throw new GeometryDataException("PCD uncompressed size does not match the points");
            }
            if (compressedSize > fileLength - dataPosition - COMPRESSED_PREFIX_SIZE) {
                throw new GeometryDataException(TRUNCATED_MESSAGE);
            }

            final var folder = temporaryFolder;
            final var path = folder != null
                    ? Files.createTempFile(folder.toPath(), TEMPORARY_PREFIX, TEMPORARY_SUFFIX)
                    : Files.createTempFile(TEMPORARY_PREFIX, TEMPORARY_SUFFIX);
            temporaryFile = path.toFile();
            try (var in = new BufferedInputStream(Files.newInputStream(file.toPath()));
                 var out = new BufferedOutputStream(Files.newOutputStream(temporaryFile.toPath()))) {
                in.skipNBytes(dataPosition + COMPRESSED_PREFIX_SIZE);
                PCDLzf.decode(in, compressedSize, out, uncompressedSize);
            }
            dataAccess = createFileAccess(temporaryFile);

            fieldBytes = new byte[fieldBuffers.length][];
            final var fields = header.getFields();
            for (var i = 0; i < fields.size(); i++) {
                if (isFieldUsed(i)) {
                    fieldBytes[i] = new byte[blockPoints() * fields.get(i).bytes()];
                    fieldBuffers[i] = ByteBuffer.wrap(fieldBytes[i]).order(ByteOrder.LITTLE_ENDIAN);
                    fieldStride[i] = fields.get(i).bytes();
                }
            }
        }

        /**
         * Indicates whether any column of a field is read.
         *
         * @param field index of the field.
         * @return true if the field is read.
         */
        private boolean isFieldUsed(final int field) {
            for (var c = 0; c < header.getFields().get(field).count(); c++) {
                if (columnUsed[fieldFirstColumn[field] + c]) {
                    return true;
                }
            }
            return false;
        }

        /**
         * Gets the number of points decoded from a block of binary data, which is smaller when the records are wide.
         *
         * @return number of points of a block, at least 1.
         */
        private int blockPoints() {
            return Math.max(1, Math.min(BLOCK_POINTS, BLOCK_BYTES / header.getRecordSize()));
        }

        /**
         * Reads next chunk of data.
         *
         * @return next chunk of data.
         * @throws GeometryDataException if file data is corrupt or cannot be understood.
         * @throws IOException           if an I/O error occurs.
         */
        private DataChunk readNextChunk() throws GeometryDataException, IOException {
            final var widest = Math.max(1, MAX_CHUNK_VALUES / totalValues);
            final var capacity = (int) Math.min(Math.min(getEffectiveMaxVerticesInChunk(), widest),
                    points - pointsRead);
            allocate(capacity);

            while (count < capacity && pointsRead < points) {
                if (header.getData() == PCDDataKind.ASCII) {
                    readAsciiPoint();
                } else {
                    readBlock((int) Math.min(Math.min(blockPoints(), capacity - count), points - pointsRead));
                }
            }

            final var chunk = buildChunk();
            finished = pointsRead >= points;
            notifyProgress();
            if (finished) {
                release();
                if (listener != null) {
                    listener.onIteratorFinished(this);
                }
            }
            return chunk;
        }

        /**
         * Allocates the arrays of a chunk.
         *
         * @param capacity maximum number of points of the chunk.
         */
        private void allocate(final int capacity) {
            count = 0;
            coords = new float[COMPONENTS_3D * capacity];
            normals = normalColumns != null ? new float[COMPONENTS_3D * capacity] : null;
            colors = colorColumn >= 0 ? new short[colorComponents * capacity] : null;
            attributes = new float[attributeNames.size()][];
            for (var i = 0; i < attributes.length; i++) {
                attributes[i] = new float[attributeComponents.get(i) * capacity];
            }
            for (var i = 0; i < COMPONENTS_3D; i++) {
                bounds[i] = Float.MAX_VALUE;
                bounds[COMPONENTS_3D + i] = -Float.MAX_VALUE;
            }
        }

        /**
         * Reads a line of an ASCII file and stores its point.
         *
         * @throws GeometryDataException if the file ends or the line cannot be read.
         * @throws IOException           if an I/O error occurs.
         */
        private void readAsciiPoint() throws GeometryDataException, IOException {
            final var line = fileAccess.readLine();
            if (line == null) {
                throw new GeometryDataException("PCD data has " + pointsRead + " points, but " + points
                        + " are declared");
            }
            if (line.isBlank()) {
                return;
            }
            parseLine(line);
            pointsRead++;
            store();
        }

        /**
         * Parses the values of a line.
         *
         * @param line line of the file.
         * @throws GeometryDataException if it has fewer values than the fields or a value is not a number.
         */
        private void parseLine(final String line) throws GeometryDataException {
            final var length = line.length();
            final var fields = header.getFields();
            var column = 0;
            var i = 0;
            while (i < length) {
                while (i < length && Character.isWhitespace(line.charAt(i))) {
                    i++;
                }
                if (i >= length) {
                    break;
                }
                final var start = i;
                while (i < length && !Character.isWhitespace(line.charAt(i))) {
                    i++;
                }
                if (column < totalValues && columnUsed[column]) {
                    final var number = parseNumber(line, start, i);
                    row[column] = column == colorColumn
                            ? colorBits(number, fields.get(columnField[column]).type()) : number;
                }
                column++;
            }
            if (column < totalValues) {
                throw new GeometryDataException("PCD point " + (pointsRead + 1) + " has " + column
                        + " values, but " + totalValues + " are expected");
            }
        }

        /**
         * Converts the value of a colour field of an ASCII file to the bits of the colour.
         *
         * @param number value of the token.
         * @param type   type of the field.
         * @return colour as an unsigned 32-bit number.
         */
        private static double colorBits(final double number, final char type) {
            if (type != PCDFormat.TYPE_FLOAT || number >= 1.0) {
                return number;
            }
            return Float.floatToRawIntBits((float) number) & UNSIGNED_INT_MASK;
        }

        /**
         * Reads and stores a block of binary points.
         *
         * @param n number of points of the block.
         * @throws GeometryDataException if data ends before the block.
         * @throws IOException           if an I/O error occurs.
         */
        private void readBlock(final int n) throws GeometryDataException, IOException {
            final var fields = header.getFields();
            if (dataAccess == null) {
                readFully(fileAccess, recordBytes, n * header.getRecordSize());
            } else {
                for (var i = 0; i < fields.size(); i++) {
                    if (fieldBytes[i] != null) {
                        final var bytes = fields.get(i).bytes();
                        dataAccess.seek((long) fields.get(i).offset() * points + pointsRead * bytes);
                        readFully(dataAccess, fieldBytes[i], n * bytes);
                    }
                }
            }
            for (var p = 0; p < n; p++) {
                for (final var column : usedColumns) {
                    final var f = columnField[column];
                    final var field = fields.get(f);
                    final var pos = fieldBase[f] + p * fieldStride[f] + columnComponent[column] * field.size();
                    row[column] = column == colorColumn
                            ? fieldBuffers[f].getInt(pos) & UNSIGNED_INT_MASK
                            : decode(fieldBuffers[f], pos, field.type(), field.size());
                }
                pointsRead++;
                store();
            }
        }

        /**
         * Stores the current point in the chunk, unless its coordinates are not finite.
         */
        private void store() {
            final var x = row[coordinateColumns[0]];
            final var y = row[coordinateColumns[1]];
            final var z = row[coordinateColumns[2]];
            if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) {
                return;
            }
            if (!originResolved) {
                resolveOrigin(x, y, z);
                originResolved = true;
            }
            final var base = COMPONENTS_3D * count;
            coords[base] = (float) (x - originX());
            coords[base + 1] = (float) (y - originY());
            coords[base + 2] = (float) (z - originZ());
            for (var i = 0; i < COMPONENTS_3D; i++) {
                bounds[i] = Math.min(bounds[i], coords[base + i]);
                bounds[COMPONENTS_3D + i] = Math.max(bounds[COMPONENTS_3D + i], coords[base + i]);
            }
            if (normals != null) {
                for (var i = 0; i < COMPONENTS_3D; i++) {
                    normals[base + i] = (float) row[normalColumns[i]];
                }
            }
            if (colors != null) {
                storeColor();
            }
            for (var i = 0; i < attributes.length; i++) {
                final var components = attributeComponents.get(i);
                final var first = attributeColumns.get(i);
                for (var c = 0; c < components; c++) {
                    attributes[i][components * count + c] = (float) row[first + c];
                }
            }
            count++;
        }

        /**
         * Stores the colour of the current point.
         */
        private void storeColor() {
            final var bits = (long) row[colorColumn];
            final var base = colorComponents * count;
            colors[base] = (short) ((bits >> RED_SHIFT) & CHANNEL_MASK);
            colors[base + 1] = (short) ((bits >> GREEN_SHIFT) & CHANNEL_MASK);
            colors[base + 2] = (short) (bits & CHANNEL_MASK);
            if (colorComponents == RGBA_COMPONENTS) {
                colors[base + RGB_COMPONENTS] = (short) ((bits >> ALPHA_SHIFT) & CHANNEL_MASK);
            }
        }

        /**
         * Builds the chunk with the points stored.
         *
         * @return the chunk.
         */
        private DataChunk buildChunk() {
            final var chunk = new DataChunk();
            chunk.setPrimitiveType(PrimitiveType.POINTS);
            chunk.setVerticesCoordinatesData(Arrays.copyOf(coords, COMPONENTS_3D * count));
            if (normals != null) {
                chunk.setNormalsData(Arrays.copyOf(normals, COMPONENTS_3D * count));
            }
            if (colors != null) {
                chunk.setColorData(Arrays.copyOf(colors, colorComponents * count));
                chunk.setColorComponents(colorComponents);
            }
            for (var i = 0; i < attributes.length; i++) {
                final var components = attributeComponents.get(i);
                chunk.addVertexAttribute(new VertexAttribute(attributeNames.get(i), components,
                        Arrays.copyOf(attributes[i], components * count)));
            }
            if (count > 0) {
                chunk.setMinX(bounds[0]);
                chunk.setMinY(bounds[1]);
                chunk.setMinZ(bounds[2]);
                chunk.setMaxX(bounds[COMPONENTS_3D]);
                chunk.setMaxY(bounds[COMPONENTS_3D + 1]);
                chunk.setMaxZ(bounds[COMPONENTS_3D + 2]);
            }
            return chunk;
        }

        /**
         * Notifies the progress of the loading, when it changed enough.
         *
         * @throws IOException if an I/O error occurs.
         */
        private void notifyProgress() throws IOException {
            if (reader.listener == null) {
                return;
            }
            final var progress = finished ? 1.0f : header.getData() == PCDDataKind.ASCII
                    ? (float) fileAccess.getPosition() / fileLength : (float) pointsRead / points;
            if (progress - lastProgress >= PROGRESS_DELTA || finished) {
                lastProgress = progress;
                reader.listener.onReadProgressChange(reader, progress);
            }
        }
    }
}
