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

import com.irurueta.geometry.io.internal.splat.GaussianSplats;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;

/**
 * Reads Gaussian splats from {@code .splat} files (the format of antimatter15/splat): raw records of 32 bytes in
 * little endian, without header or magic number.
 * <p>
 * A record is: 3 {@code float} (position), 3 {@code float} (linear scale), 4 bytes (red, green, blue and alpha) and 4
 * bytes of rotation (the quaternion as w, x, y, z, each one as {@code q * 128 + 128}). The length of a file must be a
 * multiple of 32, otherwise reading fails with a {@link GeometryDataException}.
 * <p>
 * Every chunk has {@link PrimitiveType#POINTS}, no indices, 8-bit RGB colours (for ordinary point cloud viewers) and
 * the splat values in the convention of the 3DGS PLY, each one as a vertex attribute of 1 component: {@code f_dc_0..2}
 * ({@code (c / 255 - 0.5) / C0}), {@code opacity} (logit of alpha; the bytes 0 and 255 are read as 0.25/255 and
 * 254.75/255 because their logit is infinite), {@code scale_0..2} (natural logarithm of the scale) and
 * {@code rot_0..3} (normalised quaternion as w, x, y, z). The format has no harmonics, so there are no {@code f_rest}
 * attributes. Positions are returned as stored, in the axes of the 3DGS PLY (right, down, front), and no origin is
 * subtracted because the positions are already single precision.
 * <p>
 * Records are read in blocks, so the memory used does not depend on the number of splats.
 */
public class SPLATReader extends GeometryReader {

    /**
     * Number of bytes of each splat.
     */
    public static final int RECORD_BYTES = 32;

    /**
     * Number of splats at the beginning of a file that {@link #isValidFile()} inspects.
     */
    public static final int VALIDATED_SPLATS = 16;

    /**
     * Fraction of the file that has to be read to notify a progress change.
     */
    public static final float PROGRESS_DELTA = 0.01f;

    /**
     * Approximate size in bytes of a block of records.
     */
    private static final int BLOCK_BYTES = 1048576;

    /**
     * Number of coordinates, scales and colour components of a splat.
     */
    private static final int AXES = 3;

    /**
     * Number of components of a rotation.
     */
    private static final int QUATERNION = 4;

    /**
     * Offset of the scales inside a record.
     */
    private static final int SCALE_OFFSET = 12;

    /**
     * Offset of the colour inside a record.
     */
    private static final int COLOR_OFFSET = 24;

    /**
     * Offset of the rotation inside a record.
     */
    private static final int ROTATION_OFFSET = 28;

    /**
     * Mask of an unsigned byte.
     */
    private static final int BYTE_MASK = 0xFF;

    /**
     * Default constructor.
     */
    public SPLATReader() {
        super();
    }

    /**
     * Constructor.
     *
     * @param maxVerticesInChunk maximum number of splats in each chunk.
     */
    public SPLATReader(final int maxVerticesInChunk) {
        super();
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
    }

    /**
     * Constructor.
     *
     * @param f file to be read.
     * @throws IOException raised if provided file does not exist or an I/O exception occurs.
     */
    public SPLATReader(final File f) throws IOException {
        super(f);
    }

    /**
     * Constructor.
     *
     * @param f                  file to be read.
     * @param maxVerticesInChunk maximum number of splats in each chunk.
     * @throws IOException raised if provided file does not exist or an I/O exception occurs.
     */
    public SPLATReader(final File f, final int maxVerticesInChunk) throws IOException {
        super(f);
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
    }

    /**
     * Constructor.
     *
     * @param listener listener to notify start, end and progress events.
     */
    public SPLATReader(final GeometryReaderListener listener) {
        super(listener);
    }

    /**
     * Constructor.
     *
     * @param f        file to be read.
     * @param listener listener to notify start, end and progress events.
     * @throws IOException raised if provided file does not exist or an I/O exception occurs.
     */
    public SPLATReader(final File f, final GeometryReaderListener listener) throws IOException {
        super(f, listener);
    }

    /**
     * Constructor.
     *
     * @param f                  file to be read.
     * @param listener           listener to notify start, end and progress events.
     * @param maxVerticesInChunk maximum number of splats in each chunk.
     * @throws IOException raised if provided file does not exist or an I/O exception occurs.
     */
    public SPLATReader(final File f, final GeometryReaderListener listener, final int maxVerticesInChunk)
            throws IOException {
        super(f, listener);
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
    }

    /**
     * Indicates whether a file has been set.
     *
     * @return true if ready to read.
     */
    @Override
    public boolean isReady() {
        return hasFile();
    }

    /**
     * Gets the format of this reader.
     *
     * @return {@link GeometryFormat#SPLAT}.
     */
    @Override
    public GeometryFormat getGeometryFormat() {
        return GeometryFormat.SPLAT;
    }

    /**
     * Checks that the file looks like a {@code .splat} file: its length is a multiple of 32 and the first records
     * have finite positions and finite positive scales. The format has no magic number, so this cannot be certain.
     *
     * @return true if the file may be a {@code .splat} file.
     * @throws LockedException raised if this instance is locked.
     * @throws IOException     if no file has been set or an I/O error occurs.
     */
    @Override
    public boolean isValidFile() throws LockedException, IOException {
        checkCanValidateFile();
        try {
            final var length = file.length();
            if (length == 0 || length % RECORD_BYTES != 0) {
                return false;
            }
            final var count = (int) Math.min(VALIDATED_SPLATS, length / RECORD_BYTES);
            final var bytes = new byte[count * RECORD_BYTES];
            fileAccess.seek(0);
            var done = 0;
            while (done < bytes.length) {
                final var n = fileAccess.read(bytes, done, bytes.length - done);
                if (n <= 0) {
                    return false;
                }
                done += n;
            }
            final var buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
            for (var i = 0; i < count; i++) {
                if (!isValidRecord(buffer, i * RECORD_BYTES)) {
                    return false;
                }
            }
            return true;
        } finally {
            fileAccess.seek(0);
        }
    }

    /**
     * Starts reading the file.
     *
     * @return iterator of chunks of splats.
     * @throws LockedException       raised if this instance is locked.
     * @throws NotReadyException     raised if no file has been set.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the length of the file is not a multiple of 32.
     */
    @Override
    public DataChunkIterator read() throws LockedException, NotReadyException, IOException, GeometryDataException {
        prepareReading();

        final var iterator = readReleasingLockOnFailure(() -> new SPLATReaderIterator());
        iterator.setListener(createRestartingIteratorListener());
        if (!iterator.hasNext()) {
            // a file without splats never calls next
            createRestartingIteratorListener().onIteratorFinished(iterator);
        }
        return iterator;
    }

    /**
     * Checks a record: finite position, finite and positive scales.
     *
     * @param buffer buffer of the records.
     * @param at     offset of the record.
     * @return true if the record is plausible.
     */
    private static boolean isValidRecord(final ByteBuffer buffer, final int at) {
        for (var axis = 0; axis < AXES; axis++) {
            final var position = buffer.getFloat(at + axis * Float.BYTES);
            final var scale = buffer.getFloat(at + SCALE_OFFSET + axis * Float.BYTES);
            if (!Float.isFinite(position) || !Float.isFinite(scale) || !(scale > 0.0f)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Iterator of chunks of splats.
     */
    private final class SPLATReaderIterator implements DataChunkIterator {

        /**
         * Length of the file in bytes.
         */
        private final long fileLength;

        /**
         * Number of records in a block.
         */
        private final int blockRecords;

        /**
         * Bytes of a block.
         */
        private final byte[] block;

        /**
         * Little endian view of the block.
         */
        private final ByteBuffer buffer;

        /**
         * Splats not yet returned.
         */
        private long remaining;

        /**
         * Splats read so far.
         */
        private long read;

        /**
         * Position of the last progress notification.
         */
        private long previousPosition;

        /**
         * Listener of the iterator.
         */
        private DataChunkIteratorListener listener;

        /**
         * Constructor.
         *
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the length is not a multiple of 32.
         */
        SPLATReaderIterator() throws IOException, GeometryDataException {
            fileLength = file.length();
            if (fileLength % RECORD_BYTES != 0) {
                throw new GeometryDataException("Length of a .splat file must be a multiple of " + RECORD_BYTES
                        + " but is " + fileLength);
            }
            remaining = fileLength / RECORD_BYTES;
            blockRecords = BLOCK_BYTES / RECORD_BYTES;
            block = new byte[BLOCK_BYTES];
            buffer = ByteBuffer.wrap(block).order(ByteOrder.LITTLE_ENDIAN);
            fileAccess.seek(0);
        }

        // CPD-OFF: iterates the chunks as LASReaderIterator does; only the layout of the records differs.
        /**
         * Indicates whether there are more splats.
         *
         * @return true if another chunk is available.
         */
        @Override
        public boolean hasNext() {
            return remaining > 0;
        }

        /**
         * Reads the next chunk.
         *
         * @return chunk of splats.
         * @throws NotAvailableException if there are no more chunks.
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
         * Sets the listener of the iterator.
         *
         * @param listener listener.
         */
        void setListener(final DataChunkIteratorListener listener) {
            this.listener = listener;
        }

        // CPD-ON

        /**
         * Reads a chunk.
         *
         * @return chunk.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the file is truncated.
         */
        private DataChunk readNextChunk() throws IOException, GeometryDataException {
            final var points = (int) Math.min(getEffectiveMaxVerticesInChunk(), remaining);
            final var coords = new float[AXES * points];
            final var colors = new short[AXES * points];
            final var dc = new float[AXES][points];
            final var opacity = new float[points];
            final var scale = new float[AXES][points];
            final var rotation = new float[QUATERNION][points];
            final var min = new float[AXES];
            final var max = new float[AXES];
            Arrays.fill(min, Float.MAX_VALUE);
            Arrays.fill(max, -Float.MAX_VALUE);
            final var q = new float[QUATERNION];

            final var progressStep = Math.max((long) (PROGRESS_DELTA * fileLength), 1);
            var done = 0;
            while (done < points) {
                final var count = Math.min(points - done, blockRecords);
                readBlock(count);
                for (var i = 0; i < count; i++) {
                    final var at = i * RECORD_BYTES;
                    final var index = done + i;
                    for (var axis = 0; axis < AXES; axis++) {
                        final var value = buffer.getFloat(at + axis * Float.BYTES);
                        coords[index * AXES + axis] = value;
                        min[axis] = Math.min(min[axis], value);
                        max[axis] = Math.max(max[axis], value);
                        scale[axis][index] = GaussianSplats.scaleToLog(
                                buffer.getFloat(at + SCALE_OFFSET + axis * Float.BYTES));
                        final var color = block[at + COLOR_OFFSET + axis] & BYTE_MASK;
                        colors[index * AXES + axis] = (short) color;
                        dc[axis][index] = GaussianSplats.splatColorToDc(color);
                    }
                    opacity[index] = GaussianSplats.alphaToLogit(block[at + COLOR_OFFSET + AXES] & BYTE_MASK);
                    for (var c = 0; c < QUATERNION; c++) {
                        q[c] = GaussianSplats.splatRotationToComponent(block[at + ROTATION_OFFSET + c] & BYTE_MASK);
                    }
                    GaussianSplats.normalize(q);
                    for (var c = 0; c < QUATERNION; c++) {
                        rotation[c][index] = q[c];
                    }
                }
                done += count;
                read += count;

                final var position = read * RECORD_BYTES;
                if (SPLATReader.this.listener != null && position - previousPosition >= progressStep) {
                    previousPosition = position;
                    SPLATReader.this.listener.onReadProgressChange(SPLATReader.this, (float) position / fileLength);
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
            chunk.setColorData(colors);
            chunk.setColorComponents(AXES);
            for (var axis = 0; axis < AXES; axis++) {
                chunk.addVertexAttribute(new VertexAttribute(GaussianSplats.dcName(axis), 1, dc[axis]));
            }
            chunk.addVertexAttribute(new VertexAttribute(GaussianSplats.OPACITY, 1, opacity));
            for (var axis = 0; axis < AXES; axis++) {
                chunk.addVertexAttribute(new VertexAttribute(GaussianSplats.scaleName(axis), 1, scale[axis]));
            }
            for (var c = 0; c < QUATERNION; c++) {
                chunk.addVertexAttribute(new VertexAttribute(GaussianSplats.rotName(c), 1, rotation[c]));
            }

            if (!hasNext() && listener != null) {
                listener.onIteratorFinished(this);
            }
            return chunk;
        }

        /**
         * Reads whole records into the block.
         *
         * @param count number of records.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the file is truncated.
         */
        private void readBlock(final int count) throws IOException, GeometryDataException {
            final var length = count * RECORD_BYTES;
            var done = 0;
            while (done < length) {
                final var n = fileAccess.read(block, done, length - done);
                if (n <= 0) {
                    throw new GeometryDataException("Truncated .splat records");
                }
                done += n;
            }
        }
    }
}
