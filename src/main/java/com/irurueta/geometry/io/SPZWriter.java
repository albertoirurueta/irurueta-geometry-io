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

import com.irurueta.geometry.io.internal.core.PlanarOutput;
import com.irurueta.geometry.io.internal.splat.GaussianSplats;
import java.io.File;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.zip.GZIPOutputStream;

/**
 * Writer of Niantic SPZ files (compressed Gaussian splats), versions 2 and 3.
 * <p>
 * The splats follow the 3DGS PLY convention of the library (see {@link GaussianSplats}) and are converted to the
 * encodings of SPZ: positions as 24-bit fixed point numbers (12 fractional bits, or fewer when the bounds need it),
 * alpha and colors and log scales as bytes, rotations as the first three components (version 2) or the smallest three
 * (version 3), and harmonics as bytes with 5 bits (degree 1) or 4 bits (higher degrees) of precision, as the
 * reference library does by default. SPZ uses the RUB axes, so the {@code y} and {@code z} of positions, rotations and
 * harmonics change sign when writing. Version 2 holds harmonics up to degree 3.
 * <p>
 * A source without splat attributes (a mesh or any point cloud) is written as opaque round splats (see
 * {@link AbstractSplatWriter}). An incomplete set of {@code f_rest_*} values is written with the highest whole degree
 * that it has, and {@link GeometryFeature#EXTRA_ATTRIBUTES} is reported as lost, as it is when version 2 cannot hold
 * the degree of the source. Files have at most 2^31 - 1 splats. The extensions of SPZ are not written, and version 4
 * (ZSTD) is not supported.
 * <p>
 * The arrays of SPZ are stored one after another (all the positions, then all the alphas...), so each one is kept in
 * a temporary file while the points are written (see {@link PlanarOutput}) and then they are compressed with gzip
 * in blocks, without keeping them in memory.
 */
public class SPZWriter extends AbstractSplatWriter {

    /**
     * Default version of the file.
     */
    public static final SPZVersion DEFAULT_VERSION = SPZVersion.V3;

    /**
     * Default value of the flag that tells that the splats were trained with antialiasing.
     */
    public static final boolean DEFAULT_ANTIALIASED = false;

    /**
     * Magic number of the header, {@code NGSP} in a little endian file.
     */
    private static final int MAGIC = 0x5053474e;

    /**
     * Size in bytes of the header.
     */
    private static final int HEADER_SIZE = 16;

    /**
     * Flag of the header for antialiased splats.
     */
    private static final int FLAG_ANTIALIASED = 1;

    /**
     * Name of the array of positions.
     */
    private static final String POSITIONS = "positions";

    /**
     * Name of the array of alphas.
     */
    private static final String ALPHAS = "alphas";

    /**
     * Name of the array of colors.
     */
    private static final String COLORS = "colors";

    /**
     * Name of the array of scales.
     */
    private static final String SCALES = "scales";

    /**
     * Name of the array of rotations.
     */
    private static final String ROTATIONS = "rotations";

    /**
     * Name of the array of harmonics.
     */
    private static final String HARMONICS = "harmonics";

    /**
     * Names of the arrays in the order of the file.
     */
    private static final String[] ARRAYS = {POSITIONS, ALPHAS, COLORS, SCALES, ROTATIONS, HARMONICS};

    /**
     * Number of values of a position, a color or a scale.
     */
    private static final int XYZ = 3;

    /**
     * Number of components of a quaternion.
     */
    private static final int QUATERNION = 4;

    /**
     * Bytes of a fixed point coordinate.
     */
    private static final int FIXED_BYTES = 3;

    /**
     * Mask of a byte.
     */
    private static final int BYTE_MASK = 0xFF;

    /**
     * Number of bits of a byte.
     */
    private static final int BYTE_BITS = 8;

    /**
     * Number of harmonics of each channel of degree 1.
     */
    private static final int DEGREE_1_COEFFICIENTS = 3;

    /**
     * Size of the blocks of the compressed stream.
     */
    private static final int BLOCK_SIZE = 64 * 1024;

    /**
     * Version of the file.
     */
    private SPZVersion version = DEFAULT_VERSION;

    /**
     * Indicates whether the antialiased flag is set.
     */
    private boolean antialiased = DEFAULT_ANTIALIASED;

    /**
     * Arrays of the file being written, or null when no file is being written.
     */
    private PlanarOutput planar;

    /**
     * View of the splats of the chunks being written.
     */
    private Splat splat;

    /**
     * Number of fractional bits of the positions of the file being written.
     */
    private int fractionalBits;

    /**
     * Degree of the harmonics that the source has, 0 to 4.
     */
    private int sourceDegree;

    /**
     * Degree of the harmonics that are written.
     */
    private int degree;

    /**
     * Constructor to write into a file.
     *
     * @param loader loader to load a 3D file.
     * @param file   file where the splats are written.
     */
    public SPZWriter(final GeometryLoader loader, final File file) {
        super(loader, file);
    }

    /**
     * Constructor to write into a file.
     *
     * @param loader   loader to load a 3D file.
     * @param file     file where the splats are written.
     * @param listener listener to be notified of progress changes or when writing starts or finishes.
     */
    public SPZWriter(final GeometryLoader loader, final File file, final GeometryWriterListener listener) {
        super(loader, file, listener);
    }

    /**
     * Constructor to write into a stream, which is flushed but not closed.
     *
     * @param loader loader to load a 3D file.
     * @param stream stream where the splats are written.
     */
    public SPZWriter(final GeometryLoader loader, final OutputStream stream) {
        super(loader, stream);
    }

    /**
     * Constructor to write into a stream, which is flushed but not closed.
     *
     * @param loader   loader to load a 3D file.
     * @param stream   stream where the splats are written.
     * @param listener listener to be notified of progress changes or when writing starts or finishes.
     */
    public SPZWriter(final GeometryLoader loader, final OutputStream stream, final GeometryWriterListener listener) {
        super(loader, stream, listener);
    }

    /**
     * Gets the version of the file that is written.
     *
     * @return version, {@link #DEFAULT_VERSION} by default.
     */
    public SPZVersion getVersion() {
        return version;
    }

    /**
     * Sets the version of the file that is written.
     *
     * @param version version.
     * @throws LockedException          if this writer is locked because it is processing a file.
     * @throws IllegalArgumentException if the version is null.
     */
    public void setVersion(final SPZVersion version) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        if (version == null) {
            throw new IllegalArgumentException("version is required");
        }
        this.version = version;
    }

    /**
     * Indicates whether the flag that tells that the splats were trained with antialiasing is written.
     *
     * @return true if the flag is set, {@link #DEFAULT_ANTIALIASED} by default.
     */
    public boolean isAntialiased() {
        return antialiased;
    }

    /**
     * Sets whether the flag that tells that the splats were trained with antialiasing is written.
     *
     * @param antialiased true to set the flag.
     * @throws LockedException if this writer is locked because it is processing a file.
     */
    public void setAntialiased(final boolean antialiased) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        this.antialiased = antialiased;
    }

    /**
     * Loads the splats and writes them. The temporary files of the arrays are deleted when writing ends, also after a
     * failure.
     *
     * @throws GeometryDataException if loading fails, there are more than 2^31 - 1 splats, writing fails or a lost
     *                               feature is found and this writer is strict.
     * @throws IOException           if an I/O error occurs, or the output file is the file read by the loader.
     * @throws NotReadyException     if a loader or an output has not been provided.
     * @throws LockedException       if this writer is locked processing a file.
     */
    @Override
    public void write() throws GeometryDataException, IOException, NotReadyException, LockedException {
        try {
            super.write();
        } finally {
            release();
        }
    }

    /**
     * Writes nothing: the arrays are written when all the splats are known, in
     * {@link #writeEnd(OutputStream, Summary)}. It checks the number of splats and prepares the arrays.
     *
     * @param out     output.
     * @param summary totals found while staging the points.
     * @throws GeometryDataException if there are more than 2^31 - 1 splats, or a strict writer loses harmonics.
     * @throws IOException           if the temporary files cannot be created.
     */
    @Override
    protected void writeHeader(final OutputStream out, final Summary summary)
            throws GeometryDataException, IOException {
        if (summary.getPointCount() > Integer.MAX_VALUE) {
            throw new GeometryDataException("SPZ holds at most " + Integer.MAX_VALUE + " splats, but there are "
                    + summary.getPointCount());
        }
        release();
        splat = new Splat(summary, getDefaultScale());
        fractionalBits = GaussianSplats.fractionalBitsFor(largestMagnitude(summary));
        sourceDegree = sourceDegreeOf(summary);
        degree = Math.min(sourceDegree, version.getMaxDegree());
        final var present = presentHarmonics(summary);
        if (present > GaussianSplats.harmonicsOf(degree)) {
            reportLost(GeometryFeature.EXTRA_ATTRIBUTES);
        }
        planar = new PlanarOutput();
    }

    /**
     * Encodes the splats of a chunk into the arrays.
     *
     * @param out     output.
     * @param summary totals found while staging the points.
     * @param chunk   chunk with all the data that the summary announces.
     * @throws IOException if the temporary files cannot be written.
     */
    @Override
    protected void writePoints(final OutputStream out, final Summary summary, final DataChunk chunk)
            throws IOException {
        splat.bind(chunk);
        final var count = splat.getCount();
        final var origin = summary.getOrigin();

        planar.stream(POSITIONS).write(encodePositions(count, origin));
        planar.stream(ALPHAS).write(encodeAlphas(count));
        planar.stream(COLORS).write(encodeColors(count));
        planar.stream(SCALES).write(encodeScales(count));
        planar.stream(ROTATIONS).write(encodeRotations(count));
        if (degree > 0) {
            planar.stream(HARMONICS).write(encodeHarmonics(count, chunk));
        }
    }

    /**
     * Writes the header and the arrays, compressed as a gzip stream.
     *
     * @param out     output.
     * @param summary totals found while staging the points.
     * @throws IOException if reading the temporary files or writing fails.
     */
    @Override
    protected void writeEnd(final OutputStream out, final Summary summary) throws IOException {
        try (var gzip = new GZIPOutputStream(new OpenOutputStream(out), BLOCK_SIZE)) {
            gzip.write(header(summary));
            for (final var name : ARRAYS) {
                planar.copyTo(name, gzip);
            }
        }
        out.flush();
        release();
    }

    /**
     * Versions of the SPZ format that can be written.
     */
    public enum SPZVersion {

        /**
         * Version 2: rotations are the first three components of the quaternion, and harmonics go up to degree 3.
         */
        V2(2, 3),

        /**
         * Version 3: rotations are the smallest three components of the quaternion.
         */
        V3(3, GaussianSplats.MAX_DEGREE);

        /**
         * Number of the version, as stored in the header.
         */
        private final int number;

        /**
         * Highest degree of the harmonics that the version holds.
         */
        private final int maxDegree;

        /**
         * Constructor.
         *
         * @param number    number of the version.
         * @param maxDegree highest degree of the harmonics.
         */
        SPZVersion(final int number, final int maxDegree) {
            this.number = number;
            this.maxDegree = maxDegree;
        }

        /**
         * Gets the number of the version, as stored in the header.
         *
         * @return number of the version.
         */
        public int getNumber() {
            return number;
        }

        /**
         * Gets the highest degree of the harmonics that the version holds.
         *
         * @return highest degree.
         */
        public int getMaxDegree() {
            return maxDegree;
        }
    }

    /**
     * Gets the largest magnitude of any coordinate, with the origin added.
     *
     * @param summary totals of the points.
     * @return largest magnitude.
     */
    private static double largestMagnitude(final Summary summary) {
        return Math.max(Math.max(Math.max(Math.abs(summary.getMinX()), Math.abs(summary.getMaxX())),
                        Math.max(Math.abs(summary.getMinY()), Math.abs(summary.getMaxY()))),
                Math.max(Math.abs(summary.getMinZ()), Math.abs(summary.getMaxZ())));
    }

    /**
     * Counts the {@code f_rest} attributes that are consecutive from the first one and have 1 component.
     *
     * @param summary totals of the points.
     * @return number of consecutive attributes.
     */
    private static int consecutiveHarmonics(final Summary summary) {
        final var attributes = summary.getAttributes();
        var count = 0;
        while (count < GaussianSplats.harmonicsOf(GaussianSplats.MAX_DEGREE)
                && Integer.valueOf(1).equals(attributes.get(GaussianSplats.restName(count)))) {
            count++;
        }
        return count;
    }

    /**
     * Counts the {@code f_rest} attributes, with any number of components, that the summary has.
     *
     * @param summary totals of the points.
     * @return number of attributes.
     */
    private static int presentHarmonics(final Summary summary) {
        var count = 0;
        for (var i = 0; i < GaussianSplats.harmonicsOf(GaussianSplats.MAX_DEGREE); i++) {
            if (summary.getAttributes().containsKey(GaussianSplats.restName(i))) {
                count++;
            }
        }
        return count;
    }

    /**
     * Gets the highest whole degree of the harmonics that the source has.
     *
     * @param summary totals of the points.
     * @return degree, 0 to 4.
     */
    private static int sourceDegreeOf(final Summary summary) {
        final var count = consecutiveHarmonics(summary);
        var result = 0;
        while (result < GaussianSplats.MAX_DEGREE && GaussianSplats.harmonicsOf(result + 1) <= count) {
            result++;
        }
        return result;
    }

    /**
     * Releases the temporary files, if any.
     */
    private void release() {
        if (planar != null) {
            try {
                planar.close();
            } catch (final IOException ignored) {
                // the files are temporary and writing has already finished or failed
            }
            planar = null;
        }
        splat = null;
    }

    /**
     * Creates the header of the file.
     *
     * @param summary totals of the points.
     * @return the 16 bytes of the header.
     */
    private byte[] header(final Summary summary) {
        final var buffer = ByteBuffer.allocate(HEADER_SIZE).order(ByteOrder.LITTLE_ENDIAN);
        buffer.putInt(MAGIC);
        buffer.putInt(version.getNumber());
        buffer.putInt((int) summary.getPointCount());
        buffer.put((byte) degree);
        buffer.put((byte) fractionalBits);
        buffer.put((byte) (antialiased ? FLAG_ANTIALIASED : 0));
        buffer.put((byte) 0);
        return buffer.array();
    }

    /**
     * Encodes the positions of the splats of the chunk, changing from RDF to RUB.
     *
     * @param count  number of splats.
     * @param origin origin that is added back to the coordinates.
     * @return 9 bytes for each splat.
     */
    private byte[] encodePositions(final int count, final double[] origin) {
        final var result = new byte[count * XYZ * FIXED_BYTES];
        var index = 0;
        for (var i = 0; i < count; i++) {
            for (var axis = 0; axis < XYZ; axis++) {
                final var sign = axis == 0 ? 1.0 : -1.0;
                final var value = (float) (sign * ((double) splat.getPosition(i, axis) + origin[axis]));
                final var bits = GaussianSplats.floatToFixed(value, fractionalBits);
                for (var b = 0; b < FIXED_BYTES; b++) {
                    result[index++] = (byte) ((bits >>> (b * BYTE_BITS)) & BYTE_MASK);
                }
            }
        }
        return result;
    }

    /**
     * Encodes the alphas of the splats of the chunk.
     *
     * @param count number of splats.
     * @return 1 byte for each splat.
     */
    private byte[] encodeAlphas(final int count) {
        final var result = new byte[count];
        for (var i = 0; i < count; i++) {
            result[i] = (byte) GaussianSplats.logitToAlpha(splat.getOpacity(i));
        }
        return result;
    }

    /**
     * Encodes the colors of the splats of the chunk.
     *
     * @param count number of splats.
     * @return 3 bytes for each splat.
     */
    private byte[] encodeColors(final int count) {
        final var result = new byte[count * XYZ];
        for (var i = 0; i < count; i++) {
            for (var channel = 0; channel < XYZ; channel++) {
                result[i * XYZ + channel] = (byte) GaussianSplats.dcToSpzColor(splat.getDc(i, channel));
            }
        }
        return result;
    }

    /**
     * Encodes the scales of the splats of the chunk.
     *
     * @param count number of splats.
     * @return 3 bytes for each splat.
     */
    private byte[] encodeScales(final int count) {
        final var result = new byte[count * XYZ];
        for (var i = 0; i < count; i++) {
            for (var axis = 0; axis < XYZ; axis++) {
                result[i * XYZ + axis] = (byte) GaussianSplats.logToSpzScale(splat.getScale(i, axis));
            }
        }
        return result;
    }

    /**
     * Encodes the rotations of the splats of the chunk, changing from RDF to RUB.
     *
     * @param count number of splats.
     * @return 4 bytes for each splat in version 3 and 3 in version 2.
     */
    private byte[] encodeRotations(final int count) {
        final var smallest = version == SPZVersion.V3;
        final var size = smallest ? QUATERNION : XYZ;
        final var result = new byte[count * size];
        final var q = new float[QUATERNION];
        final var first = new int[XYZ];
        for (var i = 0; i < count; i++) {
            for (var c = 0; c < QUATERNION; c++) {
                q[c] = splat.getRotation(i, c);
            }
            GaussianSplats.flipQuaternionAxes(q);
            if (smallest) {
                final var packed = GaussianSplats.encodeSmallestThree(q);
                for (var b = 0; b < QUATERNION; b++) {
                    result[i * size + b] = (byte) ((packed >>> (b * BYTE_BITS)) & BYTE_MASK);
                }
            } else {
                GaussianSplats.encodeFirstThree(q, first);
                for (var b = 0; b < XYZ; b++) {
                    result[i * size + b] = (byte) first[b];
                }
            }
        }
        return result;
    }

    /**
     * Encodes the harmonics of the splats of the chunk, changing from RDF to RUB. The coefficient is the outer
     * index and the color channel the inner one.
     *
     * @param count number of splats.
     * @param chunk chunk that has the {@code f_rest} attributes.
     * @return bytes of the harmonics of each splat.
     */
    private byte[] encodeHarmonics(final int count, final DataChunk chunk) {
        final var sourcePerChannel = (sourceDegree + 1) * (sourceDegree + 1) - 1;
        final var perChannel = (degree + 1) * (degree + 1) - 1;
        final var values = new float[XYZ * sourcePerChannel][];
        for (var i = 0; i < values.length; i++) {
            values[i] = chunk.getVertexAttribute(GaussianSplats.restName(i)).getValues();
        }
        final var size = perChannel * XYZ;
        final var result = new byte[count * size];
        for (var i = 0; i < count; i++) {
            for (var j = 0; j < perChannel; j++) {
                final var bits = GaussianSplats.harmonicBits(j < DEGREE_1_COEFFICIENTS ? 1 : 2);
                for (var channel = 0; channel < XYZ; channel++) {
                    final var value = values[channel * sourcePerChannel + j][i] * GaussianSplats.harmonicSign(j);
                    result[i * size + j * XYZ + channel] = (byte) (GaussianSplats.valueToHarmonic(value, bits)
                            & BYTE_MASK);
                }
            }
        }
        return result;
    }

    /**
     * Output that flushes but does not close the stream that it wraps, so that the compressed stream can be closed
     * (which releases its compressor) while the output of the writer stays open.
     */
    private static final class OpenOutputStream extends FilterOutputStream {

        /**
         * Constructor.
         *
         * @param out stream that is wrapped.
         */
        OpenOutputStream(final OutputStream out) {
            super(out);
        }

        /**
         * Writes bytes directly, without the byte by byte copy of the parent class.
         *
         * @param b      bytes.
         * @param offset first byte.
         * @param length number of bytes.
         * @throws IOException if writing fails.
         */
        @Override
        public void write(final byte[] b, final int offset, final int length) throws IOException {
            out.write(b, offset, length);
        }

        /**
         * Flushes the wrapped stream but does not close it.
         *
         * @throws IOException if flushing fails.
         */
        @Override
        public void close() throws IOException {
            flush();
        }
    }
}
