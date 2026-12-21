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
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.util.Arrays;

/**
 * Loads Gaussian splats stored in Niantic SPZ files, versions 1 to 3 (gzip-compressed, read with
 * {@code java.util.zip}). Version 4 (ZSTD) is not supported and gives a {@link LoaderException}.
 * <p>
 * The file is decompressed to a temporary file, which is deleted when the loading ends, fails, is abandoned or this
 * loader is closed, so memory does not grow with the number of splats. Each chunk of points has the positions, an
 * 8-bit RGB colour (the stored colour) and the splat values with the convention of 3DGS PLY files, one attribute of
 * one component each, in the axes of a 3DGS PLY (RDF: right, down, front; SPZ stores RUB): {@code f_dc_0..2},
 * {@code f_rest_*} (all of red, then green, then blue), {@code opacity} (logit), {@code scale_0..2} (natural
 * logarithm) and {@code rot_0..3} (w, x, y, z). Extensions of the file are skipped.
 */
public class SPZLoader extends GeometryLoader {

    /**
     * Beginning of the messages about versions.
     */
    private static final String VERSION_TEXT = "SPZ version ";

    /**
     * Number of axes.
     */
    private static final int AXES = 3;

    /**
     * Size of the header, in bytes.
     */
    private static final int HEADER_SIZE = 16;

    /**
     * Number of points of a block read at once.
     */
    private static final int BLOCK_POINTS = 8192;

    /**
     * Magic number of the files, as a little endian integer ({@code NGSP}).
     */
    private static final int MAGIC = 0x5053474E;

    /**
     * Minimum version supported.
     */
    private static final int MIN_VERSION = 1;

    /**
     * Version in which rotations are stored with the smallest three components.
     */
    private static final int SMALLEST_THREE_VERSION = 3;

    /**
     * First version that uses ZSTD.
     */
    private static final int ZSTD_VERSION = 4;

    /**
     * Flag of antialiased splats.
     */
    private static final int ANTIALIASED_FLAG = 1;

    /**
     * Flag of extensions.
     */
    private static final int EXTENSIONS_FLAG = 2;

    /**
     * Mask of a byte.
     */
    private static final int BYTE_MASK = 0xFF;

    /**
     * Mask of 16 bits.
     */
    private static final int SHORT_MASK = 0xFFFF;

    /**
     * Mask of 32 bits.
     */
    private static final long INT_MASK = 0xFFFFFFFFL;

    /**
     * Bytes of a half float.
     */
    private static final int HALF_BYTES = 2;

    /**
     * Bytes of a 24-bit coordinate.
     */
    private static final int FIXED_BYTES = 3;

    /**
     * Progress that is reached once the file has been decompressed.
     */
    private static final float DECOMPRESSED_PROGRESS = 0.5f;

    /**
     * Rotation of the file format in the order w, x, y, z.
     */
    private static final int ROTATION_COMPONENTS = GaussianSplats.QUATERNION_COMPONENTS;

    /**
     * Number of arrays of a file.
     */
    private static final int ARRAYS = 6;

    /**
     * Index of the positions.
     */
    private static final int POSITIONS = 0;

    /**
     * Index of the alphas.
     */
    private static final int ALPHAS = 1;

    /**
     * Index of the colours.
     */
    private static final int COLORS = 2;

    /**
     * Index of the scales.
     */
    private static final int SCALES = 3;

    /**
     * Index of the rotations.
     */
    private static final int ROTATIONS = 4;

    /**
     * Index of the harmonics.
     */
    private static final int HARMONICS = 5;

    /**
     * Attributes before the harmonics: opacity, scale (3) and rotation (4), plus the colour (3).
     */
    private static final int ROTATIONS_END_BASE = 11;

    /**
     * Decompressed file of the loading in progress, or null.
     */
    private File decompressed;

    /**
     * File with the arrays of the loading in progress, or null.
     */
    private RandomAccessFile data;

    /**
     * Indicates whether the splats of the last file are antialiased.
     */
    private boolean antialiased;

    /**
     * Degree of the harmonics of the last file.
     */
    private int harmonicsDegree;

    /**
     * Constructor.
     */
    public SPZLoader() {
        super();
    }

    /**
     * Constructor.
     *
     * @param maxVerticesInChunk maximum number of vertices allowed in a chunk.
     * @throws IllegalArgumentException if provided value is lower than {@link #MIN_MAX_VERTICES_IN_CHUNK}.
     */
    public SPZLoader(final int maxVerticesInChunk) {
        super();
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
    }

    /**
     * Constructor.
     *
     * @param f file to be loaded.
     * @throws IOException if the file cannot be opened.
     */
    public SPZLoader(final File f) throws IOException {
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
    public SPZLoader(final File f, final int maxVerticesInChunk) throws IOException {
        super(f);
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
    }

    /**
     * Constructor.
     *
     * @param listener listener to be notified of loading events.
     */
    public SPZLoader(final GeometryLoaderListener listener) {
        super(listener);
    }

    /**
     * Constructor.
     *
     * @param listener           listener to be notified of loading events.
     * @param maxVerticesInChunk maximum number of vertices allowed in a chunk.
     * @throws IllegalArgumentException if provided value is lower than {@link #MIN_MAX_VERTICES_IN_CHUNK}.
     */
    public SPZLoader(final GeometryLoaderListener listener, final int maxVerticesInChunk) {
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
    public SPZLoader(final File f, final GeometryLoaderListener listener) throws IOException {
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
    public SPZLoader(final File f, final GeometryLoaderListener listener, final int maxVerticesInChunk)
            throws IOException {
        super(f, listener);
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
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
     * @return {@link GeometryFormat#SPZ}.
     */
    @Override
    public GeometryFormat getGeometryFormat() {
        return GeometryFormat.SPZ;
    }

    /**
     * Indicates whether the file is gzip-compressed and starts with the SPZ magic number.
     *
     * @return true if the file can be loaded by this loader.
     * @throws LockedException if this loader is locked.
     * @throws IOException     if no file has been set or an I/O error occurs.
     */
    @Override
    public boolean isValidFile() throws LockedException, IOException {
        checkCanValidateFile();
        final var head = GzipFiles.readHead(file, HEADER_SIZE);
        return head.length >= HEADER_SIZE && ByteBuffer.wrap(head).order(ByteOrder.LITTLE_ENDIAN).getInt() == MAGIC;
    }

    /**
     * Indicates whether the splats of the last loaded file are antialiased.
     *
     * @return true if the antialiased flag of the header is set; false before loading.
     */
    public boolean isAntialiased() {
        return antialiased;
    }

    /**
     * Gets the degree of the spherical harmonics of the last loaded file.
     *
     * @return degree, from 0 to 4; 0 before loading.
     */
    public int getHarmonicsDegree() {
        return harmonicsDegree;
    }

    /**
     * Starts loading the file.
     *
     * @return iterator that returns the chunks of the file.
     * @throws LockedException   if this loader is locked.
     * @throws NotReadyException if no file has been set.
     * @throws IOException       if an I/O error occurs.
     * @throws LoaderException   if the file is not a valid SPZ file, it is version 4 or it is truncated.
     */
    @Override
    public GeometryLoaderIterator load() throws LockedException, NotReadyException, IOException, LoaderException {
        prepareLoading();

        final var iterator = loadReleasingLockOnFailure(this::startLoading);
        iterator.setListener(createRestartingIteratorListener());
        if (!iterator.hasNext()) {
            // a file without splats never calls next
            createRestartingIteratorListener().onIteratorFinished(iterator);
        }
        return iterator;
    }

    /**
     * Closes the file provided to this loader and deletes the temporary file, if any.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Override
    public void close() throws IOException {
        releaseResources();
        super.close();
    }

    /**
     * Indicates whether some leading bytes, decompressed, start with the SPZ magic number.
     *
     * @param head leading bytes of the decompressed content.
     * @return true if the first 4 bytes are the magic number.
     */
    static boolean isSpzMagic(final byte[] head) {
        return head != null && head.length >= Integer.BYTES
                && ByteBuffer.wrap(head).order(ByteOrder.LITTLE_ENDIAN).getInt() == MAGIC;
    }

    /**
     * Abandons the loading process, if any, deleting the temporary file.
     */
    @Override
    void abandonLoading() {
        releaseResources();
        super.abandonLoading();
    }

    /**
     * Decompresses the file, checks the header and creates the iterator.
     *
     * @return iterator over the chunks.
     * @throws IOException     if an I/O error occurs.
     * @throws LoaderException if the file is not valid.
     */
    private SPZLoaderIterator startLoading() throws IOException, LoaderException {
        releaseResources();
        antialiased = false;
        harmonicsDegree = 0;
        try {
            checkNotZstd();
            decompressed = GzipFiles.decompress(file, Long.MAX_VALUE);
            data = new RandomAccessFile(decompressed, "r");
            if (listener != null) {
                listener.onLoadProgressChange(this, DECOMPRESSED_PROGRESS);
            }
            return new SPZLoaderIterator();
        } catch (final IOException | LoaderException | RuntimeException e) {
            releaseResources();
            throw e;
        }
    }

    /**
     * Rejects a file that starts with the magic number without compression, which is version 4.
     *
     * @throws IOException     if an I/O error occurs.
     * @throws LoaderException if the file is not compressed and starts with the magic number.
     */
    private void checkNotZstd() throws IOException, LoaderException {
        reader.seek(0);
        final var magic = new byte[Integer.BYTES];
        var done = 0;
        while (done < magic.length) {
            final var n = reader.read(magic, done, magic.length - done);
            if (n <= 0) {
                break;
            }
            done += n;
        }
        reader.seek(0);
        if (done == magic.length && ByteBuffer.wrap(magic).order(ByteOrder.LITTLE_ENDIAN).getInt() == MAGIC) {
            throw new LoaderException(VERSION_TEXT + ZSTD_VERSION + " is not supported: it uses ZSTD");
        }
    }

    /**
     * Deletes the temporary file and closes it.
     */
    private void releaseResources() {
        if (data != null) {
            try {
                data.close();
            } catch (final IOException ignored) {
                // best effort: nothing else can be done
            }
            data = null;
        }
        if (decompressed != null) {
            try {
                Files.deleteIfExists(decompressed.toPath());
            } catch (final IOException ignored) {
                // best effort: the file is a temporary one
            }
            decompressed = null;
        }
    }

    /**
     * Iterator that reads the splats in chunks.
     */
    private final class SPZLoaderIterator implements GeometryLoaderIterator {

        /**
         * Version of the file.
         */
        private final int version;

        /**
         * Number of splats.
         */
        private final long count;

        /**
         * Degree of the harmonics.
         */
        private final int degree;

        /**
         * Number of harmonics values of a splat.
         */
        private final int harmonics;

        /**
         * Fractional bits of the positions.
         */
        private final int fractionalBits;

        /**
         * Position in the file of each array: positions, alphas, colours, scales, rotations and harmonics.
         */
        private final long[] arrayStart = new long[ARRAYS];

        /**
         * Bytes of each element of the arrays, in the same order.
         */
        private final int[] elementBytes = new int[ARRAYS];

        /**
         * Splats not yet returned.
         */
        private long remaining;

        /**
         * Splats returned.
         */
        private long returned;

        /**
         * Listener notified when this iterator finishes.
         */
        private GeometryLoaderIteratorListener listener;

        /**
         * Constructor. Reads and checks the header.
         *
         * @throws IOException     if an I/O error occurs.
         * @throws LoaderException if the header is not valid or the file is too short.
         */
        SPZLoaderIterator() throws IOException, LoaderException {
            final var length = data.length();
            if (length < HEADER_SIZE) {
                throw new LoaderException("Truncated SPZ header");
            }
            final var header = new byte[HEADER_SIZE];
            data.seek(0);
            data.readFully(header);
            final var buffer = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN);
            if (buffer.getInt() != MAGIC) {
                throw new LoaderException("Not an SPZ file: invalid magic number");
            }
            version = buffer.getInt();
            if (version >= ZSTD_VERSION) {
                throw new LoaderException(VERSION_TEXT + version + " is not supported");
            }
            if (version < MIN_VERSION) {
                throw new LoaderException("Unknown SPZ version " + version);
            }
            count = buffer.getInt() & INT_MASK;
            degree = buffer.get() & BYTE_MASK;
            if (degree > GaussianSplats.MAX_DEGREE) {
                throw new LoaderException("Unsupported degree of the harmonics: " + degree);
            }
            fractionalBits = buffer.get() & BYTE_MASK;
            final var flags = buffer.get() & BYTE_MASK;
            harmonics = GaussianSplats.harmonicsOf(degree);

            elementBytes[POSITIONS] = AXES * (version == 1 ? HALF_BYTES : FIXED_BYTES);
            elementBytes[ALPHAS] = 1;
            elementBytes[COLORS] = AXES;
            elementBytes[SCALES] = AXES;
            elementBytes[ROTATIONS] = version == SMALLEST_THREE_VERSION ? Integer.BYTES : AXES;
            elementBytes[HARMONICS] = harmonics;
            var position = (long) HEADER_SIZE;
            for (var i = 0; i < ARRAYS; i++) {
                arrayStart[i] = position;
                position += count * elementBytes[i];
            }
            final var hasExtensions = (flags & EXTENSIONS_FLAG) != 0;
            if (position > length || !hasExtensions && position != length) {
                throw new LoaderException("The number of splats (" + count + ") does not match the size of the file");
            }
            antialiased = (flags & ANTIALIASED_FLAG) != 0;
            harmonicsDegree = degree;
            remaining = count;
        }

        /**
         * Indicates whether more splats can be read.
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
         * @throws NotAvailableException if no more splats are available.
         * @throws LoaderException       if the file is truncated.
         * @throws IOException           if an I/O error occurs.
         */
        @Override
        public DataChunk next() throws NotAvailableException, LoaderException, IOException {
            if (reader == null || hasNext() && data == null) {
                throw new IOException();
            }
            if (!hasNext()) {
                throw new NotAvailableException();
            }
            return readReleasingLockOnFailure(this::readNextChunk);
        }

        /**
         * Sets the listener notified when this iterator finishes.
         *
         * @param listener listener to be set.
         */
        void setListener(final GeometryLoaderIteratorListener listener) {
            this.listener = listener;
        }

        /**
         * Reads the next chunk.
         *
         * @return chunk.
         * @throws IOException     if an I/O error occurs.
         * @throws LoaderException if the file is truncated.
         */
        private DataChunk readNextChunk() throws IOException, LoaderException {
            final var points = (int) Math.min(getEffectiveMaxVerticesInChunk(), remaining);
            final var coords = new float[AXES * points];
            final var colors = new short[AXES * points];
            final var values = new float[ROTATIONS_END_BASE + harmonics][];
            for (var i = 0; i < values.length; i++) {
                values[i] = new float[points];
            }
            final var min = new float[AXES];
            final var max = new float[AXES];
            Arrays.fill(min, Float.MAX_VALUE);
            Arrays.fill(max, -Float.MAX_VALUE);
            final var bounds = new float[][]{min, max};

            final var blocks = new byte[ARRAYS][];
            for (var i = 0; i < ARRAYS; i++) {
                blocks[i] = new byte[Math.min(points, BLOCK_POINTS) * elementBytes[i]];
            }
            var done = 0;
            while (done < points) {
                final var n = Math.min(points - done, BLOCK_POINTS);
                for (var i = 0; i < ARRAYS; i++) {
                    if (elementBytes[i] > 0) {
                        data.seek(arrayStart[i] + (returned + done) * elementBytes[i]);
                        data.readFully(blocks[i], 0, n * elementBytes[i]);
                    }
                }
                decodeBlock(blocks, n, done, coords, colors, values, bounds);
                done += n;
            }
            returned += points;
            remaining -= points;
            if (SPZLoader.this.listener != null) {
                SPZLoader.this.listener.onLoadProgressChange(SPZLoader.this, DECOMPRESSED_PROGRESS
                        + (1.0f - DECOMPRESSED_PROGRESS) * returned / count);
            }

            final var chunk = new DataChunk();
            chunk.setPrimitiveType(PrimitiveType.POINTS);
            chunk.setVerticesCoordinatesData(coords);
            chunk.setMinX(min[0]);
            chunk.setMinY(min[1]);
            chunk.setMinZ(min[2]);
            chunk.setMaxX(max[0]);
            chunk.setMaxY(max[1]);
            chunk.setMaxZ(max[2]);
            chunk.setColorData(colors);
            chunk.setColorComponents(AXES);
            addAttributes(chunk, values);

            if (!hasNext()) {
                releaseResources();
                if (listener != null) {
                    listener.onIteratorFinished(this);
                }
            }
            return chunk;
        }

        /**
         * Adds the attributes in the order of a 3DGS PLY file.
         *
         * @param chunk  chunk.
         * @param values values of each attribute, in the order of {@link #decodeBlock}.
         */
        private void addAttributes(final DataChunk chunk, final float[][] values) {
            for (var i = 0; i < AXES; i++) {
                chunk.addVertexAttribute(new VertexAttribute(GaussianSplats.dcName(i), 1, values[i]));
            }
            for (var i = 0; i < harmonics; i++) {
                chunk.addVertexAttribute(new VertexAttribute(GaussianSplats.restName(i), 1, values[AXES + i]));
            }
            final var base = AXES + harmonics;
            chunk.addVertexAttribute(new VertexAttribute(GaussianSplats.OPACITY, 1, values[base]));
            for (var i = 0; i < AXES; i++) {
                chunk.addVertexAttribute(new VertexAttribute(GaussianSplats.scaleName(i), 1,
                        values[base + 1 + i]));
            }
            for (var i = 0; i < ROTATION_COMPONENTS; i++) {
                chunk.addVertexAttribute(new VertexAttribute(GaussianSplats.rotName(i), 1,
                        values[base + 1 + AXES + i]));
            }
        }

        /**
         * Decodes a block of splats.
         *
         * @param blocks bytes of each array for the block.
         * @param n      number of splats of the block.
         * @param first  index of the first splat of the block in the chunk.
         * @param coords destination of the coordinates.
         * @param colors destination of the colours.
         * @param values destination of the attributes: f_dc, f_rest, opacity, scale and rotation.
         * @param bounds minimum and maximum of each axis, updated.
         */
        private void decodeBlock(final byte[][] blocks, final int n, final int first, final float[] coords,
                                 final short[] colors, final float[][] values, final float[][] bounds) {
            final var min = bounds[0];
            final var max = bounds[1];
            final var pos = ByteBuffer.wrap(blocks[POSITIONS]).order(ByteOrder.LITTLE_ENDIAN);
            final var rot = ByteBuffer.wrap(blocks[ROTATIONS]).order(ByteOrder.LITTLE_ENDIAN);
            final var base = AXES + harmonics;
            final var quaternion = new float[ROTATION_COMPONENTS];
            final var perChannel = harmonics / AXES;
            for (var i = 0; i < n; i++) {
                final var p = first + i;
                for (var axis = 0; axis < AXES; axis++) {
                    var value = position(pos, i, axis);
                    if (axis > 0) {
                        value = -value;
                    }
                    coords[AXES * p + axis] = value;
                    min[axis] = Math.min(min[axis], value);
                    max[axis] = Math.max(max[axis], value);
                }
                values[base][p] = GaussianSplats.alphaToLogit(blocks[ALPHAS][i] & BYTE_MASK);
                for (var c = 0; c < AXES; c++) {
                    final var color = blocks[COLORS][AXES * i + c] & BYTE_MASK;
                    colors[AXES * p + c] = (short) color;
                    values[c][p] = GaussianSplats.spzColorToDc(color);
                    values[base + 1 + c][p] = GaussianSplats.spzScaleToLog(blocks[SCALES][AXES * i + c] & BYTE_MASK);
                }
                decodeRotation(blocks[ROTATIONS], rot, i, quaternion);
                GaussianSplats.flipQuaternionAxes(quaternion);
                for (var c = 0; c < ROTATION_COMPONENTS; c++) {
                    values[base + 1 + AXES + c][p] = quaternion[c];
                }
                for (var h = 0; h < harmonics; h++) {
                    final var ply = GaussianSplats.spzToPlyIndex(h, perChannel);
                    final var raw = blocks[HARMONICS][i * harmonics + h] & BYTE_MASK;
                    values[AXES + ply][p] = GaussianSplats.harmonicToValue(raw)
                            * GaussianSplats.harmonicSign(h / AXES);
                }
            }
        }

        /**
         * Decodes the rotation of a splat, in the axes of the file.
         *
         * @param bytes      bytes of the block.
         * @param buffer     little endian view of the bytes.
         * @param index      index of the splat in the block.
         * @param quaternion destination, in the order w, x, y, z.
         */
        private void decodeRotation(final byte[] bytes, final ByteBuffer buffer, final int index,
                                    final float[] quaternion) {
            if (version == SMALLEST_THREE_VERSION) {
                GaussianSplats.decodeSmallestThree(buffer.getInt(index * Integer.BYTES), quaternion);
            } else {
                final var at = index * AXES;
                GaussianSplats.decodeFirstThree(bytes[at] & BYTE_MASK, bytes[at + 1] & BYTE_MASK,
                        bytes[at + 2] & BYTE_MASK, quaternion);
            }
        }

        /**
         * Decodes a coordinate of the position of a splat, in the axes of the file.
         *
         * @param buffer little endian view of the positions of the block.
         * @param index  index of the splat in the block.
         * @param axis   axis.
         * @return coordinate.
         */
        private float position(final ByteBuffer buffer, final int index, final int axis) {
            if (version == 1) {
                return GaussianSplats.halfToFloat(buffer.getShort((index * AXES + axis) * HALF_BYTES) & SHORT_MASK);
            }
            final var at = (index * AXES + axis) * FIXED_BYTES;
            final var bits = (buffer.get(at) & BYTE_MASK) | (buffer.get(at + 1) & BYTE_MASK) << Byte.SIZE
                    | (buffer.get(at + 2) & BYTE_MASK) << (2 * Byte.SIZE);
            return GaussianSplats.fixedToFloat(bits, fractionalBits);
        }
    }
}
