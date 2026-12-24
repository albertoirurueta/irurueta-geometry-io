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

import com.irurueta.algebra.Matrix;
import com.irurueta.algebra.WrongSizeException;
import com.irurueta.geometry.InhomogeneousPoint3D;
import com.irurueta.geometry.InvalidRotationMatrixException;
import com.irurueta.geometry.MatrixRotation3D;
import com.irurueta.geometry.PinholeCameraIntrinsicParameters;
import com.irurueta.geometry.Quaternion;
import com.irurueta.geometry.distortion.BrownConradyDistortion;
import com.irurueta.geometry.distortion.Distortion;
import com.irurueta.geometry.distortion.KannalaBrandtDistortion;
import com.irurueta.geometry.distortion.RadialDistortion;
import com.irurueta.geometry.io.internal.json.JsonParser;
import com.irurueta.geometry.io.internal.sfm.SfMFormat;
import java.io.Closeable;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Reads the Meshroom / AliceVision structure-from-motion files ({@code cameras.sfm}, {@code sfm.json} and other
 * {@code .sfm} or {@code .json} files of the same layout), built on {@link JsonParser}.
 * <p>
 * The document is a JSON object with the members {@code version}, {@code views}, {@code intrinsics}, {@code poses}
 * and {@code structure}, in any order (and others that are ignored). Numbers are often written as JSON strings
 * by AliceVision, and both forms are accepted. A first pass over the top-level object, which also validates the
 * whole document, stores the {@code long} position of each of the four arrays; cameras, images and points are then
 * read from those positions with their own file access, so memory does not depend on the number of landmarks nor of
 * observations. Only the poses are kept in a map while images are read (one small entry per image).
 * <p>
 * Mapping to the API:
 * <ul>
 * <li>Cameras come from {@code intrinsics} (the camera id is {@code intrinsicId}; the size from {@code width} and
 * {@code height}). The focal length is {@code pxFocalLength} (pixels; a scalar or {@code [fx, fy]}) when present,
 * otherwise {@code focalLength} (millimetres) times {@code width / sensorWidth}; {@code fy} is {@code fx} divided
 * by {@code pixelRatio} (1 if absent) when only one focal length is given. The principal point
 * ({@code principalPoint}, in pixels) is an offset from the center of the image when {@code version} is 1.2 or
 * later or absent, and an absolute position before that (a value of more than a quarter of the image is always
 * taken as an absolute position); without it, it is the center of the image. Types
 * {@code pinhole} (no distortion), {@code radial1} ({@link RadialDistortion} with {@code k1}), {@code radial3}
 * ({@link BrownConradyDistortion} with {@code k1, k2, k3} and no tangential terms, because {@link RadialDistortion}
 * only has two terms), {@code brown} ({@link BrownConradyDistortion}; AliceVision orders its parameters
 * {@code k1, k2, k3, t1, t2}) and {@code fisheye4} ({@link KannalaBrandtDistortion}) are representable when a focal
 * length is known. Any other type ({@code equidistant}, {@code equidistant_r3}, {@code 3deanamorphic4}...) keeps
 * its name and is not representable. The raw parameters of every camera are the {@code distortionParams}.</li>
 * <li>Images come from {@code views} (the image id is {@code viewId}, the name is {@code path} as stored)
 * joined with {@code poses} by {@code poseId} (the {@code viewId} when the view has no {@code poseId}). Views whose
 * pose is not in {@code poses} are left out. The pose of AliceVision is a world-to-camera rotation
 * (stored column-major, 9 values) and the camera center, with the camera looking along +z and y down, as the
 * API.</li>
 * <li>Points come from {@code structure}: {@code landmarkId}, {@code color}, {@code X} and the observations
 * ({@code observationId}, the id of the view, {@code featureId} and {@code x}). Pixels are used as stored.</li>
 * </ul>
 * <p>
 * {@link #read()} returns the sparse points as points chunks with colours and the attribute
 * {@link #TRACK_LENGTH_ATTRIBUTE} (Meshroom stores no reprojection error). {@link #tracks()} returns the same
 * landmarks with their observations. A file without {@code structure} (such as {@code cameras.sfm}) has no points.
 * Meshroom stores observations per landmark, so {@link #images()} returns images without observations
 * ({@link #hasImageObservations()} is false). A far origin is subtracted from the coordinates of {@link #read()}.
 * A malformed document is a {@link GeometryDataException} with the byte position of the error.
 * <p>
 * This class is needed because neither {@code irurueta-geometry} nor the JDK read these files.
 */
public class MeshroomReader extends SfMReader {

    /**
     * Progress that must be made between notifications to the listener.
     */
    public static final float PROGRESS_DELTA = 0.01f;

    /**
     * Name of the member with the version of the document.
     */
    static final String KEY_VERSION = "version";

    /**
     * Name of the camera of an intrinsic without type.
     */
    static final String UNKNOWN_TYPE = "unknown";

    /**
     * Name of the member with the identifier of a pose.
     */
    private static final String KEY_POSE_ID = "poseId";

    /**
     * Name of the member with the rotation of a pose.
     */
    private static final String KEY_ROTATION = "rotation";

    /**
     * Name of the member with the center of a pose.
     */
    private static final String KEY_CENTER = "center";

    /**
     * Name of the member with the identifier of an intrinsic.
     */
    private static final String KEY_INTRINSIC_ID = "intrinsicId";

    /**
     * Name of the member with the principal point of an intrinsic.
     */
    private static final String KEY_PRINCIPAL_POINT = "principalPoint";

    /**
     * An offset of the principal point larger than the size of the image divided by this value is not taken as an
     * offset.
     */
    private static final double MAX_OFFSET_DIVISOR = 4.0;

    /**
     * Name of the member with the position of a landmark.
     */
    private static final String KEY_POSITION = "X";

    /**
     * Name of the member with the colour of a landmark.
     */
    private static final String KEY_COLOR = "color";

    /**
     * Name of the member with the pixel coordinates of an observation.
     */
    private static final String KEY_PIXEL = "x";

    /**
     * Number of coordinates and colour components of a point.
     */
    private static final int AXES = 3;

    /**
     * Maximum number of values of an array of numbers.
     */
    private static final int MAX_VALUES = 4096;

    /**
     * Maximum value of a colour component.
     */
    private static final int MAX_COLOR = 255;

    /**
     * Largest error of the rows of a rotation matrix that is accepted.
     */
    private static final double ROTATION_THRESHOLD = 1e-3;

    /**
     * Number of terms of the radial distortion {@code radial1}.
     */
    private static final int RADIAL1_TERMS = 1;

    /**
     * Number of terms of the radial distortion {@code radial3}.
     */
    private static final int RADIAL3_TERMS = 3;

    /**
     * Number of terms of the distortion {@code brown}.
     */
    private static final int BROWN_TERMS = 5;

    /**
     * Number of terms of the distortion {@code fisheye4}.
     */
    private static final int FISHEYE4_TERMS = 4;

    /**
     * Index of the vertical principal point offset or second value of a pair.
     */
    private static final int SECOND = 1;

    /**
     * Number of values of a pair.
     */
    private static final int PAIR = 2;

    /**
     * Index of the first tangential term in the parameters of the distortion {@code brown}.
     */
    private static final int BROWN_T1 = 3;

    /**
     * Index of the second tangential term in the parameters of the distortion {@code brown}.
     */
    private static final int BROWN_T2 = 4;

    /**
     * First version whose principal point is an offset from the center of the image: major.
     */
    private static final int OFFSET_MAJOR = 1;

    /**
     * First version whose principal point is an offset from the center of the image: minor.
     */
    private static final int OFFSET_MINOR = 2;

    /**
     * Number of bytes of the head of the file inspected to validate it.
     */
    private static final long VALIDATION_LIMIT = 1_048_576L;

    /**
     * Number of points between checks of the progress.
     */
    private static final int PROGRESS_CHECK_POINTS = 8192;

    /**
     * Layout of the document, null until scanned.
     */
    private Layout layout;

    /**
     * Number of images, negative until counted.
     */
    private long imageCount = -1L;

    /**
     * Number of points, negative until counted.
     */
    private long pointCount = -1L;

    /**
     * Default constructor.
     */
    public MeshroomReader() {
        super();
    }

    /**
     * Constructor.
     *
     * @param maxVerticesInChunk maximum number of points in each chunk.
     * @throws IllegalArgumentException if the value is less than {@link #MIN_MAX_VERTICES_IN_CHUNK}.
     */
    public MeshroomReader(final int maxVerticesInChunk) {
        super();
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
    }

    /**
     * Constructor.
     *
     * @param f file to be read.
     * @throws IOException raised if the file does not exist or an I/O exception occurs.
     */
    public MeshroomReader(final File f) throws IOException {
        super(f);
    }

    /**
     * Constructor.
     *
     * @param f                  file to be read.
     * @param maxVerticesInChunk maximum number of points in each chunk.
     * @throws IOException              raised if the file does not exist or an I/O exception occurs.
     * @throws IllegalArgumentException if the value is less than {@link #MIN_MAX_VERTICES_IN_CHUNK}.
     */
    public MeshroomReader(final File f, final int maxVerticesInChunk) throws IOException {
        super(f);
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
    }

    /**
     * Constructor.
     *
     * @param listener listener to notify start, end and progress events.
     */
    public MeshroomReader(final GeometryReaderListener listener) {
        super(listener);
    }

    /**
     * Constructor.
     *
     * @param listener           listener to notify start, end and progress events.
     * @param maxVerticesInChunk maximum number of points in each chunk.
     * @throws IllegalArgumentException if the value is less than {@link #MIN_MAX_VERTICES_IN_CHUNK}.
     */
    public MeshroomReader(final GeometryReaderListener listener, final int maxVerticesInChunk) {
        super(listener);
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
    }

    /**
     * Constructor.
     *
     * @param f        file to be read.
     * @param listener listener to notify start, end and progress events.
     * @throws IOException raised if the file does not exist or an I/O exception occurs.
     */
    public MeshroomReader(final File f, final GeometryReaderListener listener) throws IOException {
        super(f, listener);
    }

    /**
     * Constructor.
     *
     * @param f                  file to be read.
     * @param listener           listener to notify start, end and progress events.
     * @param maxVerticesInChunk maximum number of points in each chunk.
     * @throws IOException              raised if the file does not exist or an I/O exception occurs.
     * @throws IllegalArgumentException if the value is less than {@link #MIN_MAX_VERTICES_IN_CHUNK}.
     */
    public MeshroomReader(final File f, final GeometryReaderListener listener, final int maxVerticesInChunk)
            throws IOException {
        super(f, listener);
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
    }

    /**
     * Sets the file to be read and discards what was read from the previous one.
     *
     * @param f file to be read.
     * @throws LockedException raised if this instance is locked.
     * @throws IOException     raised if the file does not exist or an I/O exception occurs.
     */
    @Override
    public synchronized void setFile(final File f) throws LockedException, IOException {
        super.setFile(f);
        layout = null;
        imageCount = -1L;
        pointCount = -1L;
    }

    /**
     * Indicates whether this instance has a file to read.
     *
     * @return true if a file has been set.
     */
    @Override
    public boolean isReady() {
        return hasFile();
    }

    /**
     * Gets the format of the files read by this reader.
     *
     * @return {@link GeometryFormat#MESHROOM}.
     */
    @Override
    public GeometryFormat getGeometryFormat() {
        return GeometryFormat.MESHROOM;
    }

    /**
     * Checks that the file is a JSON object with an array member named {@code views}, {@code intrinsics},
     * {@code poses} or {@code structure}, found within the first mebibyte of the document. The rest of the document
     * is not validated until it is read.
     *
     * @return true if the file looks like a Meshroom SfM file.
     * @throws LockedException raised if this instance is locked.
     * @throws IOException     raised if no file has been set.
     */
    @Override
    public boolean isValidFile() throws LockedException, IOException {
        checkCanValidateFile();
        try (var session = new Session()) {
            final var parser = session.parser;
            parser.beginObject();
            while (parser.hasNext() && parser.getPosition() < VALIDATION_LIMIT) {
                final var name = parser.nextName();
                if (isArrayKey(name)) {
                    return parser.peek() == JsonParser.Token.BEGIN_ARRAY;
                }
                parser.skipValue();
            }
            return false;
        } catch (final IOException | GeometryDataException e) {
            return false;
        }
    }

    /**
     * Gets the number of images, which are the views that have a pose.
     *
     * @return number of images.
     * @throws LockedException       raised if this instance is locked.
     * @throws NotReadyException     raised if no file has been set.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is malformed.
     */
    @Override
    public synchronized long getImageCount()
            throws LockedException, NotReadyException, IOException, GeometryDataException {
        checkIdle();
        if (imageCount < 0) {
            final var found = layout();
            var count = 0L;
            try (var session = new Session()) {
                final var source = new ImageSource(session.parser, readPoses(found), found.views());
                while (source.next() != null) {
                    count++;
                }
            }
            imageCount = count;
        }
        return imageCount;
    }

    /**
     * Gets the number of sparse points, which are the landmarks of {@code structure}.
     *
     * @return number of points.
     * @throws LockedException       raised if this instance is locked.
     * @throws NotReadyException     raised if no file has been set.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is malformed.
     */
    @Override
    public synchronized long getPointCount()
            throws LockedException, NotReadyException, IOException, GeometryDataException {
        checkIdle();
        if (pointCount < 0) {
            final var found = layout();
            var count = 0L;
            if (found.structure() >= 0) {
                try (var session = new Session()) {
                    session.openArray(found.structure());
                    while (session.parser.hasNext()) {
                        session.parser.skipValue();
                        count++;
                    }
                }
            }
            pointCount = count;
        }
        return pointCount;
    }

    /**
     * Indicates that images have no observations, because Meshroom stores them per landmark.
     *
     * @return false.
     */
    @Override
    public boolean hasImageObservations() {
        return false;
    }

    /**
     * Indicates that the format has tracks. A file without {@code structure} returns none.
     *
     * @return true.
     */
    @Override
    public boolean hasTracks() {
        return true;
    }

    /**
     * Starts reading the sparse points.
     *
     * @return iterator over chunks of points, with colours and the attribute {@link #TRACK_LENGTH_ATTRIBUTE}.
     * @throws LockedException       raised if this instance is locked.
     * @throws NotReadyException     raised if no file has been set.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is malformed.
     */
    @Override
    public DataChunkIterator read() throws LockedException, NotReadyException, IOException, GeometryDataException {
        prepareReading();

        final var iterator = readReleasingLockOnFailure(MeshroomReaderIterator::new);
        final var restarting = createRestartingIteratorListener();
        iterator.setListener(restarting);
        if (!iterator.hasNext()) {
            // a document without landmarks never calls next
            iterator.release();
            restarting.onIteratorFinished(iterator);
        }
        return iterator;
    }

    /**
     * Reads the cameras from {@code intrinsics}.
     *
     * @return cameras.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is malformed.
     */
    @Override
    protected List<SfMCamera> readCameras() throws IOException, GeometryDataException {
        final var found = layout();
        final var result = new ArrayList<SfMCamera>();
        if (found.intrinsics() >= 0) {
            try (var session = new Session()) {
                final var parser = session.parser;
                session.openArray(found.intrinsics());
                final var offset = found.isPrincipalPointOffset();
                while (parser.hasNext()) {
                    result.add(Intrinsic.parse(parser).toCamera(offset));
                }
            }
        }
        return result;
    }

    /**
     * Opens an iterator over the images.
     *
     * @return iterator.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is malformed.
     */
    @Override
    protected SfMImageIterator openImages() throws IOException, GeometryDataException {
        final var found = layout();
        final var poses = readPoses(found);
        final var session = new Session();
        try {
            return new ImageIterator(new Lookahead<>(new ImageSource(session.parser, poses, found.views()), session));
        } catch (final IOException | GeometryDataException | RuntimeException e) {
            session.close();
            throw e;
        }
    }

    /**
     * Opens an iterator over the tracks.
     *
     * @return iterator.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is malformed.
     */
    @Override
    protected SfMTrackIterator openTracks() throws IOException, GeometryDataException {
        final var found = layout();
        final var session = new Session();
        try {
            return new TrackIterator(new Lookahead<>(new TrackSource(session.parser, found.structure()), session));
        } catch (final IOException | GeometryDataException | RuntimeException e) {
            session.close();
            throw e;
        }
    }

    /**
     * Indicates whether a name is one of the arrays that identify the format.
     *
     * @param name name of a member.
     * @return true if it is {@code views}, {@code intrinsics}, {@code poses} or {@code structure}.
     */
    private static boolean isArrayKey(final String name) {
        return SfMFormat.KEY_VIEWS.equals(name) || SfMFormat.KEY_INTRINSICS.equals(name)
                || SfMFormat.KEY_POSES.equals(name) || SfMFormat.KEY_STRUCTURE.equals(name);
    }

    /**
     * Creates the error of a document that has an unexpected value.
     *
     * @param parser  parser.
     * @param message description of the error.
     * @return exception that includes the position.
     */
    private static GeometryDataException errorAt(final JsonParser parser, final String message) {
        return new GeometryDataException(message + " at byte position " + parser.getPosition());
    }

    /**
     * Reads a number that can be written as a JSON number or as a string.
     *
     * @param parser parser, positioned at the number.
     * @return the number, which is finite.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the value is not a finite number.
     */
    private static double nextNumber(final JsonParser parser) throws IOException, GeometryDataException {
        final double value;
        switch (parser.peek()) {
            case NUMBER -> value = parser.nextDouble();
            case STRING -> value = parseNumber(parser, parser.nextString().trim());
            default -> throw errorAt(parser, "Expected a number");
        }
        if (!Double.isFinite(value)) {
            throw errorAt(parser, "Expected a finite number");
        }
        return value;
    }

    /**
     * Parses the text of a number.
     *
     * @param parser parser, for the position of errors.
     * @param text   text.
     * @return the number.
     * @throws GeometryDataException if the text is not a number.
     */
    private static double parseNumber(final JsonParser parser, final String text) throws GeometryDataException {
        try {
            return Double.parseDouble(text);
        } catch (final NumberFormatException e) {
            throw errorAt(parser, "Invalid number: " + text);
        }
    }

    /**
     * Reads an integer that can be written as a JSON number or as a string.
     *
     * @param parser parser, positioned at the integer.
     * @return the integer.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the value is not an integer.
     */
    private static long nextInteger(final JsonParser parser) throws IOException, GeometryDataException {
        switch (parser.peek()) {
            case NUMBER -> {
                return parser.nextLong();
            }
            case STRING -> {
                final var text = parser.nextString().trim();
                try {
                    return Long.parseLong(text);
                } catch (final NumberFormatException e) {
                    throw errorAt(parser, "Invalid integer: " + text);
                }
            }
            default -> throw errorAt(parser, "Expected an integer");
        }
    }

    /**
     * Reads an integer that must fit an {@code int}.
     *
     * @param parser parser, positioned at the integer.
     * @return the integer.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the value is not an integer or is out of range.
     */
    private static int nextInt(final JsonParser parser) throws IOException, GeometryDataException {
        final var value = nextInteger(parser);
        if (value < Integer.MIN_VALUE || value > Integer.MAX_VALUE) {
            throw errorAt(parser, "Integer out of range");
        }
        return (int) value;
    }

    /**
     * Reads a number or an array of numbers.
     *
     * @param parser parser, positioned at the value.
     * @return values, one if the value is a number.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if a value is not a number or the array is too long.
     */
    private static double[] nextNumbers(final JsonParser parser) throws IOException, GeometryDataException {
        if (parser.peek() == JsonParser.Token.STRING) {
            // AliceVision writes an empty string where there are no values (e.g. the distortion of a pinhole)
            final var text = parser.nextString().trim();
            if (text.isEmpty()) {
                return new double[0];
            }
            return new double[]{parseNumber(parser, text)};
        }
        if (parser.peek() != JsonParser.Token.BEGIN_ARRAY) {
            return new double[]{nextNumber(parser)};
        }
        parser.beginArray();
        var values = new double[PAIR];
        var count = 0;
        while (parser.hasNext()) {
            if (count == MAX_VALUES) {
                throw errorAt(parser, "Too many values");
            }
            if (count == values.length) {
                values = Arrays.copyOf(values, 2 * count);
            }
            values[count++] = nextNumber(parser);
        }
        parser.endArray();
        return Arrays.copyOf(values, count);
    }

    /**
     * Reads an array of exactly some numbers.
     *
     * @param parser parser, positioned at the array.
     * @param count  expected number of values.
     * @param what   description of the values, for errors.
     * @return the values.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the array has another length.
     */
    private static double[] nextExactNumbers(final JsonParser parser, final int count, final String what)
            throws IOException, GeometryDataException {
        final var values = nextNumbers(parser);
        if (values.length != count) {
            throw errorAt(parser, "Expected " + count + " values in " + what);
        }
        return values;
    }

    /**
     * Converts a colour component to an integer between 0 and 255.
     *
     * @param value component.
     * @return component, clamped.
     */
    private static int toColor(final double value) {
        return (int) Math.max(0L, Math.min(MAX_COLOR, Math.round(value)));
    }

    /**
     * Converts the rotation of AliceVision to a quaternion. The 9 values are the world-to-camera rotation in
     * column-major order (Eigen's), that is, read row by row they form the camera-to-world rotation: its third
     * column is the viewing direction of the camera. Checked with real Meshroom files, whose viewing rays meet at the
     * scene only when read this way.
     *
     * @param parser   parser, for the position of errors.
     * @param rotation 9 values.
     * @return normalised quaternion.
     * @throws GeometryDataException if it is not a rotation.
     */
    private static Quaternion toQuaternion(final JsonParser parser, final double[] rotation)
            throws GeometryDataException {
        try {
            final var matrix = new Matrix(AXES, AXES);
            for (var i = 0; i < AXES; i++) {
                for (var j = 0; j < AXES; j++) {
                    matrix.setElementAt(i, j, rotation[AXES * j + i]);
                }
            }
            final var q = new Quaternion(new MatrixRotation3D(matrix, ROTATION_THRESHOLD));
            q.normalize();
            return q;
        } catch (final InvalidRotationMatrixException | WrongSizeException e) {
            throw new GeometryDataException("Invalid rotation at byte position " + parser.getPosition(), e);
        }
    }

    /**
     * Checks that this instance has a file and is not locked.
     *
     * @throws LockedException   if this instance is locked.
     * @throws NotReadyException if no file has been set.
     */
    private void checkIdle() throws LockedException, NotReadyException {
        if (isLocked()) {
            throw new LockedException();
        }
        if (!isReady()) {
            throw new NotReadyException();
        }
    }

    /**
     * Gets the layout of the document. The first call makes one pass over the top-level object, which validates the
     * document and stores the positions of the arrays and the version.
     *
     * @return layout.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document is malformed.
     */
    private synchronized Layout layout() throws IOException, GeometryDataException {
        if (layout == null) {
            layout = scan();
        }
        return layout;
    }

    /**
     * Makes one pass over the top-level object.
     *
     * @return layout of the document.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document is malformed.
     */
    private Layout scan() throws IOException, GeometryDataException {
        var version = new int[0];
        var views = -1L;
        var intrinsics = -1L;
        var poses = -1L;
        var structure = -1L;
        try (var session = new Session()) {
            final var parser = session.parser;
            parser.beginObject();
            while (parser.hasNext()) {
                final var name = parser.nextName();
                switch (name) {
                    case KEY_VERSION -> version = readVersion(parser);
                    case SfMFormat.KEY_VIEWS -> views = arrayPosition(parser);
                    case SfMFormat.KEY_INTRINSICS -> intrinsics = arrayPosition(parser);
                    case SfMFormat.KEY_POSES -> poses = arrayPosition(parser);
                    case SfMFormat.KEY_STRUCTURE -> structure = arrayPosition(parser);
                    default -> parser.skipValue();
                }
            }
            parser.endObject();
            parser.endDocument();
        }
        return new Layout(version, views, intrinsics, poses, structure);
    }

    /**
     * Gets the position of an array and skips it.
     *
     * @param parser parser, positioned at the value.
     * @return position of the array, or -1 if the value is null.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the value is neither an array nor null.
     */
    private static long arrayPosition(final JsonParser parser) throws IOException, GeometryDataException {
        final var token = parser.peek();
        if (token == JsonParser.Token.NULL) {
            parser.nextNull();
            return -1L;
        }
        if (token != JsonParser.Token.BEGIN_ARRAY) {
            throw errorAt(parser, "Expected an array");
        }
        final var position = parser.getPosition();
        parser.skipValue();
        return position;
    }

    /**
     * Reads the version, which is an array of numbers (as strings or numbers) or a dotted string. A version that
     * cannot be interpreted is left unknown.
     *
     * @param parser parser, positioned at the value.
     * @return major and minor numbers, or an empty array if the version is unknown.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the value is malformed.
     */
    private static int[] readVersion(final JsonParser parser) throws IOException, GeometryDataException {
        final var token = parser.peek();
        if (token == JsonParser.Token.STRING) {
            final var parts = parser.nextString().trim().split("\\.");
            try {
                final var minor = parts.length > 1 ? Integer.parseInt(parts[1].trim()) : 0;
                return new int[]{Integer.parseInt(parts[0].trim()), minor};
            } catch (final NumberFormatException e) {
                return new int[0];
            }
        }
        if (token == JsonParser.Token.BEGIN_ARRAY) {
            final var values = nextNumbers(parser);
            if (values.length >= 1) {
                return new int[]{(int) values[0], values.length > 1 ? (int) values[1] : 0};
            }
            return new int[0];
        }
        parser.skipValue();
        return new int[0];
    }

    /**
     * Reads the poses by pose id, which are kept in memory.
     *
     * @param found layout of the document.
     * @return map of poses.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the poses are malformed.
     */
    private Map<Long, Pose> readPoses(final Layout found) throws IOException, GeometryDataException {
        final var poses = new HashMap<Long, Pose>();
        if (found.poses() >= 0) {
            try (var session = new Session()) {
                final var parser = session.parser;
                session.openArray(found.poses());
                while (parser.hasNext()) {
                    Pose.parse(parser, poses);
                }
            }
        }
        return poses;
    }

    /**
     * Layout of the document: version and positions of the arrays.
     *
     * @param version    major and minor numbers of the version, empty if unknown.
     * @param views      position of the array of views, negative if absent.
     * @param intrinsics position of the array of intrinsics, negative if absent.
     * @param poses      position of the array of poses, negative if absent.
     * @param structure  position of the array of landmarks, negative if absent.
     */
    private record Layout(int[] version, long views, long intrinsics, long poses, long structure) {

        /**
         * Indicates whether the principal point is an offset from the center of the image.
         *
         * @return true if the version is 1.2 or later, or not known.
         */
        private boolean isPrincipalPointOffset() {
            return version.length < PAIR || version[0] > OFFSET_MAJOR
                    || version[0] == OFFSET_MAJOR && version[SECOND] >= OFFSET_MINOR;
        }
    }

    /**
     * Pose of an image: world-to-camera rotation and camera center.
     *
     * @param rotation rotation, looking along +z with y down.
     * @param center   camera center.
     */
    private record Pose(Quaternion rotation, InhomogeneousPoint3D center) {

        /**
         * Reads an element of {@code poses} and adds it to a map when it has a transform.
         *
         * @param parser parser, positioned at the element.
         * @param poses  map where the pose is added.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the element is malformed.
         */
        private static void parse(final JsonParser parser, final Map<Long, Pose> poses)
                throws IOException, GeometryDataException {
            parser.beginObject();
            var id = 0L;
            var hasId = false;
            double[] rotation = null;
            double[] center = null;
            while (parser.hasNext()) {
                final var name = parser.nextName();
                if (KEY_POSE_ID.equals(name)) {
                    id = nextInteger(parser);
                    hasId = true;
                } else if ("pose".equals(name) && parser.peek() == JsonParser.Token.BEGIN_OBJECT) {
                    parser.beginObject();
                    while (parser.hasNext()) {
                        if ("transform".equals(parser.nextName()) && parser.peek() == JsonParser.Token.BEGIN_OBJECT) {
                            parser.beginObject();
                            while (parser.hasNext()) {
                                final var key = parser.nextName();
                                if (KEY_ROTATION.equals(key)) {
                                    rotation = nextExactNumbers(parser, AXES * AXES, KEY_ROTATION);
                                } else if (KEY_CENTER.equals(key)) {
                                    center = nextExactNumbers(parser, AXES, KEY_CENTER);
                                } else {
                                    parser.skipValue();
                                }
                            }
                            parser.endObject();
                        } else {
                            parser.skipValue();
                        }
                    }
                    parser.endObject();
                } else {
                    parser.skipValue();
                }
            }
            parser.endObject();
            if (!hasId) {
                throw errorAt(parser, "Pose without poseId");
            }
            if (rotation != null && center != null) {
                poses.put(id, new Pose(toQuaternion(parser, rotation),
                        new InhomogeneousPoint3D(center[0], center[1], center[PAIR])));
            }
        }
    }

    /**
     * Values of an element of {@code intrinsics}.
     */
    private static final class Intrinsic {

        /**
         * Identifier.
         */
        private long id;

        /**
         * Type of the camera, null if absent.
         */
        private String type;

        /**
         * Width in pixels.
         */
        private int width;

        /**
         * Height in pixels.
         */
        private int height;

        /**
         * Width of the sensor in millimetres, NaN if absent.
         */
        private double sensorWidth = Double.NaN;

        /**
         * Pixel aspect ratio.
         */
        private double pixelRatio = 1.0;

        /**
         * Focal length in pixels, null if absent.
         */
        private double[] pxFocalLength;

        /**
         * Focal length in millimetres, null if absent.
         */
        private double[] focalLength;

        /**
         * Principal point, null if absent.
         */
        private double[] principalPoint;

        /**
         * Parameters of the distortion.
         */
        private double[] distortionParams = new double[0];

        /**
         * Reads an element of {@code intrinsics}.
         *
         * @param parser parser, positioned at the element.
         * @return the values.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the element is malformed.
         */
        private static Intrinsic parse(final JsonParser parser) throws IOException, GeometryDataException {
            final var result = new Intrinsic();
            var hasId = false;
            parser.beginObject();
            while (parser.hasNext()) {
                final var name = parser.nextName();
                switch (name) {
                    case KEY_INTRINSIC_ID -> {
                        result.id = nextInteger(parser);
                        hasId = true;
                    }
                    case "type" -> result.type = parser.peek() == JsonParser.Token.STRING
                            ? parser.nextString() : skipped(parser);
                    case "width" -> result.width = nextInt(parser);
                    case "height" -> result.height = nextInt(parser);
                    case "sensorWidth" -> result.sensorWidth = nextNumber(parser);
                    case "pixelRatio" -> result.pixelRatio = nextNumber(parser);
                    case "pxFocalLength" -> result.pxFocalLength = nextNumbers(parser);
                    case "focalLength" -> result.focalLength = nextNumbers(parser);
                    case KEY_PRINCIPAL_POINT -> result.principalPoint =
                            nextExactNumbers(parser, PAIR, KEY_PRINCIPAL_POINT);
                    case "distortionParams" -> result.distortionParams = nextNumbers(parser);
                    default -> parser.skipValue();
                }
            }
            parser.endObject();
            if (!hasId || result.width < 0 || result.height < 0) {
                throw errorAt(parser, "Invalid intrinsic");
            }
            return result;
        }

        /**
         * Skips a value.
         *
         * @param parser parser, positioned at the value.
         * @return null.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the value is malformed.
         */
        private static String skipped(final JsonParser parser) throws IOException, GeometryDataException {
            parser.skipValue();
            return null;
        }

        /**
         * Creates the camera.
         *
         * @param offset true if the principal point is an offset from the center of the image.
         * @return camera.
         */
        private SfMCamera toCamera(final boolean offset) {
            final var typeName = type == null ? UNKNOWN_TYPE : type;
            final var d = distortionParams;
            final Distortion distortion;
            switch (typeName) {
                case "pinhole" -> distortion = null;
                case "radial1" -> distortion = new RadialDistortion(Arrays.copyOf(d, RADIAL1_TERMS));
                case "radial3" -> {
                    final var k = Arrays.copyOf(d, RADIAL3_TERMS);
                    distortion = new BrownConradyDistortion(k[0], k[SECOND], 0.0, 0.0, k[PAIR]);
                }
                case "brown" -> {
                    final var k = Arrays.copyOf(d, BROWN_TERMS);
                    distortion = new BrownConradyDistortion(k[0], k[SECOND], k[BROWN_T1], k[BROWN_T2], k[PAIR]);
                }
                case "fisheye4" -> distortion = new KannalaBrandtDistortion(Arrays.copyOf(d, FISHEYE4_TERMS));
                default -> {
                    return new SfMCamera(id, typeName, width, height, null, null, d);
                }
            }
            final var focals = focalLengths();
            if (focals == null) {
                return new SfMCamera(id, typeName, width, height, null, distortion, d);
            }
            // an offset larger than a quarter of the image cannot be one (a file of version 1.2.12 written by a script
            // of a third party has absolute pixels): the value is then taken as an absolute position
            final var asOffset = offset && principalPoint != null
                    && Math.abs(principalPoint[0]) <= width / MAX_OFFSET_DIVISOR
                    && Math.abs(principalPoint[SECOND]) <= height / MAX_OFFSET_DIVISOR;
            final var cx = principalPoint == null ? width / 2.0
                    : principalPoint[0] + (asOffset ? width / 2.0 : 0.0);
            final var cy = principalPoint == null ? height / 2.0
                    : principalPoint[SECOND] + (asOffset ? height / 2.0 : 0.0);
            final var intrinsics = new PinholeCameraIntrinsicParameters(focals[0], focals[SECOND], cx, cy, 0.0);
            return new SfMCamera(id, typeName, width, height, intrinsics, distortion, d);
        }

        /**
         * Gets the focal lengths in pixels.
         *
         * @return horizontal and vertical focal lengths, or null if they are not known or not positive.
         */
        private double[] focalLengths() {
            final double fx;
            final double fy;
            if (pxFocalLength != null && pxFocalLength.length > 0) {
                fx = pxFocalLength[0];
                fy = pxFocalLength.length > 1 ? pxFocalLength[SECOND] : fx / pixelRatio;
            } else if (focalLength != null && focalLength.length > 0 && width > 0 && sensorWidth > 0.0) {
                final var scale = width / sensorWidth;
                fx = focalLength[0] * scale;
                fy = (focalLength.length > 1 ? focalLength[SECOND] : focalLength[0] / pixelRatio) * scale;
            } else {
                return null;
            }
            return fx > 0.0 && fy > 0.0 && Double.isFinite(fx) && Double.isFinite(fy) ? new double[]{fx, fy} : null;
        }
    }

    /**
     * Landmark: a sparse point with its observations.
     */
    private static final class Landmark {

        /**
         * Identifier.
         */
        private long id;

        /**
         * Coordinates.
         */
        private double[] position;

        /**
         * Colour components.
         */
        private int[] color = new int[AXES];

        /**
         * Number of observations.
         */
        private int length;

        /**
         * Identifiers of the views of the observations, kept only when requested.
         */
        private long[] imageIds = new long[0];

        /**
         * Identifiers of the features of the observations.
         */
        private int[] features = new int[0];

        /**
         * Horizontal pixel coordinates of the observations.
         */
        private double[] xs = new double[0];

        /**
         * Vertical pixel coordinates of the observations.
         */
        private double[] ys = new double[0];

        /**
         * Reads an element of {@code structure}.
         *
         * @param parser       parser, positioned at the element.
         * @param observations true to keep the observations, false to only count them.
         * @return the landmark.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the element is malformed or has no position.
         */
        private static Landmark parse(final JsonParser parser, final boolean observations)
                throws IOException, GeometryDataException {
            final var result = new Landmark();
            parser.beginObject();
            while (parser.hasNext()) {
                final var name = parser.nextName();
                switch (name) {
                    case "landmarkId" -> result.id = nextInteger(parser);
                    case KEY_POSITION -> result.position = nextExactNumbers(parser, AXES, KEY_POSITION);
                    case KEY_COLOR -> {
                        final var values = nextExactNumbers(parser, AXES, KEY_COLOR);
                        for (var i = 0; i < AXES; i++) {
                            result.color[i] = toColor(values[i]);
                        }
                    }
                    case "observations" -> result.parseObservations(parser, observations);
                    default -> parser.skipValue();
                }
            }
            parser.endObject();
            if (result.position == null) {
                throw errorAt(parser, "Landmark without position");
            }
            return result;
        }

        /**
         * Reads the array of observations.
         *
         * @param parser parser, positioned at the array.
         * @param keep   true to keep the observations, false to only count them.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the array is malformed.
         */
        private void parseObservations(final JsonParser parser, final boolean keep)
                throws IOException, GeometryDataException {
            parser.beginArray();
            while (parser.hasNext()) {
                if (keep) {
                    parseObservation(parser);
                } else {
                    parser.skipValue();
                    length++;
                }
            }
            parser.endArray();
        }

        /**
         * Reads and stores an observation.
         *
         * @param parser parser, positioned at the observation.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the observation is malformed.
         */
        private void parseObservation(final JsonParser parser) throws IOException, GeometryDataException {
            var image = 0L;
            var feature = -1;
            var x = Double.NaN;
            var y = Double.NaN;
            parser.beginObject();
            while (parser.hasNext()) {
                final var name = parser.nextName();
                switch (name) {
                    case "observationId" -> image = nextInteger(parser);
                    case "featureId" -> feature = nextInt(parser);
                    case KEY_PIXEL -> {
                        final var xy = nextExactNumbers(parser, PAIR, KEY_PIXEL);
                        x = xy[0];
                        y = xy[SECOND];
                    }
                    default -> parser.skipValue();
                }
            }
            parser.endObject();
            if (length == imageIds.length) {
                final var capacity = Math.max(PAIR, 2 * length);
                imageIds = Arrays.copyOf(imageIds, capacity);
                features = Arrays.copyOf(features, capacity);
                xs = Arrays.copyOf(xs, capacity);
                ys = Arrays.copyOf(ys, capacity);
            }
            imageIds[length] = image;
            features[length] = feature;
            xs[length] = x;
            ys[length] = y;
            length++;
        }

        /**
         * Creates the track of the landmark.
         *
         * @return track.
         */
        private SfMTrack toTrack() {
            return new SfMTrack.Builder()
                    .pointId(id)
                    .coordinates(position[0], position[SECOND], position[PAIR])
                    .color(color[0], color[SECOND], color[PAIR])
                    .observations(Arrays.copyOf(imageIds, length), Arrays.copyOf(features, length),
                            Arrays.copyOf(xs, length), Arrays.copyOf(ys, length))
                    .build();
        }
    }

    /**
     * Reader of the file, with its own parser over the whole document.
     */
    private final class Session implements Closeable {

        /**
         * File access to the file.
         */
        private final AbstractFileAccess fileAccess;

        /**
         * Parser.
         */
        private final JsonParser parser;

        /**
         * Constructor.
         *
         * @throws IOException if the file cannot be opened.
         */
        private Session() throws IOException {
            fileAccess = createFileAccess(file);
            parser = new JsonParser(fileAccess, 0L, file.length());
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public void close() throws IOException {
            fileAccess.close();
        }

        /**
         * Positions the parser at the first element of an array that is a member of the top-level object.
         *
         * @param position position of the array.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the value is not an array.
         */
        private void openArray(final long position) throws IOException, GeometryDataException {
            parser.seek(position, 1);
            parser.beginArray();
        }
    }

    /**
     * Source of elements that are read one at a time.
     *
     * @param <T> type of the elements.
     */
    @FunctionalInterface
    private interface Source<T> {

        /**
         * Reads the next element.
         *
         * @return the element, or null at the end.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the document is malformed.
         */
        T next() throws IOException, GeometryDataException;
    }

    /**
     * Source of the images: views with a pose.
     */
    private static final class ImageSource implements Source<SfMImage> {

        /**
         * Parser, positioned in the array of views.
         */
        private final JsonParser parser;

        /**
         * Poses by pose id.
         */
        private final Map<Long, Pose> poses;

        /**
         * Whether there is an array of views.
         */
        private final boolean present;

        /**
         * Constructor. It positions the parser at the first view.
         *
         * @param parser   parser.
         * @param poses    poses by pose id.
         * @param position position of the array of views, negative if absent.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the value is not an array.
         */
        private ImageSource(final JsonParser parser, final Map<Long, Pose> poses, final long position)
                throws IOException, GeometryDataException {
            this.parser = parser;
            this.poses = poses;
            this.present = position >= 0;
            if (present) {
                parser.seek(position, 1);
                parser.beginArray();
            }
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public SfMImage next() throws IOException, GeometryDataException {
            while (present && parser.hasNext()) {
                parser.beginObject();
                var viewId = 0L;
                var poseId = 0L;
                var hasPose = false;
                var hasView = false;
                var intrinsicId = 0L;
                var hasIntrinsic = false;
                var path = "";
                while (parser.hasNext()) {
                    final var name = parser.nextName();
                    switch (name) {
                        case "viewId" -> {
                            viewId = nextInteger(parser);
                            hasView = true;
                        }
                        case KEY_POSE_ID -> {
                            poseId = nextInteger(parser);
                            hasPose = true;
                        }
                        case KEY_INTRINSIC_ID -> {
                            intrinsicId = nextInteger(parser);
                            hasIntrinsic = true;
                        }
                        case "path" -> {
                            if (parser.peek() == JsonParser.Token.STRING) {
                                path = parser.nextString();
                            } else {
                                parser.skipValue();
                            }
                        }
                        default -> parser.skipValue();
                    }
                }
                parser.endObject();
                if (!hasView || !hasIntrinsic) {
                    throw errorAt(parser, "View without viewId or intrinsicId");
                }
                final var pose = poses.get(hasPose ? poseId : viewId);
                if (pose != null) {
                    return new SfMImage.Builder()
                            .id(viewId)
                            .name(path)
                            .cameraId(intrinsicId)
                            .pose(pose.rotation(), pose.center())
                            .build();
                }
            }
            return null;
        }
    }

    /**
     * Source of the tracks: landmarks with their observations.
     */
    private static final class TrackSource implements Source<SfMTrack> {

        /**
         * Parser, positioned in the array of landmarks.
         */
        private final JsonParser parser;

        /**
         * Whether there is an array of landmarks.
         */
        private final boolean present;

        /**
         * Constructor. It positions the parser at the first landmark.
         *
         * @param parser   parser.
         * @param position position of the array of landmarks, negative if absent.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the value is not an array.
         */
        private TrackSource(final JsonParser parser, final long position) throws IOException, GeometryDataException {
            this.parser = parser;
            this.present = position >= 0;
            if (present) {
                parser.seek(position, 1);
                parser.beginArray();
            }
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public SfMTrack next() throws IOException, GeometryDataException {
            if (present && parser.hasNext()) {
                return Landmark.parse(parser, true).toTrack();
            }
            return null;
        }
    }

    /**
     * Reads one element ahead of the caller, because iterators must know whether there is another element without
     * throwing. A failure of the element ahead is reported by the call that would return it.
     *
     * @param <T> type of the elements.
     */
    private static final class Lookahead<T> {

        /**
         * Source of elements.
         */
        private final Source<T> source;

        /**
         * Resource released when closed.
         */
        private final Closeable resource;

        /**
         * Element ahead, null if none.
         */
        private T pending;

        /**
         * Failure of reading the element ahead, null if none.
         */
        private Exception failure;

        /**
         * Constructor. It reads the first element.
         *
         * @param source   source of elements.
         * @param resource resource released when closed.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the document is malformed.
         */
        private Lookahead(final Source<T> source, final Closeable resource) throws IOException, GeometryDataException {
            this.source = source;
            this.resource = resource;
            this.pending = source.next();
        }

        /**
         * Indicates whether {@link #next()} returns an element or reports a failure.
         *
         * @return true if there is more.
         */
        private boolean hasNext() {
            return pending != null || failure != null;
        }

        /**
         * Returns the next element and reads the following one.
         *
         * @return next element.
         * @throws GeometryDataException if there is no more or the document is malformed.
         * @throws IOException           if an I/O error occurs.
         */
        private T next() throws GeometryDataException, IOException {
            if (failure != null) {
                final var error = failure;
                failure = null;
                if (error instanceof IOException io) {
                    throw io;
                }
                throw (GeometryDataException) error;
            }
            if (pending == null) {
                throw new GeometryDataException("No more elements");
            }
            final var result = pending;
            try {
                pending = source.next();
            } catch (final IOException | GeometryDataException e) {
                pending = null;
                failure = e;
            }
            return result;
        }

        /**
         * Releases the resource.
         *
         * @throws IOException if an I/O error occurs.
         */
        private void close() throws IOException {
            resource.close();
        }
    }

    // CPD-OFF: the two iterators differ only in their element type.

    /**
     * Iterator over the images.
     */
    private static final class ImageIterator implements SfMImageIterator {

        /**
         * Elements.
         */
        private final Lookahead<SfMImage> elements;

        /**
         * Constructor.
         *
         * @param elements elements.
         */
        private ImageIterator(final Lookahead<SfMImage> elements) {
            this.elements = elements;
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public boolean hasNext() {
            return elements.hasNext();
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public SfMImage next() throws GeometryDataException, IOException {
            return elements.next();
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public void close() throws IOException {
            elements.close();
        }
    }

    /**
     * Iterator over the tracks.
     */
    private static final class TrackIterator implements SfMTrackIterator {

        /**
         * Elements.
         */
        private final Lookahead<SfMTrack> elements;

        /**
         * Constructor.
         *
         * @param elements elements.
         */
        private TrackIterator(final Lookahead<SfMTrack> elements) {
            this.elements = elements;
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public boolean hasNext() {
            return elements.hasNext();
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public SfMTrack next() throws GeometryDataException, IOException {
            return elements.next();
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public void close() throws IOException {
            elements.close();
        }
    }

    // CPD-ON

    /**
     * Iterator over the chunks of points.
     */
    private final class MeshroomReaderIterator implements DataChunkIterator {

        /**
         * Session, null once released.
         */
        private Session session;

        /**
         * Length of the file.
         */
        private final long fileLength;

        /**
         * Origin subtracted from coordinates.
         */
        private final double[] origin = new double[AXES];

        /**
         * Whether there are more landmarks.
         */
        private boolean more;

        /**
         * True once the origin has been resolved with the first point.
         */
        private boolean originResolved;

        /**
         * Last notified progress.
         */
        private float lastProgress;

        /**
         * Listener notified when the iterator finishes.
         */
        private DataChunkIteratorListener iteratorListener;

        /**
         * Constructor. It positions the parser at the first landmark.
         *
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the file is malformed.
         */
        private MeshroomReaderIterator() throws IOException, GeometryDataException {
            final var found = layout();
            fileLength = file.length();
            session = new Session();
            try {
                if (found.structure() >= 0) {
                    session.openArray(found.structure());
                    more = session.parser.hasNext();
                }
            } catch (final IOException | GeometryDataException | RuntimeException e) {
                release();
                throw e;
            }
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public boolean hasNext() {
            return more;
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public DataChunk next() throws NotAvailableException, GeometryDataException, IOException {
            if (!more) {
                throw new NotAvailableException();
            }
            return readChunkReleasingLockOnFailure(this::readNextChunk);
        }

        /**
         * Sets the listener notified when the iterator finishes.
         *
         * @param newListener listener.
         */
        private void setListener(final DataChunkIteratorListener newListener) {
            this.iteratorListener = newListener;
        }

        /**
         * Closes the file.
         *
         * @throws IOException if an I/O error occurs.
         */
        private void release() throws IOException {
            if (session != null) {
                final var closing = session;
                session = null;
                closing.close();
            }
        }

        /**
         * Reads a chunk.
         *
         * @return chunk.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the file is malformed.
         */
        private DataChunk readNextChunk() throws IOException, GeometryDataException {
            try {
                final var parser = session.parser;
                final var max = getEffectiveMaxVerticesInChunk();
                var coordinates = new float[AXES * Math.min(max, PROGRESS_CHECK_POINTS)];
                var colors = new short[coordinates.length];
                var trackLengths = new float[coordinates.length / AXES];
                var count = 0;
                while (count < max && parser.hasNext()) {
                    if (count == trackLengths.length) {
                        final var capacity = Math.min(max, 2 * count);
                        coordinates = Arrays.copyOf(coordinates, AXES * capacity);
                        colors = Arrays.copyOf(colors, AXES * capacity);
                        trackLengths = Arrays.copyOf(trackLengths, capacity);
                    }
                    final var landmark = Landmark.parse(parser, false);
                    if (!originResolved) {
                        resolveOrigin(landmark.position[0], landmark.position[SECOND], landmark.position[PAIR]);
                        origin[0] = originX();
                        origin[SECOND] = originY();
                        origin[PAIR] = originZ();
                        originResolved = true;
                    }
                    for (var axis = 0; axis < AXES; axis++) {
                        coordinates[AXES * count + axis] = (float) (landmark.position[axis] - origin[axis]);
                        colors[AXES * count + axis] = (short) landmark.color[axis];
                    }
                    trackLengths[count] = landmark.length;
                    count++;
                    if (count % PROGRESS_CHECK_POINTS == 0) {
                        notifyProgress();
                    }
                }
                more = parser.hasNext();
                notifyProgress();
                final var chunk = toPointsChunk(Arrays.copyOf(coordinates, AXES * count),
                        Arrays.copyOf(colors, AXES * count), Arrays.copyOf(trackLengths, count));
                if (!more) {
                    release();
                    if (iteratorListener != null) {
                        iteratorListener.onIteratorFinished(this);
                    }
                }
                return chunk;
            } catch (final IOException | GeometryDataException | RuntimeException e) {
                more = false;
                release();
                throw e;
            }
        }

        /**
         * Notifies the progress when it has advanced enough.
         */
        private void notifyProgress() {
            if (listener == null || fileLength <= 0 || session == null) {
                return;
            }
            final var progress = (float) session.parser.getPosition() / fileLength;
            if (progress - lastProgress >= PROGRESS_DELTA) {
                lastProgress = progress;
                listener.onReadProgressChange(MeshroomReader.this, progress);
            }
        }
    }
}
