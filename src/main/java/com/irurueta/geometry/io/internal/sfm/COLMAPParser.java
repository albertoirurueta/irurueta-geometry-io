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
package com.irurueta.geometry.io.internal.sfm;

import com.irurueta.geometry.InhomogeneousPoint3D;
import com.irurueta.geometry.Quaternion;
import com.irurueta.geometry.io.AbstractFileAccess;
import com.irurueta.geometry.io.EndianType;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.SfMCamera;
import com.irurueta.geometry.io.SfMImage;
import com.irurueta.geometry.io.SfMTrack;
import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.IOException;
import java.nio.BufferUnderflowException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Sequential parser of one file of a COLMAP sparse model ({@code cameras}, {@code images} or {@code points3D}), in
 * text or binary form.
 * <p>
 * Records are read one at a time, so memory does not depend on the size of the file. A parser serves one kind of
 * file: use {@link #readCameras()} on a cameras file, {@link #nextImage()} on an images file and
 * {@link #nextPoint(boolean)} on a points file.
 * <p>
 * Text format: lines starting with {@code #} and blank lines between records are ignored. Binary format: little
 * endian, sizes are checked against the length of the file so that a truncated file is a {@link GeometryDataException}.
 * <p>
 * This class is needed because neither {@code irurueta-geometry} nor the JDK read COLMAP models.
 */
public final class COLMAPParser implements Closeable {

    /**
     * Number of components of a quaternion.
     */
    private static final int QUATERNION_COMPONENTS = 4;

    /**
     * Number of values of a pose: a quaternion followed by a translation.
     */
    private static final int POSE_COMPONENTS = 7;

    /**
     * Character that starts a comment in text files.
     */
    private static final char COMMENT = '#';

    /**
     * Number of tokens of the first line of an image in text files, with its name as the last one.
     */
    private static final int IMAGE_TOKENS = 10;

    /**
     * Number of tokens of a point in text files before its track.
     */
    private static final int POINT_HEADER_TOKENS = 8;

    /**
     * Number of tokens of each observation of an image in text files.
     */
    private static final int OBSERVATION_TOKENS = 3;

    /**
     * Number of tokens of each element of a track in text files.
     */
    private static final int TRACK_TOKENS = 2;

    /**
     * Size in bytes of the fixed part of a camera in binary files.
     */
    private static final long CAMERA_FIXED_BYTES = 24;

    /**
     * Size in bytes of the fixed part of an image in binary files, without its name and observations.
     */
    private static final long IMAGE_FIXED_BYTES = 64;

    /**
     * Minimum size in bytes of an image in binary files (an empty name and its terminator).
     */
    private static final long IMAGE_MIN_BYTES = IMAGE_FIXED_BYTES + 1 + Long.BYTES;

    /**
     * Size in bytes of an observation of an image in binary files.
     */
    private static final long OBSERVATION_BYTES = 24;

    /**
     * Minimum size in bytes of a point in binary files.
     */
    private static final long POINT_MIN_BYTES = 51;

    /**
     * Size in bytes of an element of a track in binary files.
     */
    private static final long TRACK_ENTRY_BYTES = 8;

    /**
     * File access to the file.
     */
    private final AbstractFileAccess fileAccess;

    /**
     * True when the file is binary.
     */
    private final boolean binary;

    /**
     * Length of the file in bytes.
     */
    private final long length;

    /**
     * True once the count of records of a binary file has been read.
     */
    private boolean headerRead;

    /**
     * Number of records still to be read from a binary file.
     */
    private long remaining;

    /**
     * Number of observations of the last point read.
     */
    private int lastTrackLength;

    /**
     * Constructor.
     *
     * @param fileAccess file access positioned at the start of the file.
     * @param binary true if the file is binary.
     * @param length length of the file in bytes.
     */
    public COLMAPParser(final AbstractFileAccess fileAccess, final boolean binary, final long length) {
        this.fileAccess = fileAccess;
        this.binary = binary;
        this.length = length;
    }

    /**
     * Closes the file.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Override
    public void close() throws IOException {
        fileAccess.close();
    }

    /**
     * Gets the current position in the file.
     *
     * @return position in bytes.
     * @throws IOException if an I/O error occurs.
     */
    public long getPosition() throws IOException {
        return fileAccess.getPosition();
    }

    /**
     * Gets the number of observations of the last point read by {@link #nextPoint(boolean)}.
     *
     * @return length of the last track.
     */
    public int getLastTrackLength() {
        return lastTrackLength;
    }

    /**
     * Reads all the cameras of a cameras file.
     *
     * @return cameras.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is malformed or truncated, or a camera model is not known.
     */
    public List<SfMCamera> readCameras() throws IOException, GeometryDataException {
        try {
            final var cameras = new ArrayList<SfMCamera>();
            if (binary) {
                final var count = readCount(CAMERA_FIXED_BYTES);
                for (var i = 0L; i < count; i++) {
                    cameras.add(readBinaryCamera());
                }
            } else {
                var line = nextDataLine();
                while (line != null) {
                    cameras.add(parseTextCamera(line));
                    line = nextDataLine();
                }
            }
            return cameras;
        } catch (final BufferUnderflowException | IllegalArgumentException e) {
            throw malformed(e);
        }
    }

    /**
     * Counts the images of an images file. The file access must not have been used.
     *
     * @return number of images.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is malformed or truncated.
     */
    public long countImages() throws IOException, GeometryDataException {
        if (binary) {
            return readCount(IMAGE_MIN_BYTES);
        }
        var count = 0L;
        while (nextDataLine() != null) {
            // the observations of the image are in the next line, which can be empty
            fileAccess.readLine();
            count++;
        }
        return count;
    }

    /**
     * Counts the points of a points file. The file access must not have been used.
     *
     * @return number of points.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is malformed or truncated.
     */
    public long countPoints() throws IOException, GeometryDataException {
        if (binary) {
            return readCount(POINT_MIN_BYTES);
        }
        var count = 0L;
        while (nextDataLine() != null) {
            count++;
        }
        return count;
    }

    /**
     * Reads the next image of an images file.
     *
     * @return next image, or null when there are no more.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is malformed or truncated.
     */
    public SfMImage nextImage() throws IOException, GeometryDataException {
        try {
            if (binary) {
                if (!headerRead) {
                    remaining = readCount(IMAGE_MIN_BYTES);
                }
                return remaining > 0 ? readBinaryImage() : null;
            }
            final var line = nextDataLine();
            return line != null ? parseTextImage(line) : null;
        } catch (final BufferUnderflowException | IllegalArgumentException e) {
            throw malformed(e);
        }
    }

    /**
     * Reads the next point of a points file.
     * <p>
     * When {@code forTrack} is false the point has its coordinates but no observations (the track is skipped, and
     * its length is available through {@link #getLastTrackLength()}). When it is true the point has its
     * observations and also its coordinates, in {@code double} precision.
     *
     * @param forTrack true to keep the observations of the track instead of skipping them.
     * @return next point, or null when there are no more.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is malformed or truncated.
     */
    public SfMTrack nextPoint(final boolean forTrack) throws IOException, GeometryDataException {
        try {
            if (binary) {
                if (!headerRead) {
                    remaining = readCount(POINT_MIN_BYTES);
                }
                return remaining > 0 ? readBinaryPoint(forTrack) : null;
            }
            final var line = nextDataLine();
            return line != null ? parseTextPoint(line, forTrack) : null;
        } catch (final BufferUnderflowException | IllegalArgumentException e) {
            throw malformed(e);
        }
    }

    /**
     * Creates the exception of a malformed record.
     *
     * @param cause cause.
     * @return exception.
     * @throws IOException if the position cannot be obtained.
     */
    private GeometryDataException malformed(final RuntimeException cause) throws IOException {
        return new GeometryDataException("Malformed COLMAP file near position " + fileAccess.getPosition(), cause);
    }

    /**
     * Reads the next line that is neither blank nor a comment.
     *
     * @return trimmed line, or null at the end of the file.
     * @throws IOException if an I/O error occurs.
     */
    private String nextDataLine() throws IOException {
        var line = fileAccess.readLine();
        while (line != null) {
            final var trimmed = line.strip();
            if (!trimmed.isEmpty() && trimmed.charAt(0) != COMMENT) {
                return trimmed;
            }
            line = fileAccess.readLine();
        }
        return null;
    }

    /**
     * Parses a camera line of a text file.
     *
     * @param line line.
     * @return camera.
     * @throws GeometryDataException if the model is not known or the line is malformed.
     */
    private static SfMCamera parseTextCamera(final String line) throws GeometryDataException {
        final var tokens = new Tokens(line);
        final var id = Long.parseLong(tokens.next());
        final var modelName = tokens.next();
        final var width = Integer.parseInt(tokens.next());
        final var height = Integer.parseInt(tokens.next());
        final var params = new double[tokens.remaining()];
        for (var i = 0; i < params.length; i++) {
            params[i] = Double.parseDouble(tokens.next());
        }
        final var model = COLMAPCameraModel.fromName(modelName);
        if (model != null) {
            return model.toCamera(id, width, height, params);
        }
        if (modelName.startsWith(COLMAPCameraModel.UNKNOWN_PREFIX)) {
            final var modelId = Integer.parseInt(modelName.substring(COLMAPCameraModel.UNKNOWN_PREFIX.length()));
            return COLMAPCameraModel.unknownCamera(id, modelId, width, height, params);
        }
        throw new GeometryDataException("Unknown COLMAP camera model " + modelName);
    }

    /**
     * Reads a camera of a binary file.
     *
     * @return camera.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the model is not known, or the file is truncated.
     */
    private SfMCamera readBinaryCamera() throws IOException, GeometryDataException {
        need(CAMERA_FIXED_BYTES);
        final var id = fileAccess.readUnsignedInt(EndianType.LITTLE_ENDIAN_TYPE);
        final var modelId = fileAccess.readInt(EndianType.LITTLE_ENDIAN_TYPE);
        final var width = toInt(fileAccess.readLong(EndianType.LITTLE_ENDIAN_TYPE));
        final var height = toInt(fileAccess.readLong(EndianType.LITTLE_ENDIAN_TYPE));
        final var model = COLMAPCameraModel.fromId(modelId);
        if (model == null) {
            throw new GeometryDataException("Unknown COLMAP camera model id " + modelId);
        }
        need((long) model.getParameterCount() * Double.BYTES);
        final var params = new double[model.getParameterCount()];
        for (var i = 0; i < params.length; i++) {
            params[i] = fileAccess.readDouble(EndianType.LITTLE_ENDIAN_TYPE);
        }
        return model.toCamera(id, width, height, params);
    }

    /**
     * Parses the two lines of an image of a text file.
     *
     * @param line first line of the image.
     * @return image.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the lines are malformed.
     */
    private SfMImage parseTextImage(final String line) throws IOException, GeometryDataException {
        final var tokens = new Tokens(line);
        final var id = Long.parseLong(tokens.next());
        final var pose = new double[POSE_COMPONENTS];
        for (var i = 0; i < pose.length; i++) {
            pose[i] = Double.parseDouble(tokens.next());
        }
        final var cameraId = Long.parseLong(tokens.next());
        final var name = tokens.rest();
        if (tokens.consumed() < IMAGE_TOKENS) {
            throw new GeometryDataException("Malformed COLMAP image line");
        }

        final var observations = fileAccess.readLine();
        final var obsTokens = new Tokens(observations != null ? observations.strip() : "");
        final var remainingTokens = obsTokens.remaining();
        if (remainingTokens % OBSERVATION_TOKENS != 0) {
            throw new GeometryDataException("Malformed COLMAP observations of image " + id);
        }
        final var count = remainingTokens / OBSERVATION_TOKENS;
        final var x = new double[count];
        final var y = new double[count];
        final var pointIds = new long[count];
        for (var i = 0; i < count; i++) {
            x[i] = Double.parseDouble(obsTokens.next());
            y[i] = Double.parseDouble(obsTokens.next());
            pointIds[i] = Long.parseLong(obsTokens.next());
        }
        return buildImage(id, pose, cameraId, name, x, y, pointIds);
    }

    /**
     * Reads an image of a binary file.
     *
     * @return image.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is truncated.
     */
    private SfMImage readBinaryImage() throws IOException, GeometryDataException {
        need(IMAGE_FIXED_BYTES);
        final long id = fileAccess.readUnsignedInt(EndianType.LITTLE_ENDIAN_TYPE);
        final var pose = new double[POSE_COMPONENTS];
        for (var i = 0; i < pose.length; i++) {
            pose[i] = fileAccess.readDouble(EndianType.LITTLE_ENDIAN_TYPE);
        }
        final long cameraId = fileAccess.readUnsignedInt(EndianType.LITTLE_ENDIAN_TYPE);
        final var name = readName();
        need(Long.BYTES);
        final var count = fileAccess.readLong(EndianType.LITTLE_ENDIAN_TYPE);
        if (count < 0 || count > Integer.MAX_VALUE || count > (length - fileAccess.getPosition()) / OBSERVATION_BYTES) {
            throw new GeometryDataException("Truncated COLMAP images file");
        }
        final var x = new double[(int) count];
        final var y = new double[(int) count];
        final var pointIds = new long[(int) count];
        for (var i = 0; i < x.length; i++) {
            x[i] = fileAccess.readDouble(EndianType.LITTLE_ENDIAN_TYPE);
            y[i] = fileAccess.readDouble(EndianType.LITTLE_ENDIAN_TYPE);
            pointIds[i] = fileAccess.readLong(EndianType.LITTLE_ENDIAN_TYPE);
        }
        remaining--;
        return buildImage(id, pose, cameraId, name, x, y, pointIds);
    }

    /**
     * Reads the NUL-terminated name of an image of a binary file.
     *
     * @return name.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is truncated.
     */
    private String readName() throws IOException, GeometryDataException {
        final var bytes = new ByteArrayOutputStream();
        need(1);
        var value = fileAccess.readByte();
        while (value != 0) {
            bytes.write(value);
            need(1);
            value = fileAccess.readByte();
        }
        return bytes.toString(StandardCharsets.UTF_8);
    }

    /**
     * Builds an image from the values of a COLMAP record, converting the pose.
     *
     * @param id       identifier of the image.
     * @param pose     quaternion (w, x, y, z) of the world-to-camera rotation followed by its translation.
     * @param cameraId identifier of the camera.
     * @param name     name of the image.
     * @param x        horizontal coordinates of the observations.
     * @param y        vertical coordinates of the observations.
     * @param pointIds identifiers of the points of the observations.
     * @return image.
     * @throws GeometryDataException if the quaternion is null or not finite.
     */
    private static SfMImage buildImage(final long id, final double[] pose, final long cameraId,
                                       final String name, final double[] x, final double[] y,
                                       final long[] pointIds) throws GeometryDataException {
        final var q = Arrays.copyOfRange(pose, 0, QUATERNION_COMPONENTS);
        final var t = Arrays.copyOfRange(pose, QUATERNION_COMPONENTS, POSE_COMPONENTS);
        var squares = 0.0;
        for (final var component : q) {
            squares += component * component;
        }
        final var norm = Math.sqrt(squares);
        if (!(norm > 0.0) || !Double.isFinite(norm)) {
            throw new GeometryDataException("Invalid quaternion of image " + id);
        }
        final var w = q[0] / norm;
        final var qx = q[1] / norm;
        final var qy = q[2] / norm;
        final var qz = q[QUATERNION_COMPONENTS - 1] / norm;
        // rotation matrix of the unit quaternion
        final var r00 = 1.0 - 2.0 * (qy * qy + qz * qz);
        final var r01 = 2.0 * (qx * qy - qz * w);
        final var r02 = 2.0 * (qx * qz + qy * w);
        final var r10 = 2.0 * (qx * qy + qz * w);
        final var r11 = 1.0 - 2.0 * (qx * qx + qz * qz);
        final var r12 = 2.0 * (qy * qz - qx * w);
        final var r20 = 2.0 * (qx * qz - qy * w);
        final var r21 = 2.0 * (qy * qz + qx * w);
        final var r22 = 1.0 - 2.0 * (qx * qx + qy * qy);
        // camera center C = -R^T t
        final var cx = -(r00 * t[0] + r10 * t[1] + r20 * t[2]);
        final var cy = -(r01 * t[0] + r11 * t[1] + r21 * t[2]);
        final var cz = -(r02 * t[0] + r12 * t[1] + r22 * t[2]);
        return new SfMImage.Builder()
                .id(id)
                .name(name)
                .cameraId(cameraId)
                .pose(new Quaternion(w, qx, qy, qz), new InhomogeneousPoint3D(cx, cy, cz))
                .observations(x, y, pointIds)
                .build();
    }

    /**
     * Parses a point line of a text file.
     *
     * @param line     line.
     * @param forTrack true to keep the track instead of the coordinates.
     * @return point.
     * @throws GeometryDataException if the line is malformed.
     */
    private SfMTrack parseTextPoint(final String line, final boolean forTrack) throws GeometryDataException {
        final var tokens = new Tokens(line);
        final var id = Long.parseLong(tokens.next());
        final var x = Double.parseDouble(tokens.next());
        final var y = Double.parseDouble(tokens.next());
        final var z = Double.parseDouble(tokens.next());
        final var red = Integer.parseInt(tokens.next());
        final var green = Integer.parseInt(tokens.next());
        final var blue = Integer.parseInt(tokens.next());
        final var error = Double.parseDouble(tokens.next());
        final var elements = tokens.remaining();
        if (elements % TRACK_TOKENS != 0 || tokens.consumed() != POINT_HEADER_TOKENS) {
            throw new GeometryDataException("Malformed COLMAP track of point " + id);
        }
        final var count = elements / TRACK_TOKENS;
        lastTrackLength = count;
        final var builder = new SfMTrack.Builder().pointId(id).color(red, green, blue).error(error);
        if (!forTrack) {
            return builder.coordinates(x, y, z).observations(new long[0], null, null, null).build();
        }
        final var imageIds = new long[count];
        final var indices = new int[count];
        for (var i = 0; i < count; i++) {
            imageIds[i] = Long.parseLong(tokens.next());
            indices[i] = Integer.parseInt(tokens.next());
        }
        return builder.coordinates(x, y, z).observations(imageIds, indices, null, null).build();
    }

    /**
     * Reads a point of a binary file.
     *
     * @param forTrack true to keep the track instead of the coordinates.
     * @return point.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is truncated.
     */
    private SfMTrack readBinaryPoint(final boolean forTrack) throws IOException, GeometryDataException {
        need(POINT_MIN_BYTES);
        final var id = fileAccess.readLong(EndianType.LITTLE_ENDIAN_TYPE);
        final var x = fileAccess.readDouble(EndianType.LITTLE_ENDIAN_TYPE);
        final var y = fileAccess.readDouble(EndianType.LITTLE_ENDIAN_TYPE);
        final var z = fileAccess.readDouble(EndianType.LITTLE_ENDIAN_TYPE);
        final int red = fileAccess.readUnsignedByte();
        final int green = fileAccess.readUnsignedByte();
        final int blue = fileAccess.readUnsignedByte();
        final var error = fileAccess.readDouble(EndianType.LITTLE_ENDIAN_TYPE);
        final var count = fileAccess.readLong(EndianType.LITTLE_ENDIAN_TYPE);
        if (count < 0 || count > Integer.MAX_VALUE
                || count > (length - fileAccess.getPosition()) / TRACK_ENTRY_BYTES) {
            throw new GeometryDataException("Truncated COLMAP points file");
        }
        lastTrackLength = (int) count;
        final var builder = new SfMTrack.Builder().pointId(id).color(red, green, blue).error(error);
        remaining--;
        if (!forTrack) {
            fileAccess.seek(fileAccess.getPosition() + count * TRACK_ENTRY_BYTES);
            return builder.coordinates(x, y, z).observations(new long[0], null, null, null).build();
        }
        final var imageIds = new long[lastTrackLength];
        final var indices = new int[lastTrackLength];
        for (var i = 0; i < lastTrackLength; i++) {
            imageIds[i] = fileAccess.readUnsignedInt(EndianType.LITTLE_ENDIAN_TYPE);
            indices[i] = (int) fileAccess.readUnsignedInt(EndianType.LITTLE_ENDIAN_TYPE);
        }
        return builder.coordinates(x, y, z).observations(imageIds, indices, null, null).build();
    }

    /**
     * Reads the count of records of a binary file and checks that the file can hold them.
     *
     * @param minBytes minimum size in bytes of a record.
     * @return number of records.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is truncated or the count is not possible.
     */
    private long readCount(final long minBytes) throws IOException, GeometryDataException {
        need(Long.BYTES);
        final var count = fileAccess.readLong(EndianType.LITTLE_ENDIAN_TYPE);
        if (count < 0 || count > (length - fileAccess.getPosition()) / minBytes) {
            throw new GeometryDataException("Truncated COLMAP file: it cannot hold " + count + " records");
        }
        headerRead = true;
        remaining = count;
        return count;
    }

    /**
     * Checks that the file has at least the given number of bytes left.
     *
     * @param bytes number of bytes.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is truncated.
     */
    private void need(final long bytes) throws IOException, GeometryDataException {
        if (fileAccess.getPosition() + bytes > length) {
            throw new GeometryDataException("Truncated COLMAP file");
        }
    }

    /**
     * Converts a size stored as unsigned 64 bit integer to an int.
     *
     * @param value value read.
     * @return value as int.
     * @throws GeometryDataException if the value does not fit.
     */
    private static int toInt(final long value) throws GeometryDataException {
        if (value < 0 || value > Integer.MAX_VALUE) {
            throw new GeometryDataException("COLMAP image size out of range");
        }
        return (int) value;
    }

    /**
     * Splits a line in tokens separated by white space without copying it.
     */
    private static final class Tokens {

        /**
         * Text to split.
         */
        private final String text;

        /**
         * Position of the next character to examine.
         */
        private int position;

        /**
         * Number of tokens returned.
         */
        private int consumed;

        /**
         * Constructor.
         *
         * @param text text to split.
         */
        private Tokens(final String text) {
            this.text = text;
        }

        /**
         * Gets the number of tokens returned.
         *
         * @return number of tokens.
         */
        private int consumed() {
            return consumed;
        }

        /**
         * Counts the tokens that remain.
         *
         * @return number of tokens.
         */
        private int remaining() {
            var count = 0;
            var inside = false;
            for (var i = position; i < text.length(); i++) {
                if (Character.isWhitespace(text.charAt(i))) {
                    inside = false;
                } else if (!inside) {
                    inside = true;
                    count++;
                }
            }
            return count;
        }

        /**
         * Gets the next token.
         *
         * @return token.
         * @throws GeometryDataException if there are no more tokens.
         */
        private String next() throws GeometryDataException {
            skipWhitespace();
            if (position >= text.length()) {
                throw new GeometryDataException("Unexpected end of line in COLMAP file");
            }
            final var start = position;
            while (position < text.length() && !Character.isWhitespace(text.charAt(position))) {
                position++;
            }
            consumed++;
            return text.substring(start, position);
        }

        /**
         * Gets the rest of the line, which can hold white space, as the last token.
         *
         * @return rest of the line, trimmed, or an empty string when there is none.
         */
        private String rest() {
            skipWhitespace();
            final var result = text.substring(position).stripTrailing();
            position = text.length();
            if (!result.isEmpty()) {
                consumed++;
            }
            return result;
        }

        /**
         * Skips white space.
         */
        private void skipWhitespace() {
            while (position < text.length() && Character.isWhitespace(text.charAt(position))) {
                position++;
            }
        }
    }
}
