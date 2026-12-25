/*
 * Copyright (C) 2012 Alberto Irurueta Carro (alberto@irurueta.com)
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

import com.irurueta.geometry.Point3D;
import com.irurueta.geometry.Triangle3D;
import com.irurueta.geometry.Triangulator3D;
import com.irurueta.geometry.TriangulatorException;
import com.irurueta.geometry.TriangulatorMethod;
import com.irurueta.geometry.io.internal.core.ChunkArrays;
import com.irurueta.geometry.io.internal.core.FaceTriangulator;
import com.irurueta.geometry.io.internal.core.StreamPositionIndex;
import com.irurueta.geometry.io.internal.core.TextLines;
import com.irurueta.geometry.io.internal.core.WriterHooks;
import com.irurueta.geometry.io.internal.obj.OBJCornerMap;
import com.irurueta.geometry.io.internal.obj.OBJLine;
import com.irurueta.geometry.io.internal.obj.OBJRecordCache;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedList;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Reads an OBJ file.
 * Statements can be separated by any run of blanks or tabs, can start with
 * blanks and can be continued on the next line with a trailing backslash.
 * Indices of faces can be negative, in which case they are relative to the
 * vertices, texture coordinates or normals declared before the face (-1 is the
 * last one declared).
 * If an OBJReaderListener is provided, it is asked for the reader of the
 * material library declared by {@code mtllib}. Otherwise, the library is read
 * from its path: absolute paths are used as they are, and relative paths are
 * resolved against the folder containing the OBJ file.
 * The name of a chunk is the argument of the latest {@code o} or {@code g}
 * statement of its faces, if they all share it. Chunks can optionally be split
 * by name ({@link #setSplitByNameEnabled(boolean)}) and lines ({@code l}) and
 * points ({@code p}) can optionally be read ({@link #setLinesAndPointsEnabled(boolean)}),
 * in chunks that follow those of faces.
 */
public class OBJReader extends GeometryReader {

    /**
     * Constant indicating that duplicated vertices are allowed by default,
     * which allows faster reading.
     */
    public static final boolean DEFAULT_ALLOW_DUPLICATE_VERTICES_IN_CHUNK = true;

    /**
     * Maximum number of stream positions to be cached by default.
     */
    public static final int DEFAULT_MAX_STREAM_POSITIONS = 1000000;

    /**
     * Minimum allowed number of stream positions.
     */
    public static final int MIN_STREAM_POSITIONS = 1;

    /**
     * Amount of progress variation (1%) used to notify progress.
     */
    public static final float PROGRESS_DELTA = 0.01f;

    /**
     * Indicates that reading should continue even if triangulation of some
     * polygons fails.
     */
    public static final boolean DEFAULT_CONTINUE_IF_TRIANGULATION_ERROR = true;

    /**
     * Indicates that faces with more than three vertices are triangulated by
     * default.
     */
    public static final boolean DEFAULT_TRIANGULATION_ENABLED = true;

    /**
     * Default method used to triangulate faces with more than three vertices.
     */
    public static final TriangulatorMethod DEFAULT_TRIANGULATOR_METHOD = Triangulator3D.DEFAULT_TRIANGULATOR_METHOD;

    /**
     * Indicates that faces with another object or group name than the previous
     * ones do not start a new chunk by default.
     */
    public static final boolean DEFAULT_SPLIT_BY_NAME_ENABLED = false;

    /**
     * Indicates that lines ({@code l}) and points ({@code p}) are ignored by
     * default.
     */
    public static final boolean DEFAULT_LINES_AND_POINTS_ENABLED = false;

    /**
     * Identifies materials.
     */
    private static final String USEMTL = "usemtl";

    /**
     * Number of vertices of a triangle.
     */
    private static final long VERTICES_PER_TRIANGLE = 3L;

    /**
     * Number of elements of a triplet (x, y, z coordinates, v/vt/vn indices or
     * vertices of a triangle).
     */
    private static final int TRIPLET_SIZE = 3;

    /**
     * Number of elements of homogeneous coordinates (x, y, z, w).
     */
    private static final int HOMOGENEOUS_SIZE = 4;

    /**
     * Position of w among the x, y, z, w homogeneous coordinates of a vertex.
     */
    private static final int W_INDEX = 3;

    /**
     * Identifies faces.
     */
    private static final String FACE_PREFIX = "f";

    /**
     * Identifies vertices.
     */
    private static final String VERTEX_PREFIX = "v";

    /**
     * Identifies texture coordinates.
     */
    private static final String TEXTURE_PREFIX = "vt";

    /**
     * Identifies normals.
     */
    private static final String NORMAL_PREFIX = "vn";

    /**
     * Identifies comments.
     */
    private static final String COMMENT_PREFIX = "#";

    /**
     * Identifies material libraries.
     */
    private static final String MTLLIB = "mtllib";

    /**
     * Identifies objects.
     */
    private static final String OBJECT_PREFIX = "o";

    /**
     * Identifies groups.
     */
    private static final String GROUP_PREFIX = "g";

    /**
     * Identifies lines (polylines).
     */
    private static final String LINE_PREFIX = "l";

    /**
     * Identifies points.
     */
    private static final String POINT_PREFIX = "p";

    /**
     * Pass of the file that reads faces.
     */
    private static final int PASS_FACES = 0;

    /**
     * Pass of the file that reads lines.
     */
    private static final int PASS_LINES = 1;

    /**
     * Pass of the file that reads points.
     */
    private static final int PASS_POINTS = 2;

    /**
     * Number of passes of the file (faces, lines and points).
     */
    private static final int PASS_COUNT = 3;

    /**
     * Minimum number of vertices of a line statement, and of vertices in a
     * chunk of lines.
     */
    private static final int MIN_LINE_VERTICES = 2;

    /**
     * Separator of vertex, texture and normal indices of a face element.
     */
    private static final char INDEX_SEPARATOR = '/';

    /**
     * Number of values of a vertex line ({@code x y z r g b}) that includes a color.
     */
    private static final int COLORED_VERTEX_SIZE = 6;

    /**
     * Index of the red value on a vertex line with color.
     */
    private static final int COLOR_INDEX = 3;

    /**
     * Number of color components stored for each vertex (RGB).
     */
    private static final int COLOR_COMPONENTS = 3;

    /**
     * Maximum value of a color component.
     */
    private static final short MAX_COLOR = 255;

    /**
     * Number of leading bytes checked to discard binary files.
     */
    private static final int PROBE_SIZE = 8192;

    /**
     * Character that never appears in a text file.
     */
    private static final char NUL = '\0';

    /**
     * Statements that can start a line of an OBJ file.
     */
    private static final Set<String> KNOWN_STATEMENTS = Set.of(VERTEX_PREFIX, TEXTURE_PREFIX, NORMAL_PREFIX, "vp",
            FACE_PREFIX, POINT_PREFIX, LINE_PREFIX, GROUP_PREFIX, OBJECT_PREFIX, "s", "mg", MTLLIB, USEMTL, "usemap",
            "maplib", "shadow_obj", "trace_obj", "cstype", "deg", "bmat", "step", "curv", "curv2", "surf", "parm",
            "trim", "hole", "scrv", "sp", "end", "con", "bevel", "c_interp", "d_interp", "lod", "ctech", "stech");

    /**
     * Iterator to read OBJ file data in small chunks.
     * Usually data is divided in chunks that can be directly loaded by
     * graphic layers such as OpenGL.
     */
    private OBJReaderIterator readerIterator;

    /**
     * To allow faster file reading, it might be allowed to repeat points in a
     * chunk. When representing data graphically, this has no visual.
     * consequences but chunks will take up more memory. This value represents
     * a trade-off between reading speed and memory usage.
     */
    private boolean allowDuplicateVerticesInChunk;

    /**
     * Maximum number of file stream positions to be cached.
     * This class keeps a cache of positions in the file to allow faster file
     * reading at the expense of larger memory usage.
     * If the geometry of a file reuses a large number of points, keeping a
     * large cache will increase the speed of reading a file, otherwise the
     * impact of this parameter will be low.
     * The default value will work fine for most cases.
     */
    private long maxStreamPositions;

    /**
     * List containing comments contained in the file.
     */
    private final List<String> comments;

    /**
     * Collection of materials contained in the material's file associated to an
     * OBJ file.
     */
    private Set<Material> materials;

    /**
     * Determines if file reading should continue even if the triangulation of
     * a polygon fails. The triangulation of a polygon might fail if the polygon
     * is degenerate or has invalid numerical values such as NaN of infinity.
     * If true, reading will continue but the result will lack the polygons that
     * failed.
     */
    private boolean continueIfTriangulationError;

    /**
     * Determines if faces with more than three vertices are triangulated. If
     * false, such faces are not read.
     */
    private boolean triangulationEnabled = DEFAULT_TRIANGULATION_ENABLED;

    /**
     * Method used to triangulate faces with more than three vertices.
     */
    private TriangulatorMethod triangulatorMethod = DEFAULT_TRIANGULATOR_METHOD;

    /**
     * Determines if a face with another object or group name than the previous
     * ones of a chunk starts a new chunk.
     */
    private boolean splitByNameEnabled = DEFAULT_SPLIT_BY_NAME_ENABLED;

    /**
     * Determines if lines and points are read, in chunks that follow those of
     * faces.
     */
    private boolean linesAndPointsEnabled = DEFAULT_LINES_AND_POINTS_ENABLED;

    /**
     * Number of polygon faces skipped by the last reading, either because their
     * triangulation failed or because triangulation is disabled.
     */
    private long skippedFaces;

    /**
     * Constructor.
     */
    public OBJReader() {
        readerIterator = null;
        allowDuplicateVerticesInChunk = DEFAULT_ALLOW_DUPLICATE_VERTICES_IN_CHUNK;
        maxStreamPositions = DEFAULT_MAX_STREAM_POSITIONS;
        comments = new LinkedList<>();
        continueIfTriangulationError = DEFAULT_CONTINUE_IF_TRIANGULATION_ERROR;
    }

    /**
     * Constructor.
     *
     * @param maxVerticesInChunk Maximum number of vertices allowed in a chunk.
     *                           Once this value is exceeded when reading a file, a new chunk of data is
     *                           created.
     * @throws IllegalArgumentException if maximum number of vertices allowed in
     *                                  a chunk is lower than 1.
     */
    public OBJReader(final int maxVerticesInChunk) {
        readerIterator = null;
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
        allowDuplicateVerticesInChunk = DEFAULT_ALLOW_DUPLICATE_VERTICES_IN_CHUNK;
        maxStreamPositions = DEFAULT_MAX_STREAM_POSITIONS;
        comments = new LinkedList<>();
        continueIfTriangulationError = DEFAULT_CONTINUE_IF_TRIANGULATION_ERROR;
    }

    /**
     * Constructor.
     *
     * @param maxVerticesInChunk            Maximum number of vertices allowed in a chunk.
     *                                      Once this value is exceeded when reading a file, a new chunk of data is
     *                                      created.
     * @param allowDuplicateVerticesInChunk indicates if repeated vertices in a
     *                                      chunk are allowed to provide faster file reading. When representing data
     *                                      graphically, this has no visual consequences but chunks will take up more
     *                                      memory.
     * @throws IllegalArgumentException if maximum number of vertices allowed in
     *                                  a chunk is lower than 1.
     */
    public OBJReader(final int maxVerticesInChunk, final boolean allowDuplicateVerticesInChunk) {
        readerIterator = null;
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
        this.allowDuplicateVerticesInChunk = allowDuplicateVerticesInChunk;
        maxStreamPositions = DEFAULT_MAX_STREAM_POSITIONS;
        comments = new LinkedList<>();
        continueIfTriangulationError = DEFAULT_CONTINUE_IF_TRIANGULATION_ERROR;
    }

    /**
     * Constructor.
     *
     * @param maxVerticesInChunk            Maximum number of vertices allowed in a chunk.
     *                                      Once this value is exceeded when reading a file, a new chunk of data is
     *                                      created.
     * @param allowDuplicateVerticesInChunk indicates if repeated vertices in a
     *                                      chunk are allowed to provide faster file reading. When representing data
     *                                      graphically, this has no visual consequences but chunks will take up more
     *                                      memory.
     * @param maxStreamPositions            Maximum number of file stream positions to be
     *                                      cached.
     * @throws IllegalArgumentException if maximum number of vertices allowed in
     *                                  a chunk is lower than 1.
     */
    public OBJReader(final int maxVerticesInChunk, final boolean allowDuplicateVerticesInChunk,
                     final long maxStreamPositions) {
        readerIterator = null;
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
        this.allowDuplicateVerticesInChunk = allowDuplicateVerticesInChunk;
        internalSetMaxStreamPositions(maxStreamPositions);
        comments = new LinkedList<>();
        continueIfTriangulationError = DEFAULT_CONTINUE_IF_TRIANGULATION_ERROR;
    }

    /**
     * Constructor.
     *
     * @param f file to be read.
     * @throws IOException if an I/O error occurs.
     */
    public OBJReader(final File f) throws IOException {
        super(f);
        readerIterator = null;
        allowDuplicateVerticesInChunk = DEFAULT_ALLOW_DUPLICATE_VERTICES_IN_CHUNK;
        maxStreamPositions = DEFAULT_MAX_STREAM_POSITIONS;
        comments = new LinkedList<>();
        continueIfTriangulationError = DEFAULT_CONTINUE_IF_TRIANGULATION_ERROR;
    }

    /**
     * Constructor.
     *
     * @param f                  file to be read.
     * @param maxVerticesInChunk Maximum number of vertices allowed in a chunk.
     *                           Once this value is exceeded when reading a file, a new chunk of data is
     *                           created.
     * @throws IllegalArgumentException if maximum number of vertices allowed in
     *                                  a chunk is lower than 1.
     * @throws IOException              if an I/O error occurs.
     */
    public OBJReader(final File f, final int maxVerticesInChunk) throws IOException {
        super(f);
        readerIterator = null;
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
        allowDuplicateVerticesInChunk = DEFAULT_ALLOW_DUPLICATE_VERTICES_IN_CHUNK;
        maxStreamPositions = DEFAULT_MAX_STREAM_POSITIONS;
        comments = new LinkedList<>();
        continueIfTriangulationError = DEFAULT_CONTINUE_IF_TRIANGULATION_ERROR;
    }

    /**
     * Constructor.
     *
     * @param f                             file to be read.
     * @param maxVerticesInChunk            Maximum number of vertices allowed in a chunk.
     *                                      Once this value is exceeded when reading a file, a new chunk of data is
     *                                      created.
     * @param allowDuplicateVerticesInChunk indicates if repeated vertices in a
     *                                      chunk are allowed to provide faster file reading. When representing data
     *                                      graphically, this has no visual consequences but chunks will take up more
     *                                      memory.
     * @throws IllegalArgumentException if maximum number of vertices allowed in
     *                                  a chunk is lower than 1.
     * @throws IOException              if an I/O error occurs.
     */
    public OBJReader(final File f, final int maxVerticesInChunk, final boolean allowDuplicateVerticesInChunk)
            throws IOException {
        super(f);
        readerIterator = null;
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
        this.allowDuplicateVerticesInChunk = allowDuplicateVerticesInChunk;
        maxStreamPositions = DEFAULT_MAX_STREAM_POSITIONS;
        comments = new LinkedList<>();
        continueIfTriangulationError = DEFAULT_CONTINUE_IF_TRIANGULATION_ERROR;
    }

    /**
     * Constructor.
     *
     * @param f                             file to be read.
     * @param maxVerticesInChunk            Maximum number of vertices allowed in a chunk.
     *                                      Once this value is exceeded when reading a file, a new chunk of data is
     *                                      created.
     * @param allowDuplicateVerticesInChunk indicates if repeated vertices in a
     *                                      chunk are allowed to provide faster file reading. When representing data
     *                                      graphically, this has no visual consequences but chunks will take up more
     *                                      memory.
     * @param maxStreamPositions            Maximum number of file stream positions to be
     *                                      cached.
     * @throws IllegalArgumentException if maximum number of vertices allowed in
     *                                  a chunk is lower than 1.
     * @throws IOException              if an I/O error occurs.
     */
    public OBJReader(final File f, final int maxVerticesInChunk, final boolean allowDuplicateVerticesInChunk,
                     final long maxStreamPositions) throws IOException {
        super(f);
        readerIterator = null;
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
        this.allowDuplicateVerticesInChunk = allowDuplicateVerticesInChunk;
        internalSetMaxStreamPositions(maxStreamPositions);
        comments = new LinkedList<>();
        continueIfTriangulationError = DEFAULT_CONTINUE_IF_TRIANGULATION_ERROR;
    }

    /**
     * Constructor.
     *
     * @param listener listener to be notified of reading progress and when
     *                 reading process starts or finishes.
     */
    public OBJReader(final GeometryReaderListener listener) {
        super(listener);
        allowDuplicateVerticesInChunk = DEFAULT_ALLOW_DUPLICATE_VERTICES_IN_CHUNK;
        maxStreamPositions = DEFAULT_MAX_STREAM_POSITIONS;
        comments = new LinkedList<>();
        continueIfTriangulationError = DEFAULT_CONTINUE_IF_TRIANGULATION_ERROR;
    }

    /**
     * Constructor.
     *
     * @param listener           listener to be notified of reading progress and when
     *                           reading process starts or finishes.
     * @param maxVerticesInChunk Maximum number of vertices allowed in a chunk.
     *                           Once this value is exceeded when reading a file, a new chunk of data is
     *                           created.
     * @throws IllegalArgumentException if maximum number of vertices allowed in
     *                                  a chunk is lower than 1.
     */
    public OBJReader(final GeometryReaderListener listener, final int maxVerticesInChunk) {
        super(listener);
        readerIterator = null;
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
        allowDuplicateVerticesInChunk = DEFAULT_ALLOW_DUPLICATE_VERTICES_IN_CHUNK;
        maxStreamPositions = DEFAULT_MAX_STREAM_POSITIONS;
        comments = new LinkedList<>();
        continueIfTriangulationError = DEFAULT_CONTINUE_IF_TRIANGULATION_ERROR;
    }

    /**
     * Constructor.
     *
     * @param listener                      listener to be notified of reading progress and when
     *                                      reading process starts or finishes.
     * @param maxVerticesInChunk            Maximum number of vertices allowed in a chunk.
     *                                      Once this value is exceeded when reading a file, a new chunk of data is
     *                                      created.
     * @param allowDuplicateVerticesInChunk indicates if repeated vertices in a
     *                                      chunk are allowed to provide faster file reading. When representing data
     *                                      graphically, this has no visual consequences but chunks will take up more
     *                                      memory.
     * @throws IllegalArgumentException if maximum number of vertices allowed in
     *                                  a chunk is lower than 1.
     */
    public OBJReader(final GeometryReaderListener listener, final int maxVerticesInChunk,
                     final boolean allowDuplicateVerticesInChunk) {
        super(listener);
        readerIterator = null;
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
        this.allowDuplicateVerticesInChunk = allowDuplicateVerticesInChunk;
        maxStreamPositions = DEFAULT_MAX_STREAM_POSITIONS;
        comments = new LinkedList<>();
        continueIfTriangulationError = DEFAULT_CONTINUE_IF_TRIANGULATION_ERROR;
    }

    /**
     * Constructor.
     *
     * @param listener                      listener to be notified of reading progress and when
     *                                      reading process starts or finishes.
     * @param maxVerticesInChunk            Maximum number of vertices allowed in a chunk.
     *                                      Once this value is exceeded when reading a file, a new chunk of data is
     *                                      created.
     * @param allowDuplicateVerticesInChunk indicates if repeated vertices in a
     *                                      chunk are allowed to provide faster file reading. When representing data
     *                                      graphically, this has no visual consequences but chunks will take up more
     *                                      memory.
     * @param maxStreamPositions            Maximum number of file stream positions to be
     *                                      cached.
     * @throws IllegalArgumentException if maximum number of vertices allowed in
     *                                  a chunk is lower than 1.
     */
    public OBJReader(final GeometryReaderListener listener, final int maxVerticesInChunk,
                     final boolean allowDuplicateVerticesInChunk, final long maxStreamPositions) {
        super(listener);
        readerIterator = null;
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
        this.allowDuplicateVerticesInChunk = allowDuplicateVerticesInChunk;
        internalSetMaxStreamPositions(maxStreamPositions);
        comments = new LinkedList<>();
        continueIfTriangulationError = DEFAULT_CONTINUE_IF_TRIANGULATION_ERROR;
    }

    /**
     * Constructor.
     *
     * @param f        file to be read.
     * @param listener listener to be notified of reading progress and when
     *                 reading process starts or finishes.
     * @throws IOException if an I/O error occurs.
     */
    public OBJReader(final File f, final GeometryReaderListener listener) throws IOException {
        super(f, listener);
        readerIterator = null;
        allowDuplicateVerticesInChunk = DEFAULT_ALLOW_DUPLICATE_VERTICES_IN_CHUNK;
        maxStreamPositions = DEFAULT_MAX_STREAM_POSITIONS;
        comments = new LinkedList<>();
        continueIfTriangulationError = DEFAULT_CONTINUE_IF_TRIANGULATION_ERROR;
    }

    /**
     * Constructor.
     *
     * @param f                  file to be read.
     * @param listener           listener to be notified of reading progress and when
     *                           reading process starts or finishes.
     * @param maxVerticesInChunk Maximum number of vertices allowed in a chunk.
     *                           Once this value is exceeded when reading a file, a new chunk of data is
     *                           created.
     * @throws IllegalArgumentException if maximum number of vertices allowed in
     *                                  a chunk is lower than 1.
     * @throws IOException              if an I/O error occurs.
     */
    public OBJReader(final File f, final GeometryReaderListener listener, final int maxVerticesInChunk)
            throws IOException {
        super(f, listener);
        readerIterator = null;
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
        allowDuplicateVerticesInChunk = DEFAULT_ALLOW_DUPLICATE_VERTICES_IN_CHUNK;
        maxStreamPositions = DEFAULT_MAX_STREAM_POSITIONS;
        comments = new LinkedList<>();
        continueIfTriangulationError = DEFAULT_CONTINUE_IF_TRIANGULATION_ERROR;
    }

    /**
     * Constructor.
     *
     * @param f                             file to be read.
     * @param listener                      listener to be notified of reading progress and when
     *                                      reading process starts or finishes.
     * @param maxVerticesInChunk            Maximum number of vertices allowed in a chunk.
     *                                      Once this value is exceeded when reading a file, a new chunk of data is
     *                                      created.
     * @param allowDuplicateVerticesInChunk indicates if repeated vertices in a
     *                                      chunk are allowed to provide faster file reading. When representing data
     *                                      graphically, this has no visual consequences but chunks will take up more
     *                                      memory.
     * @throws IllegalArgumentException if maximum number of vertices allowed in
     *                                  a chunk is lower than 1.
     * @throws IOException              if an I/O error occurs.
     */
    public OBJReader(final File f, final GeometryReaderListener listener, final int maxVerticesInChunk,
                     final boolean allowDuplicateVerticesInChunk) throws IOException {
        super(f, listener);
        readerIterator = null;
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
        this.allowDuplicateVerticesInChunk = allowDuplicateVerticesInChunk;
        maxStreamPositions = DEFAULT_MAX_STREAM_POSITIONS;
        comments = new LinkedList<>();
        continueIfTriangulationError = DEFAULT_CONTINUE_IF_TRIANGULATION_ERROR;
    }

    /**
     * Constructor.
     *
     * @param f                             file to be read.
     * @param listener                      listener to be notified of reading progress and when
     *                                      reading process starts or finishes.
     * @param maxVerticesInChunk            Maximum number of vertices allowed in a chunk.
     *                                      Once this value is exceeded when reading a file, a new chunk of data is
     *                                      created.
     * @param allowDuplicateVerticesInChunk indicates if repeated vertices in a
     *                                      chunk are allowed to provide faster file reading. When representing data
     *                                      graphically, this has no visual consequences but chunks will take up more
     *                                      memory.
     * @param maxStreamPositions            Maximum number of file stream positions to be
     *                                      cached.
     * @throws IllegalArgumentException if maximum number of vertices allowed in
     *                                  a chunk is lower than 1.
     * @throws IOException              if an I/O error occurs.
     */
    public OBJReader(final File f, final GeometryReaderListener listener, final int maxVerticesInChunk,
                     final boolean allowDuplicateVerticesInChunk, final long maxStreamPositions) throws IOException {
        super(f, listener);
        readerIterator = null;
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
        this.allowDuplicateVerticesInChunk = allowDuplicateVerticesInChunk;
        internalSetMaxStreamPositions(maxStreamPositions);
        comments = new LinkedList<>();
        continueIfTriangulationError = DEFAULT_CONTINUE_IF_TRIANGULATION_ERROR;
    }

    /**
     * Returns boolean indicating if repeated vertices in a chunk are allowed to
     * provide faster file reading. When representing data graphically, this has
     * no visual consequences but chunks will take up more memory.
     *
     * @return true if duplicate vertices are allowed, false otherwise.
     */
    public boolean areDuplicateVerticesInChunkAllowed() {
        return allowDuplicateVerticesInChunk;
    }

    /**
     * Sets boolean indicating if repeated vertices in a chunk are allowed to
     * provide faster file reading. When representing data graphically, this has
     * no visual consequences but chunks will take up more memory.
     *
     * @param allow true if duplicate vertices are allowed, false otherwise.
     * @throws LockedException if this reader is currently reading a file.
     */
    public void setAllowDuplicateVerticesInChunk(final boolean allow) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        allowDuplicateVerticesInChunk = allow;
    }

    /**
     * Returns maximum number of file stream positions to be cached.
     * This class keeps a cache of positions in the file to allow faster file
     * reading at the expense of larger memory usage.
     * If the geometry of a file reuses a large number of points, keeping a
     * large cache will increase the speed of reading a file, otherwise the
     * impact of this parameter will be low.
     * The default value will work fine for most cases.
     *
     * @return maximum number of file stream positions to be cached.
     */
    public long getMaxStreamPositions() {
        return maxStreamPositions;
    }

    /**
     * Sets maximum number of file stream positions to be cached.
     * This class keeps a cache of positions in the file to allow faster file
     * reading at the expense of larger memory usage.
     * If the geometry of a file reuses a large number of points, keeping a
     * large cache will increase the speed of reading a file, otherwise the
     * impact of this parameter will be low.
     * The default value will work fine for most cases.
     *
     * @param maxStreamPositions maximum number of file stream positions to be
     *                           set.
     * @throws IllegalArgumentException if provided value is lower than 1.
     * @throws LockedException          if this reader is currently reading a file.
     */
    public void setMaxStreamPositions(final long maxStreamPositions) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        internalSetMaxStreamPositions(maxStreamPositions);
    }

    /**
     * Returns boolean indicating if file reading should continue even if the
     * triangulation of a polygon fails. The triangulation of a polygon might
     * fail if the polygon is degenerate or has invalid numerical values such as
     * NaN of infinity. It also indicates if polygons are skipped (instead of
     * making reading fail) when triangulation is disabled.
     *
     * @return If true, reading will continue but the result will lack the
     * polygons that failed or that were skipped because triangulation is
     * disabled.
     */
    public boolean isContinueIfTriangulationError() {
        return continueIfTriangulationError;
    }

    /**
     * Sets boolean indicating if file reading should continue even if the
     * triangulation of a polygon fails. The triangulation of a polygon might
     * fail if the polygon is degenerate or has invalid numerical values such as
     * NaN or infinity. It also indicates if polygons are skipped (instead of
     * making reading fail) when triangulation is disabled.
     *
     * @param continueIfTriangulationError if true, reading will continue but
     *                                     the result will lack the polygons that failed or that were
     *                                     skipped because triangulation is disabled.
     * @throws LockedException if this reader is currently reading a file.
     */
    public void setContinueIfTriangulationError(final boolean continueIfTriangulationError)
            throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        this.continueIfTriangulationError = continueIfTriangulationError;
    }

    /**
     * Indicates if faces with more than three vertices are triangulated.
     *
     * @return true if polygons are triangulated, false if they are skipped
     * (or make reading fail, depending on
     * {@link #isContinueIfTriangulationError()}).
     */
    public boolean isTriangulationEnabled() {
        return triangulationEnabled;
    }

    /**
     * Sets whether faces with more than three vertices are triangulated.
     *
     * @param triangulationEnabled true to triangulate polygons, false to skip
     *                             them (or make reading fail, depending on
     *                             {@link #isContinueIfTriangulationError()}).
     * @throws LockedException if this reader is currently reading a file.
     */
    public void setTriangulationEnabled(final boolean triangulationEnabled) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        this.triangulationEnabled = triangulationEnabled;
    }

    /**
     * Gets the method used to triangulate faces with more than three vertices.
     *
     * @return triangulation method.
     */
    public TriangulatorMethod getTriangulatorMethod() {
        return triangulatorMethod;
    }

    /**
     * Sets the method used to triangulate faces with more than three vertices.
     * Available methods are:
     * <ul>
     *     <li>{@link TriangulatorMethod#VAN_GOGH_TRIANGULATOR}</li>
     *     <li>{@link TriangulatorMethod#DELAUNAY_TRIANGULATOR}</li>
     *     <li>{@link TriangulatorMethod#CONSTRAINED_DELAUNAY_TRIANGULATOR}</li>
     *     <li>{@link TriangulatorMethod#CONVEX_HULL_TRIANGULATOR}</li>
     *     <li>{@link TriangulatorMethod#ALPHA_SHAPE_TRIANGULATOR}</li>
     *     <li>{@link TriangulatorMethod#COCONE_TRIANGULATOR}</li>
     *     <li>{@link TriangulatorMethod#AUTOMATIC_TRIANGULATOR}</li>
     * </ul>
     * The point-cloud methods ({@code CONVEX_HULL_TRIANGULATOR},
     * {@code ALPHA_SHAPE_TRIANGULATOR} and {@code COCONE_TRIANGULATOR})
     * behave like {@code CONSTRAINED_DELAUNAY_TRIANGULATOR} for faces.
     *
     * @param triangulatorMethod triangulation method to be set.
     * @throws LockedException          if this reader is currently reading a file.
     * @throws IllegalArgumentException if provided method is null.
     */
    public void setTriangulatorMethod(final TriangulatorMethod triangulatorMethod) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        if (triangulatorMethod == null) {
            throw new IllegalArgumentException();
        }
        this.triangulatorMethod = triangulatorMethod;
    }

    /**
     * Indicates if a face with another object or group name ({@code o} or
     * {@code g} statements) than the previous faces of a chunk starts a new
     * chunk. When disabled, chunks are split as usual and the name of a chunk
     * is set only if all its faces share it.
     *
     * @return true if chunks are split by name, false otherwise.
     */
    public boolean isSplitByNameEnabled() {
        return splitByNameEnabled;
    }

    /**
     * Sets whether a face with another object or group name ({@code o} or
     * {@code g} statements) than the previous faces of a chunk starts a new
     * chunk.
     *
     * @param splitByNameEnabled true to split chunks by name, false otherwise.
     * @throws LockedException if this reader is currently reading a file.
     */
    public void setSplitByNameEnabled(final boolean splitByNameEnabled) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        this.splitByNameEnabled = splitByNameEnabled;
    }

    /**
     * Indicates if lines ({@code l}) and points ({@code p}) are read. When
     * enabled, the chunks of lines and then those of points follow those of
     * faces, and a file without faces is valid if it has lines or points.
     *
     * @return true if lines and points are read, false if they are ignored.
     */
    public boolean isLinesAndPointsEnabled() {
        return linesAndPointsEnabled;
    }

    /**
     * Sets whether lines ({@code l}) and points ({@code p}) are read. When
     * enabled, the chunks of lines and then those of points follow those of
     * faces, and a file without faces is valid if it has lines or points.
     *
     * @param linesAndPointsEnabled true to read lines and points, false to
     *                              ignore them.
     * @throws LockedException if this reader is currently reading a file.
     */
    public void setLinesAndPointsEnabled(final boolean linesAndPointsEnabled) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        this.linesAndPointsEnabled = linesAndPointsEnabled;
    }

    /**
     * Gets the number of polygon faces skipped by the last reading, either
     * because their triangulation failed or because triangulation is disabled.
     *
     * @return number of skipped faces.
     */
    public long getSkippedFaces() {
        return skippedFaces;
    }

    /**
     * Returns a list of the comments contained in the file.
     *
     * @return list of the comments contained in the file.
     */
    public List<String> getComments() {
        return Collections.unmodifiableList(comments);
    }

    /**
     * Gets collection of materials contained in the materials file associated to an
     * OBJ file.
     *
     * @return collection of material.
     */
    public Set<Material> getMaterials() {
        return materials;
    }

    /**
     * If reader is ready to start reading a file.
     * This is true once a file has been provided.
     *
     * @return true if ready to start reading a file, false otherwise.
     */
    @Override
    public boolean isReady() {
        return hasFile();
    }

    /**
     * Returns mesh format supported by this class, which is {@link GeometryFormat#OBJ}.
     *
     * @return mesh format supported by this class.
     */
    @Override
    public GeometryFormat getGeometryFormat() {
        return GeometryFormat.OBJ;
    }

    /**
     * Determines if provided file is a valid file that can be read by this
     * reader.
     *
     * @return true if file is valid, false otherwise.
     * @throws LockedException raised if this instance is already locked.
     * @throws IOException     if an I/O error occurs..
     */
    @Override
    public boolean isValidFile() throws LockedException, IOException {
        checkCanValidateFile();
        try {
            return startsWithKnownStatements();
        } finally {
            fileAccess.seek(0);
        }
    }

    /**
     * Starts the reading process of provided file.
     * This method returns a DataChunkIterator to start the iterative process to
     * read a file in small chunks of data.
     *
     * @return a reader iterator to read the file in a step-by-step process.
     * @throws LockedException       raised if this instance is already locked.
     * @throws NotReadyException     raised if this instance is not yet ready.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if file is corrupted or cannot be interpreted.
     */
    @Override
    public DataChunkIterator read() throws LockedException, NotReadyException, IOException, GeometryDataException {
        prepareReading();
        skippedFaces = 0;

        // do not leave this reader locked if file cannot be read
        readerIterator = readReleasingLockOnFailure(
                () -> new OBJReaderIterator(this));
        readerIterator.setListener(createRestartingIteratorListener());
        return readerIterator;
    }

    /**
     * Reads the file from its beginning until the first vertex with at least 3
     * numeric values is found. Blank lines and comments are skipped.
     *
     * @return true if a valid vertex is found before any unknown statement or
     * NUL character, false otherwise (including the end of the file).
     * @throws IOException if an I/O error occurs.
     */
    private boolean startsWithKnownStatements() throws IOException {
        fileAccess.seek(0);
        // discard binary files before reading lines, since a large one might be a single line
        final var head = new byte[PROBE_SIZE];
        final var length = fileAccess.read(head);
        for (var i = 0; i < length; i++) {
            if (head[i] == NUL) {
                return false;
            }
        }

        fileAccess.seek(0);
        String line;
        while ((line = TextLines.readLogicalLine(fileAccess)) != null) {
            if (line.indexOf(NUL) >= 0) {
                return false;
            }
            final var words = TextLines.split(line);
            if (words.length == 0 || words[0].startsWith(COMMENT_PREFIX)) {
                continue;
            }
            if (!KNOWN_STATEMENTS.contains(words[0])) {
                return false;
            }
            if (VERTEX_PREFIX.equals(words[0])) {
                return words.length > TRIPLET_SIZE && areNumbers(words);
            }
        }
        return false;
    }

    /**
     * Checks that the three words following the statement are numbers.
     *
     * @param words words of a vertex line, the first one being the statement.
     * @return true if the coordinates are numeric, false otherwise.
     */
    private static boolean areNumbers(final String[] words) {
        try {
            for (var i = 1; i <= TRIPLET_SIZE; i++) {
                Double.parseDouble(words[i]);
            }
            return true;
        } catch (final NumberFormatException e) {
            return false;
        }
    }

    /**
     * Internal method to set maximum number of file stream positions to be
     * cached.
     * This method is reused both in the constructor and in the setter of
     * maximum number stream positions.
     *
     * @param newMaxStreamPositions maximum number of file stream positions to be
     *                           cached.
     * @throws IllegalArgumentException if provided value is lower than 1.
     */
    private void internalSetMaxStreamPositions(final long newMaxStreamPositions) {
        if (newMaxStreamPositions < MIN_STREAM_POSITIONS) {
            throw new IllegalArgumentException();
        }

        maxStreamPositions = newMaxStreamPositions;
    }

    /**
     * Resolves the index of a vertex, texture coordinates or normal of the
     * selected corner of a face.
     *
     * @param line          line with the selected corner.
     * @param part          part of the corner: vertex, texture or normal.
     * @param declaredCount number of items of the same kind declared before the
     *                      face.
     * @return zero-based index.
     * @throws GeometryDataException if the index is zero, cannot be parsed or refers
     *                         to data that was not declared yet.
     */
    private static int resolveIndex(final OBJLine line, final int part, final long declaredCount)
            throws GeometryDataException {
        final long index;
        try {
            index = line.cornerIndex(part);
        } catch (final NumberFormatException e) {
            throw new GeometryDataException(e);
        }
        return resolveIndex(index, declaredCount);
    }

    /**
     * Resolves the index of a vertex, texture coordinates or normal as found in
     * a face of the file. Positive indices start at 1 and may refer to data
     * declared after the face, while negative indices are relative to the
     * declared data, so that -1 is the last one declared before the face.
     *
     * @param index         index as found in the file.
     * @param declaredCount number of items of the same kind declared before the
     *                      face.
     * @return zero-based index.
     * @throws GeometryDataException if the index is zero or refers to data that
     *                         was not declared yet.
     */
    private static int resolveIndex(final long index, final long declaredCount) throws GeometryDataException {
        final var resolved = index > 0 ? index - 1 : declaredCount + index;
        if (index == 0 || resolved < 0 || resolved > Integer.MAX_VALUE) {
            throw new GeometryDataException();
        }
        return (int) resolved;
    }

    /**
     * Reader iterator in charge of reading file data in small chunks.
     * Usually data is divided in chunks small enough that can be directly
     * loaded by graphical layers such as OpenGL (which has a limit of 65535
     * indices when using Vertex Buffer Objects, which increase graphical
     * performance).
     */
    private class OBJReaderIterator implements DataChunkIterator {

        /**
         * Reference to reader reading OBJ file.
         */
        private final OBJReader reader;

        /**
         * X coordinate of the latest point that has been read.
         */
        private float coordX;

        /**
         * Y coordinate of the latest point that has been read.
         */
        private float coordY;

        /**
         * Z coordinate of the latest point that has been read.
         */
        private float coordZ;

        /**
         * U texture coordinate of the latest point that has been read.
         * U coordinate refers to the horizontal axis in the texture image and
         * usually is a normalized value between 0.0 and 1.0. Larger values can
         * be used to repeat textures, negative values can be used to reverse
         * textures.
         */
        private float textureU;

        /**
         * V texture coordinate of the latest point that has been read.
         * V coordinate refers to the vertical axis in the texture image and
         * usually is a normalized value between 0.0 and 1.0. Larger values can
         * be used to repeat textures, negative values can be used to reverse
         * textures.
         */
        private float textureV;

        /**
         * X coordinate of the latest point normal that has been read.
         */
        private float nX;

        /**
         * Y coordinate of the latest point normal that has been read.
         */
        private float nY;

        /**
         * Z coordinate of the latest point normal that has been read.
         */
        private float nZ;

        /**
         * Red, green and blue components (0-255) of the vertex being read.
         */
        private final short[] vertexColor = {MAX_COLOR, MAX_COLOR, MAX_COLOR};

        /**
         * Indicates whether any vertex of the file has a color, so all chunks
         * contain colors.
         */
        private boolean colorsAvailable;

        /**
         * Indicates whether all the color components of the file are whole numbers.
         */
        private boolean wholeColors = true;

        /**
         * Indicates whether any color component of the file is larger than 1.
         */
        private boolean colorsAboveOne;

        /**
         * Vertex index in the file of the latest point that has been read.
         */
        private int vertexIndex;

        /**
         * Texture index in the file of the latest point that has been read.
         */
        private int textureIndex;

        /**
         * Normal index in the file of the latest point that has been read.
         */
        private int normalIndex;

        // coordinates for bounding box in a chunk

        /**
         * X coordinate of the minimum point forming the bounding box in a chunk
         * of data. This value will be updated while the chunk is being filled.
         */
        private float minX;

        /**
         * Y coordinate of the minimum point forming the bounding box in a chunk
         * of data. This value will be updated while the chunk is being filled.
         */
        private float minY;

        /**
         * Z coordinate of the minimum point forming the bounding box in a chunk
         * of data. This value will be updated while the chunk is being filled.
         */
        private float minZ;

        /**
         * X coordinate of the maximum point forming the bounding box in a chunk
         * of data. This value will be updated while the chunk is being filled.
         */
        private float maxX;

        /**
         * Y coordinate of the maximum point forming the bounding box in a chunk
         * of data. This value will be updated while the chunk is being filled.
         */
        private float maxY;

        /**
         * Z coordinate of the maximum point forming the bounding box in a chunk
         * of data. This value will be updated while the chunk is being filled.
         */
        private float maxZ;

        /**
         * Indicates if vertices have been read and must be added to current
         * chunk being read.
         */
        private boolean verticesAvailable;

        /**
         * Indicates if texture coordinates have been read and must be added
         * to current chunk being read.
         */
        private boolean textureAvailable;

        /**
         * Indicates if normals have been read and must be added to current
         * chunk being read.
         */
        private boolean normalsAvailable;

        /**
         * Indicates if indices have been read and must be added to current
         * chunk being read.
         */
        private boolean indicesAvailable;

        /**
         * Indicates if materials have been read and must be added to current
         * chunk being read.
         */
        private boolean materialsAvailable;

        /**
         * Number of vertices that have been read in current chunk.
         */
        private long numberOfVertices;

        /**
         * Number of texture coordinates that have been read in current chunk.
         */
        private long numberOfTextureCoords;

        /**
         * Number of normals that have been read in current chunk.
         */
        private long numberOfNormals;

        /**
         * Number of faces (i.e. polygons) that have been read in current
         * chunk.
         */
        private long numberOfFaces;

        /**
         * Number of line statements ({@code l}) of the file, if lines are
         * enabled.
         */
        private long numberOfLines;

        /**
         * Number of point statements ({@code p}) of the file, if points are
         * enabled.
         */
        private long numberOfPoints;

        /**
         * Number of statements (faces, lines and points) of the file that are
         * read as chunks.
         */
        private long totalStatements;

        /**
         * Number of statements that have been completely read in all passes.
         */
        private long statementsDone;

        /**
         * Pass of the file being read: faces, then lines and then points.
         * It is {@link #PASS_COUNT} once all passes have finished.
         */
        private int pass;

        /**
         * Number of statements that have been completely read in current pass.
         */
        private long passRead;

        /**
         * Indicates if the reading state of current pass has been restored.
         */
        private boolean passStarted;

        /**
         * State at the start of each pass, recorded by {@link #setUp()}.
         */
        private final PassStart[] passStarts = new PassStart[PASS_COUNT];

        /**
         * Line being processed by {@link #setUp()} or
         * {@link #readNextChunk()}.
         */
        private final OBJLine statementLine = new OBJLine();

        /**
         * Line of the latest declaration (vertex, texture or normal) found by
         * {@link #fetch}.
         */
        private final OBJLine declarationLine = new OBJLine();

        /**
         * Latest vertices that have been parsed.
         */
        private OBJRecordCache vertexCache;

        /**
         * Latest texture coordinates that have been parsed.
         */
        private OBJRecordCache textureCache;

        /**
         * Latest normals that have been parsed.
         */
        private OBJRecordCache normalCache;

        /**
         * Indicates whether the line or point statement of
         * {@link #statementLine} is being added to chunks. A statement that does
         * not fit in a chunk continues in the next one.
         */
        private boolean pendingStatement;

        /**
         * Index of the argument of {@link #statementLine} of the next vertex of
         * the pending statement to be added.
         */
        private int pendingNext;

        /**
         * Stream position after the pending statement.
         */
        private long pendingResume;

        /**
         * Name of the latest {@code o} statement, or null if there is none.
         */
        private String objectName;

        /**
         * Name in force (latest {@code o} or {@code g} argument), or null if
         * there is none.
         */
        private String currentName;

        /**
         * Name of the first statement added to the chunk being read.
         */
        private String chunkName;

        /**
         * Indicates if statements of the chunk being read have different names.
         */
        private boolean chunkMixed;

        /**
         * Indicates if any statement has been added to the chunk being read.
         */
        private boolean chunkHasContent;

        /**
         * Position of first vertex in the file. This is stored to reduce
         * fetching time when parsing the OBJ file.
         */
        private long firstVertexStreamPosition;

        /**
         * Indicates if first vertex position has been found.
         */
        private boolean firstVertexStreamPositionAvailable;

        /**
         * Position of first texture coordinate in the file. This is stored to
         * reduce fetching time when parsing the OBJ file.
         */
        private long firstTextureCoordStreamPosition;

        /**
         * Indicates if first texture coordinate has been found.
         */
        private boolean firstTextureCoordStreamPositionAvailable;

        /**
         * Position of first normal coordinate in the file. This is stored to
         * reduce fetching time when parsing the OBJ file.
         */
        private long firstNormalStreamPosition;

        /**
         * Indicates if first normal coordinate has been found.
         */
        private boolean firstNormalStreamPositionAvailable;

        /**
         * Position of first face (i.e. polygon) in the file. This is stored to
         * reduce fetching time when parsing the OBJ file.
         */
        private long firstFaceStreamPosition;

        /**
         * Indicates if first face has been found.
         */
        private boolean firstFaceStreamPositionAvailable;

        /**
         * Indicates location of first material in the file. This is stored to
         * reduce fetching time when parsing the OBJ file.
         */
        private long firstMaterialStreamPosition;

        /**
         * Indicates if first material has been found.
         */
        private boolean firstMaterialStreamPositionAvailable;

        /**
         * Contains position where file is currently being read.
         */
        private long currentStreamPosition;

        /**
         * Reference to the listener of this reader iterator. This listener will
         * be notified when the reading process finishes so that resources can
         * be freed.
         */
        private DataChunkIteratorListener listener;

        /**
         * Array containing vertices coordinates to be added to current chunk
         * of data.
         */
        private float[] coordsInChunkArray;

        /**
         * Array containing texture coordinates to be added to current chunk of
         * data.
         */
        private float[] textureCoordsInChunkArray;

        /**
         * Array containing normal coordinates to be added to current chunk of
         * data.
         */
        private float[] normalsInChunkArray;

        /**
         * Array containing vertex colors (RGB, 0-255) to be added to current chunk
         * of data.
         */
        private short[] colorsInChunkArray;

        /**
         * Array containing indices to be added to current chunk of data. Notice
         * that these indices are not the original indices appearing in the file.
         * Instead, they are indices referring to data in current chunk,
         * accounting for duplicate points, etc. This way, indices in a chunk
         * can be directly used to draw the chunk of data by the graphical layer.
         */
        private int[] indicesInChunkArray;

        /**
         * Map to relate the vertex, texture and normal indices of a vertex in a
         * file (all three must match) respect to the position of such vertex in
         * the chunk. It is only used when duplicate vertices are not allowed.
         */
        private final OBJCornerMap vertexKeysInChunk = new OBJCornerMap();

        /**
         * Number of vertex lines passed so far, used to resolve negative
         * (relative) vertex indices.
         */
        private long declaredVertices;

        /**
         * Number of texture coordinate lines passed so far, used to resolve
         * negative (relative) texture indices.
         */
        private long declaredTextureCoords;

        /**
         * Number of normal lines passed so far, used to resolve negative
         * (relative) normal indices.
         */
        private long declaredNormals;

        /**
         * Known vertex positions in a file.
         */
        private final StreamPositionIndex verticesStreamPositions;

        /**
         * Known texture coordinates positions in a file.
         */
        private final StreamPositionIndex textureCoordsStreamPositions;

        /**
         * Known normals coordinates positions in a file.
         */
        private final StreamPositionIndex normalsStreamPositions;

        /**
         * Number of vertices stored in chunk.
         */
        private int verticesInChunk;

        /**
         * Number of indices stored in chunk.
         */
        private int indicesInChunk;

        /**
         * Size of indices stored in chunk.
         */
        private int indicesInChunkSize;

        /**
         * Number of vertices that the arrays of vertex data of the chunk can
         * hold. Arrays start small and grow up to the maximum number of
         * vertices in a chunk.
         */
        private int verticesCapacity;

        /**
         * Reference to current material of data being read.
         */
        private OBJMaterial currentMaterial;

        /**
         * Reference to material reader in charge of reading the associated MTL
         * of file to this OBJ file.
         */
        private OBJMaterialReader materialReader;

        /**
         * Triangulator of faces, or null if triangulation is disabled.
         */
        private final FaceTriangulator faceTriangulator;

        /**
         * Constructor.
         *
         * @param reader reference to reader reading binary file.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if file data is corrupt or cannot be
         *                               understood.
         */
        OBJReaderIterator(final OBJReader reader) throws IOException, GeometryDataException {
            this.reader = reader;
            faceTriangulator = reader.triangulationEnabled ? new FaceTriangulator(reader.triangulatorMethod) : null;
            nX = nY = nZ = 1.0f;
            vertexIndex = textureIndex = normalIndex = 0;
            verticesAvailable = textureAvailable = normalsAvailable = indicesAvailable = materialsAvailable = false;
            numberOfVertices = numberOfTextureCoords = numberOfNormals = numberOfFaces = 0;
            firstVertexStreamPosition = 0;
            firstVertexStreamPositionAvailable = false;
            firstTextureCoordStreamPosition = 0;
            firstTextureCoordStreamPositionAvailable = false;
            firstNormalStreamPosition = 0;
            firstNormalStreamPositionAvailable = false;
            firstFaceStreamPosition = 0;
            firstFaceStreamPositionAvailable = false;
            firstMaterialStreamPosition = 0;
            firstMaterialStreamPositionAvailable = false;
            currentStreamPosition = 0;
            listener = null;
            coordsInChunkArray = null;
            textureCoordsInChunkArray = null;
            normalsInChunkArray = null;
            colorsInChunkArray = null;
            indicesInChunkArray = null;

            declaredVertices = declaredTextureCoords = declaredNormals = 0;

            verticesStreamPositions = new StreamPositionIndex(reader.maxStreamPositions);
            textureCoordsStreamPositions = new StreamPositionIndex(reader.maxStreamPositions);
            normalsStreamPositions = new StreamPositionIndex(reader.maxStreamPositions);

            verticesInChunk = indicesInChunk = 0;
            indicesInChunkSize = 0;
            verticesCapacity = 0;

            minX = minY = minZ = Float.MAX_VALUE;
            maxX = maxY = maxZ = -Float.MAX_VALUE;

            materialReader = null;

            setUp();
        }

        /**
         * Method to set listener of this reader iterator.
         * This listener will be notified when the reading process finishes.
         *
         * @param listener listener of this reader iterator.
         */
        public void setListener(final DataChunkIteratorListener listener) {
            this.listener = listener;
        }

        /**
         * Indicates if there is another chunk of data to be read.
         *
         * @return true if there is another chunk of data, false otherwise.
         */
        @Override
        public boolean hasNext() {
            return pass < PASS_COUNT;
        }

        /**
         * Reads and returns next chunk of data, if available.
         *
         * @return next chunk of data.
         * @throws NotAvailableException thrown if no more data is available.
         * @throws GeometryDataException if file data is corrupt or cannot be
         *                               understood.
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

            // do not leave reader locked if file cannot be read
            return readChunkReleasingLockOnFailure(this::readNextChunk);
        }

        /**
         * Fetches vertex data in the file using provided index. Index refers
         * to indices contained in OBJ file.
         *
         * @param index index corresponding to vertex being fetched.
         * @throws GeometryDataException if data is corrupted or cannot be understood.
         * @throws IOException           if an I/O error occurs.
         */
        public void fetchVertex(final long index) throws GeometryDataException, IOException {
            fetch(index, numberOfVertices, firstVertexStreamPosition, verticesStreamPositions, OBJLine.Kind.VERTEX);
        }

        /**
         * Fetches texture data in the file using provided index. Index refers
         * to indices contained in OBJ file.
         *
         * @param index index corresponding to texture being fetched.
         * @throws GeometryDataException if data is corrupted or cannot be understood.
         * @throws IOException           if an I/O error occurs.
         */
        public void fetchTexture(final long index) throws GeometryDataException, IOException {
            fetch(index, numberOfTextureCoords, firstTextureCoordStreamPosition,
                    textureCoordsStreamPositions, OBJLine.Kind.TEXTURE);
        }

        /**
         * Fetches normal data in the file using provided index. Index refers
         * to indices contained in OBJ file.
         *
         * @param index index corresponding to normal being fetched.
         * @throws GeometryDataException if data is corrupted or cannot be understood.
         * @throws IOException           if an I/O error occurs.
         */
        public void fetchNormal(final long index) throws GeometryDataException, IOException {
            fetch(index, numberOfNormals, firstNormalStreamPosition, normalsStreamPositions, OBJLine.Kind.NORMAL);
        }

        /**
         * Reads next chunk of data.
         *
         * @return next chunk of data.
         * @throws NotAvailableException if no more data is available.
         * @throws GeometryDataException if file data is corrupt or cannot be
         *                               understood.
         * @throws IOException           if an I/O error occurs.
         */
        private DataChunk readNextChunk()
                throws NotAvailableException, GeometryDataException, IOException {
            if (!passStarted) {
                startPass();
            }
            final var chunkPass = pass;
            final var passTotal = countOf(chunkPass);

            initChunkArrays();

            // reset chunk bounding box values
            minX = minY = minZ = Float.MAX_VALUE;
            maxX = maxY = maxZ = -Float.MAX_VALUE;

            chunkName = null;
            chunkMixed = false;
            chunkHasContent = false;
            if (chunkPass != PASS_FACES) {
                // chunks of lines and points have indices, no normals and
                // texture coordinates only if their statements have them
                textureAvailable = false;
                normalsAvailable = false;
                indicesAvailable = true;
            }

            final var progressStep = Math.max((long) (PROGRESS_DELTA * totalStatements), 1);

            var materialChange = false;

            try {
                while (passRead < passTotal) {

                    if (pendingStatement) {
                        // continue the statement that did not fit in previous chunk
                        final var completed = addPendingElements(chunkPass);
                        fileAccess.seek(pendingResume);
                        if (!completed) {
                            break;
                        }
                        pendingStatement = false;
                        passRead++;
                        statementsDone++;
                    } else {
                        final var faceStreamPos = fileAccess.getPosition();
                        if (!readLine(statementLine)) {
                            // unexpected end of file
                            throw new GeometryDataException();
                        }

                        // check if line corresponds to face or material, otherwise,
                        // count declared vertices, textures and normals and ignore
                        final var kind = statementLine.kind();
                        final var hasArguments = statementLine.argumentCount() > 0;
                        if (kind == OBJLine.Kind.USEMTL && hasArguments) {

                            if (indicesInChunk == 0) {
                                // chunk has no faces yet, so they will use this
                                // material
                                applyMaterial(TextLines.argumentsOf(statementLine.text(), USEMTL));
                            } else {
                                // faces already read use another material, or none
                                // if they are located before the first usemtl.
                                // Stop reading this chunk and reset position to
                                // beginning of line so that usemtl is read again
                                materialChange = true;
                                fileAccess.seek(faceStreamPos);
                                break;
                            }

                        } else if (chunkPass == PASS_FACES && kind == OBJLine.Kind.FACE && hasArguments) {

                            if (nameStartsNewChunk()) {
                                // face has another name than those of the chunk
                                fileAccess.seek(faceStreamPos);
                                break;
                            }

                            final var corners = statementLine.argumentCount();
                            // corners of the triangles of a triangulated polygon
                            List<OBJVertex> triangulated = null;
                            var triangles = 0;

                            // check that each face contains three elements to define a
                            // triangle only
                            if (corners == TRIPLET_SIZE) {
                                triangles = 1;

                            } else if (corners > TRIPLET_SIZE && faceTriangulator == null) {
                                // triangulation is disabled, so polygon is skipped
                                // or reading fails
                                if (!continueIfTriangulationError) {
                                    throw new GeometryDataException();
                                }
                                reader.skippedFaces++;
                            } else if (corners > TRIPLET_SIZE) {
                                // if instead of a triangle we have a polygon then we
                                // need to divide it into a set of triangles. A
                                // polygon whose triangulation will never fit in a
                                // chunk is rejected before triangulating it
                                if (VERTICES_PER_TRIANGLE * (corners - 2L)
                                        > reader.getEffectiveMaxVerticesInChunk()) {
                                    throw new GeometryDataException();
                                }
                                final var verticesList = getFaceValues(statementLine);
                                try {
                                    triangulated = buildTriangulatedCorners(verticesList);
                                    triangles = triangulated.size() / TRIPLET_SIZE;
                                } catch (final TriangulatorException e) {
                                    // triangulation failed for some reason, but
                                    // file reading continues if configured like that
                                    // (by default it is)
                                    if (!continueIfTriangulationError) {
                                        throw new GeometryDataException(e);
                                    }
                                    reader.skippedFaces++;
                                }
                            } else {
                                throw new GeometryDataException();
                            }


                            // a face that never fits in a chunk cannot be read
                            if ((long) triangles * VERTICES_PER_TRIANGLE
                                    > reader.getEffectiveMaxVerticesInChunk()) {
                                throw new GeometryDataException();
                            }

                            // each word corresponds to a vertex/texture/normal index,
                            // so we check if such number of indices can be added into
                            // this chunk
                            // (long arithmetic, since limit can be very large). The
                            // chunk is also closed if its indices would not fit in a
                            // Java array
                            if (((long) verticesInChunk + (long) triangles * TRIPLET_SIZE
                                    > reader.getEffectiveMaxVerticesInChunk())
                                    || ((long) indicesInChunk + (long) triangles * TRIPLET_SIZE
                                    > ChunkArrays.MAX_ARRAY_LENGTH)) {
                                // no more vertices can be added to chunk, so we reset
                                // stream to start on current face
                                fileAccess.seek(faceStreamPos);
                                break;
                            }

                            // keep current stream position for next face
                            currentStreamPosition = fileAccess.getPosition();

                            if (triangles > 0) {
                                registerName();
                            }
                            if (triangulated == null) {
                                for (var i = 0; i < triangles * TRIPLET_SIZE; i++) {
                                    addFaceElement(statementLine, i);
                                }
                            } else {
                                for (final var corner : triangulated) {
                                    addFaceElement(corner);
                                }
                            }
                            // reset face stream position
                            fileAccess.seek(currentStreamPosition);
                            passRead++;
                            statementsDone++;
                        } else if (chunkPass != PASS_FACES && hasArguments
                                && kind == (chunkPass == PASS_LINES ? OBJLine.Kind.LINE : OBJLine.Kind.POINT)) {

                            if (nameStartsNewChunk()) {
                                // statement has another name than those of the chunk
                                fileAccess.seek(faceStreamPos);
                                break;
                            }

                            if (chunkPass == PASS_LINES && (statementLine.argumentCount() < MIN_LINE_VERTICES
                                    || reader.getEffectiveMaxVerticesInChunk() < MIN_LINE_VERTICES)) {
                                // a line needs two vertices to form a segment, and
                                // a chunk must be able to hold them
                                throw new GeometryDataException();
                            }
                            pendingStatement = true;
                            pendingNext = 0;
                            pendingResume = fileAccess.getPosition();
                            // added at the start of next iteration
                            continue;
                        } else {
                            countDeclaration(statementLine);
                        }
                    }

                    // compute progress
                    if (reader.listener != null && (statementsDone % progressStep) == 0) {
                        reader.listener.onReadProgressChange(reader,
                                (float) statementsDone / (float) totalStatements);
                    }
                }
            } catch (final NumberFormatException e) {
                throw new GeometryDataException(e);
            }

            // trim arrays to store only needed data
            trimArrays();

            // Instantiate DataChunk with chunk arrays
            final var dataChunk = new DataChunk();

            if (verticesAvailable) {
                dataChunk.setVerticesCoordinatesData(coordsInChunkArray);
                dataChunk.setMinX(minX);
                dataChunk.setMinY(minY);
                dataChunk.setMinZ(minZ);
                dataChunk.setMaxX(maxX);
                dataChunk.setMaxY(maxY);
                dataChunk.setMaxZ(maxZ);
            } else {
                // so it can be garbage collected
                coordsInChunkArray = null;
            }

            if (colorsInChunkArray != null) {
                dataChunk.setColorData(colorsInChunkArray);
            }

            if (textureAvailable) {
                dataChunk.setTextureCoordinatesData(textureCoordsInChunkArray);
            } else {
                // so it can be garbage collected
                textureCoordsInChunkArray = null;
            }

            if (currentMaterial != null) {
                dataChunk.setMaterial(currentMaterial);
            }

            if (chunkHasContent && !chunkMixed && chunkName != null) {
                dataChunk.setName(chunkName);
            }

            if (chunkPass == PASS_LINES) {
                dataChunk.setPrimitiveType(PrimitiveType.LINES);
            } else if (chunkPass == PASS_POINTS) {
                dataChunk.setPrimitiveType(PrimitiveType.POINTS);
            }

            if (materialChange) {
                currentMaterial = null;
            }

            if (indicesAvailable) {
                dataChunk.setIndicesData(indicesInChunkArray);
            } else {
                // so it can be garbage collected
                indicesInChunkArray = null;
            }

            if (normalsAvailable) {
                dataChunk.setNormalsData(normalsInChunkArray);
            } else {
                // so it can be garbage collected
                normalsInChunkArray = null;
            }

            if (passRead >= passTotal) {
                // pass finished, so next one (if any) starts in next chunk
                passRead = 0;
                passStarted = false;
                do {
                    pass++;
                } while (pass < PASS_COUNT && countOf(pass) == 0);
            }

            if (!hasNext() && listener != null) {
                // notify iterator finished
                listener.onIteratorFinished(this);
            }

            // if no more chunks are available, then close input file access
            if (!hasNext()) {
                fileAccess.close();
            }

            return dataChunk;
        }

        /**
         * Fetches data of a given kind (vertex, texture coordinate or normal) in
         * the file using provided index. Index refers to indices contained in
         * OBJ file. The declaration that is found is left in
         * {@link #declarationLine}.
         *
         * @param index                index of the data being fetched.
         * @param count                number of items of this kind in the file.
         * @param firstStreamPosition  stream position of the first item of this
         *                             kind.
         * @param positions            cache of stream positions for this kind.
         * @param kind                 kind of line of this data.
         * @throws GeometryDataException if data is corrupted or cannot be understood.
         * @throws IOException           if an I/O error occurs.
         */
        private void fetch(final long index, final long count, final long firstStreamPosition,
                           final StreamPositionIndex positions, final OBJLine.Kind kind)
                throws GeometryDataException, IOException {
            if (index >= count) {
                throw new GeometryDataException();
            }

            var startStreamPos = firstStreamPosition;
            var startIndex = 0L;

            if (positions.find(index)) {
                // closest known item before or equal to index
                startIndex = positions.getFoundItem();
                startStreamPos = positions.getFoundPosition();
            }

            // if we need to read next item, don't do anything, otherwise
            // move to next item located further on the stream. For previous
            // indices, start from beginning
            if (fileAccess.getPosition() != startStreamPos) {
                fileAccess.seek(startStreamPos);
            }

            // read from stream until the line of the desired item
            for (var i = startIndex; i <= index; i++) {

                // when traversing stream of data until reaching desired
                // index, we add all positions into maps
                while (true) {
                    final var streamPosition = fileAccess.getPosition();
                    if (!readLine(declarationLine)) {
                        // unexpected end
                        throw new GeometryDataException();
                    }

                    if (declarationLine.kind() == kind && declarationLine.argumentCount() > 0) {
                        // line contains data of this kind, so we store
                        // stream position and exit while loop
                        positions.add(i, streamPosition);
                        break;
                    }
                }
            }
        }

        /**
         * Reads the logical line at current stream position.
         *
         * @param line line where it is stored.
         * @return false if the end of the file had been reached, true otherwise.
         * @throws IOException if an I/O error occurs.
         */
        private boolean readLine(final OBJLine line) throws IOException {
            if (!fileAccess.readLineInto(line.start())) {
                return false;
            }
            var continued = line.append();
            while (continued && fileAccess.readLineInto(line.input())) {
                continued = line.append();
            }
            line.split();
            return true;
        }

        /**
         * Internal method to decompose an array of vertices forming a polygon
         * in a set of arrays of vertices corresponding to triangles after
         * triangulation of the polygon. This method is used to triangulate
         * polygons with more than 3 vertices contained in the file.
         *
         * @param vertices list of vertices forming a polygon to be triangulated.
         * @return the vertices of the triangles forming the polygon after the
         * triangulation, in triangulator output order, three for each triangle.
         * @throws TriangulatorException if triangulation fails (because polygon
         *                               is degenerate or contains invalid values such as NaN or infinity).
         */
        private List<OBJVertex> buildTriangulatedCorners(final List<OBJVertex> vertices)
                throws TriangulatorException {
            final var polygonVertices = new ArrayList<Point3D>(vertices.size());
            for (final var v : vertices) {
                if (v.getVertex() == null) {
                    throw new TriangulatorException();
                }
                polygonVertices.add(v.getVertex());
            }
            final var indices = faceTriangulator.triangulate(polygonVertices);

            final var result = new ArrayList<OBJVertex>(indices.size() * Triangle3D.NUM_VERTICES);
            for (final var triangleIndices : indices) {
                for (var i = 0; i < Triangle3D.NUM_VERTICES; i++) {
                    result.add(vertices.get(triangleIndices[i]));
                }
            }

            return result;
        }

        /**
         * This method reads a line containing face (i.e. polygon) indices of
         * vertices and fetches those vertices coordinates and associated data
         * such as texture coordinates or normal coordinates.
         *
         * @param line face line, whose arguments are the vertex indices forming
         *             a polygon. Note that indices refer to the values contained
         *             in OBJ file, not the indices in the chunk of data.
         * @return a list of vertices forming a face (i.e, polygon).
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if reading fails because data is corrupted or
         *                               cannot be interpreted.
         */
        private List<OBJVertex> getFaceValues(final OBJLine line) throws IOException, GeometryDataException {

            OBJVertex tmpVertex;
            Point3D point;
            final var corners = line.argumentCount();
            final var vertices = new ArrayList<OBJVertex>(corners);

            // keep current stream position for next face
            final var tempPosition = fileAccess.getPosition();

            for (var i = 0; i < corners; i++) {
                tmpVertex = new OBJVertex();
                point = Point3D.create();
                tmpVertex.setVertex(point);

                line.selectCorner(i);

                if (line.hasCornerIndex(0)) {
                    final var index = resolveIndex(line, 0, declaredVertices);
                    tmpVertex.setVertexIndex(index + 1);
                    fetchVertex(index);

                    setPointCoordinates(point);
                }
                if (line.hasCornerIndex(1)) {
                    tmpVertex.setTextureIndex(resolveIndex(line, 1, declaredTextureCoords) + 1);
                }
                if (line.hasCornerIndex(2)) {
                    tmpVertex.setNormalIndex(resolveIndex(line, 2, declaredNormals) + 1);
                }

                vertices.add(tmpVertex);
            }

            fileAccess.seek(tempPosition);
            return vertices;
        }

        /**
         * Sets the coordinates of a point of a polygon from the latest vertex
         * declaration that has been fetched.
         *
         * @param point point to be set.
         * @throws GeometryDataException if coordinates are corrupted or cannot
         *                               be understood.
         */
        private void setPointCoordinates(final Point3D point) throws GeometryDataException {
            final var length = declarationLine.argumentCount();
            if (length < TRIPLET_SIZE) {
                // unsupported length
                throw new GeometryDataException();
            }
            try {
                if (length == HOMOGENEOUS_SIZE) {
                    point.setHomogeneousCoordinates(
                            declarationLine.parseDouble(0),
                            declarationLine.parseDouble(1),
                            declarationLine.parseDouble(2),
                            declarationLine.parseDouble(W_INDEX));
                } else {
                    point.setInhomogeneousCoordinates(
                            declarationLine.parseDouble(0),
                            declarationLine.parseDouble(1),
                            declarationLine.parseDouble(2));
                }
            } catch (final NumberFormatException e) {
                // some vertex coordinate value could not be parsed
                throw new GeometryDataException(e);
            }
        }

        /**
         * Initializes arrays forming current chunk of data.
         */
        private void initChunkArrays() {
            final var capacity = ChunkArrays.initialCapacity(reader.getEffectiveMaxVerticesInChunk());
            coordsInChunkArray = new float[capacity * TRIPLET_SIZE];
            textureCoordsInChunkArray = new float[capacity * 2];
            normalsInChunkArray = new float[capacity * TRIPLET_SIZE];
            indicesInChunkArray = new int[capacity];
            colorsInChunkArray = colorsAvailable ? new short[capacity * COLOR_COMPONENTS] : null;

            verticesInChunk = 0;
            indicesInChunk = 0;
            indicesInChunkSize = capacity;
            verticesCapacity = capacity;

            vertexKeysInChunk.clear();
        }

        /**
         * Adds to the current chunk the element of a face (i.e. a vertex of a
         * triangle) given as {@code v/vt/vn}, where {@code vt} and {@code vn} are
         * optional. Indices can be relative (negative) to the number of vertices,
         * textures or normals declared before the face. When duplicate vertices
         * are not allowed, an existing vertex of the chunk is reused only if its
         * vertex, texture and normal indices all match.
         *
         * @param line     line containing the element.
         * @param argument index of the argument of the line with the element.
         * @throws GeometryDataException if data is corrupted or cannot be understood.
         * @throws IOException           if an I/O error occurs.
         */
        private void addFaceElement(final OBJLine line, final int argument)
                throws GeometryDataException, IOException {
            // the element can be of the form v/vt/vn, where v stands for vertex
            // index, vt for texture index and vn for normal index, and where vt
            // and vn are optional
            line.selectCorner(argument);
            final var hasVertex = line.hasCornerIndex(0);
            final var hasTexture = line.hasCornerIndex(1);
            final var hasNormal = pass == PASS_FACES && line.hasCornerIndex(2);

            vertexIndex = hasVertex ? resolveIndex(line, 0, declaredVertices) : -1;
            textureIndex = hasTexture ? resolveIndex(line, 1, declaredTextureCoords) : -1;
            normalIndex = hasNormal ? resolveIndex(line, 2, declaredNormals) : -1;

            addVertexToChunk(hasVertex, hasTexture, hasNormal);
        }

        /**
         * Adds to the current chunk a vertex of a triangle obtained by the
         * triangulation of a polygon.
         *
         * @param corner vertex of the polygon.
         * @throws GeometryDataException if data is corrupted or cannot be understood.
         * @throws IOException           if an I/O error occurs.
         */
        private void addFaceElement(final OBJVertex corner) throws GeometryDataException, IOException {
            final var hasVertex = corner.isVertexIndexAvailable();
            final var hasTexture = corner.isTextureIndexAvailable();
            final var hasNormal = pass == PASS_FACES && corner.isNormalIndexAvailable();

            vertexIndex = hasVertex ? resolveIndex(corner.getVertexIndex(), declaredVertices) : -1;
            textureIndex = hasTexture ? resolveIndex(corner.getTextureIndex(), declaredTextureCoords) : -1;
            normalIndex = hasNormal ? resolveIndex(corner.getNormalIndex(), declaredNormals) : -1;

            addVertexToChunk(hasVertex, hasTexture, hasNormal);
        }

        /**
         * Adds to the current chunk the vertex given by {@link #vertexIndex},
         * {@link #textureIndex} and {@link #normalIndex}.
         *
         * @param hasVertex  true if the element has a vertex index.
         * @param hasTexture true if the element has a texture index.
         * @param hasNormal  true if the element has a normal index.
         * @throws GeometryDataException if data is corrupted or cannot be understood.
         * @throws IOException           if an I/O error occurs.
         */
        private void addVertexToChunk(final boolean hasVertex, final boolean hasTexture, final boolean hasNormal)
                throws GeometryDataException, IOException {
            indicesAvailable |= hasVertex;
            textureAvailable |= hasTexture;
            normalsAvailable |= hasNormal;

            if (!reader.allowDuplicateVerticesInChunk) {
                final var existing = vertexKeysInChunk.get(vertexIndex, textureIndex, normalIndex);
                if (existing >= 0) {
                    addExistingVertexToChunk(existing);
                    return;
                }
            }

            // data not given by the face must not keep the values of the
            // previous vertex
            if (hasVertex) {
                readVertex();
            } else {
                coordX = coordY = coordZ = 0.0f;
                Arrays.fill(vertexColor, MAX_COLOR);
            }
            if (hasTexture) {
                readTexture();
            } else {
                textureU = textureV = 0.0f;
            }
            if (hasNormal) {
                readNormal();
            } else {
                nX = nY = nZ = 1.0f;
            }
            addNewVertexDataToChunk();
        }

        /**
         * Reads the coordinates of the vertex whose index is {@link #vertexIndex},
         * from the cache or from the file.
         *
         * @throws GeometryDataException if data is corrupted or cannot be understood.
         * @throws IOException           if an I/O error occurs.
         */
        private void readVertex() throws GeometryDataException, IOException {
            var pos = vertexCache.find(vertexIndex);
            final var values = vertexCache.values();
            if (pos >= 0) {
                coordX = values[pos];
                coordY = values[pos + 1];
                coordZ = values[pos + 2];
                if (colorsAvailable) {
                    for (var i = 0; i < COLOR_COMPONENTS; i++) {
                        vertexColor[i] = (short) values[pos + COLOR_INDEX + i];
                    }
                } else {
                    Arrays.fill(vertexColor, MAX_COLOR);
                }
                return;
            }

            fetchVertex(vertexIndex);
            parseVertex();

            pos = vertexCache.put(vertexIndex);
            values[pos] = coordX;
            values[pos + 1] = coordY;
            values[pos + 2] = coordZ;
            if (colorsAvailable) {
                for (var i = 0; i < COLOR_COMPONENTS; i++) {
                    values[pos + COLOR_INDEX + i] = vertexColor[i];
                }
            }
        }

        /**
         * Parses the coordinates and color of the vertex declaration that has
         * been fetched.
         *
         * @throws GeometryDataException if the declaration has an unsupported
         *                               length.
         * @throws NumberFormatException if a value is not a number.
         */
        private void parseVertex() throws GeometryDataException {
            final var length = declarationLine.argumentCount();
            Arrays.fill(vertexColor, MAX_COLOR);
            if (length >= COLORED_VERTEX_SIZE) {
                // coordinates x, y, z followed by color r, g, b
                coordX = declarationLine.parseFloat(0);
                coordY = declarationLine.parseFloat(1);
                coordZ = declarationLine.parseFloat(2);
                final var scale = colorsAreBytes() ? 1 : MAX_COLOR;
                for (var i = 0; i < COLOR_COMPONENTS; i++) {
                    final var value = Math.round(declarationLine.parseFloat(COLOR_INDEX + i) * scale);
                    vertexColor[i] = (short) Math.clamp(value, 0, MAX_COLOR);
                }
            } else if (length == HOMOGENEOUS_SIZE) {
                // homogeneous coordinates x, y, z, w
                final var w = declarationLine.parseFloat(W_INDEX);
                coordX = declarationLine.parseFloat(0) / w;
                coordY = declarationLine.parseFloat(1) / w;
                coordZ = declarationLine.parseFloat(2) / w;
            } else if (length >= TRIPLET_SIZE) {
                // inhomogeneous coordinates x, y, z
                coordX = declarationLine.parseFloat(0);
                coordY = declarationLine.parseFloat(1);
                coordZ = declarationLine.parseFloat(2);
            } else {
                // unsupported length
                throw new GeometryDataException();
            }
        }

        /**
         * Indicates whether the colors of the file are in the range 0-255 instead of 0-1. The format does not define
         * it, so it is decided for the whole file: colors are in the range 0-255 when all the components are whole
         * numbers and any of them is larger than 1. Hence, floating point colors slightly above 1 are still in the
         * range 0-1.
         *
         * @return true if colors are in the range 0-255, false if they are in the range 0-1.
         */
        private boolean colorsAreBytes() {
            return wholeColors && colorsAboveOne;
        }

        /**
         * Updates what is known about the range of the colors of the file. Nothing else is checked once a component
         * that is not a whole number has been found.
         *
         * @param line vertex line with coordinates followed by a color.
         */
        private void updateColorScale(final OBJLine line) {
            for (var i = COLOR_INDEX; i < COLORED_VERTEX_SIZE && wholeColors; i++) {
                try {
                    final var value = line.parseFloat(i);
                    wholeColors = value == Math.rint(value);
                    colorsAboveOne |= value > 1.0f;
                } catch (final NumberFormatException e) {
                    // reading fails later, only if the vertex is used by any face
                    wholeColors = false;
                }
            }
        }

        /**
         * Reads the coordinates of the texture whose index is {@link #textureIndex},
         * from the cache or from the file.
         *
         * @throws GeometryDataException if data is corrupted or cannot be understood.
         * @throws IOException           if an I/O error occurs.
         */
        private void readTexture() throws GeometryDataException, IOException {
            var pos = textureCache.find(textureIndex);
            final var values = textureCache.values();
            if (pos >= 0) {
                textureU = values[pos];
                textureV = values[pos + 1];
                return;
            }

            fetchTexture(textureIndex);
            parseTexture();

            pos = textureCache.put(textureIndex);
            values[pos] = textureU;
            values[pos + 1] = textureV;
        }

        /**
         * Parses the texture coordinates of the declaration that has been
         * fetched.
         *
         * @throws GeometryDataException if the declaration has an unsupported
         *                               length.
         * @throws NumberFormatException if a value is not a number.
         */
        private void parseTexture() throws GeometryDataException {
            // texture coordinates are either u, v or u, v, w
            final var length = declarationLine.argumentCount();
            if (length == TRIPLET_SIZE) {
                // homogeneous coordinates u, v, w
                final var w = declarationLine.parseFloat(2);

                textureU = declarationLine.parseFloat(0) / w;
                textureV = declarationLine.parseFloat(1) / w;
                if (Math.abs(w) < Float.MIN_VALUE || Float.isInfinite(textureU)
                        || Float.isNaN(textureU) || Float.isInfinite(textureV)
                        || Float.isNaN(textureV)) {
                    textureU = declarationLine.parseFloat(0);
                    textureV = declarationLine.parseFloat(1);
                }
            } else if (length >= 2) {
                // inhomogeneous coordinates u, v
                textureU = declarationLine.parseFloat(0);
                textureV = declarationLine.parseFloat(1);
            } else {
                // unsupported length
                throw new GeometryDataException();
            }
        }

        /**
         * Reads the coordinates of the normal whose index is {@link #normalIndex},
         * from the cache or from the file.
         *
         * @throws GeometryDataException if data is corrupted or cannot be understood.
         * @throws IOException           if an I/O error occurs.
         */
        private void readNormal() throws GeometryDataException, IOException {
            var pos = normalCache.find(normalIndex);
            final var values = normalCache.values();
            if (pos >= 0) {
                nX = values[pos];
                nY = values[pos + 1];
                nZ = values[pos + 2];
                return;
            }

            fetchNormal(normalIndex);
            if (declarationLine.argumentCount() != TRIPLET_SIZE) {
                // unsupported length
                throw new GeometryDataException();
            }
            nX = declarationLine.parseFloat(0);
            nY = declarationLine.parseFloat(1);
            nZ = declarationLine.parseFloat(2);

            pos = normalCache.put(normalIndex);
            values[pos] = nX;
            values[pos + 1] = nY;
            values[pos + 2] = nZ;
        }

        /**
         * Counts a line as a declared vertex, texture coordinate or normal if it
         * is one, so that negative (relative) indices of the following faces
         * can be resolved. Object and group statements update the name in force.
         *
         * @param line logical line that has just been passed.
         */
        private void countDeclaration(final OBJLine line) {
            final var kind = line.kind();
            final var hasArguments = line.argumentCount() > 0;
            if (kind == OBJLine.Kind.VERTEX && hasArguments) {
                declaredVertices++;
            } else if (kind == OBJLine.Kind.TEXTURE && hasArguments) {
                declaredTextureCoords++;
            } else if (kind == OBJLine.Kind.NORMAL && hasArguments) {
                declaredNormals++;
            } else {
                updateName(line);
            }
        }

        /**
         * Updates the name in force if the line is an {@code o} or {@code g}
         * statement. A {@code g} statement without arguments goes back to the
         * name of the latest {@code o} statement, or to no name.
         *
         * @param line logical line of the file.
         */
        private void updateName(final OBJLine line) {
            if (line.kind() == OBJLine.Kind.OBJECT) {
                objectName = TextLines.argumentsOf(line.text(), OBJECT_PREFIX);
                currentName = objectName;
            } else if (line.kind() == OBJLine.Kind.GROUP) {
                final var groupName = TextLines.argumentsOf(line.text(), GROUP_PREFIX);
                currentName = groupName != null ? groupName : objectName;
            }
        }

        /**
         * Gets the number of statements of a pass.
         *
         * @param statementsPass pass to be checked.
         * @return number of faces, lines or points.
         */
        private long countOf(final int statementsPass) {
            return switch (statementsPass) {
                case PASS_FACES -> numberOfFaces;
                case PASS_LINES -> numberOfLines;
                default -> numberOfPoints;
            };
        }

        /**
         * Restores the state recorded by {@link #setUp()} for current pass:
         * stream position, counts used by relative indices, material and names.
         *
         * @throws IOException if an I/O error occurs.
         */
        private void startPass() throws IOException {
            final var start = passStarts[pass];
            fileAccess.seek(start.position());
            declaredVertices = start.vertices();
            declaredTextureCoords = start.textures();
            declaredNormals = start.normals();
            objectName = start.objectName();
            currentName = start.name();
            applyMaterial(start.material());
            pendingStatement = false;
            passStarted = true;
        }

        /**
         * Sets the material in force, searching it in the material library.
         *
         * @param materialName name of the material, empty if there is none.
         */
        private void applyMaterial(final String materialName) {
            currentMaterial = null;
            if (materialReader != null && !materialName.isEmpty()) {
                currentMaterial = materialReader.getMaterialByName(materialName);
            }
        }

        /**
         * Indicates if a statement with the name in force must start a new chunk
         * because chunks are split by name and it differs from the chunk's.
         *
         * @return true if a new chunk must be started.
         */
        private boolean nameStartsNewChunk() {
            return reader.splitByNameEnabled && chunkHasContent && !Objects.equals(chunkName, currentName);
        }

        /**
         * Registers the name in force as the one of a statement that is added
         * to the chunk being read.
         */
        private void registerName() {
            if (!chunkHasContent) {
                chunkName = currentName;
                chunkHasContent = true;
            } else if (!Objects.equals(chunkName, currentName)) {
                chunkMixed = true;
            }
        }

        /**
         * Adds to current chunk the vertices of the pending line or point
         * statement, until it is completed or the chunk is full. A polyline of
         * n vertices becomes n - 1 segments, and a statement that does not fit
         * continues in the next chunk from the vertex where it stopped.
         *
         * @param chunkPass pass being read (lines or points).
         * @return true if the statement is completed, false if the chunk is
         * full.
         * @throws GeometryDataException if data is corrupted or cannot be understood.
         * @throws IOException           if an I/O error occurs.
         */
        private boolean addPendingElements(final int chunkPass) throws GeometryDataException, IOException {
            final var verticesPerPrimitive = chunkPass == PASS_LINES ? MIN_LINE_VERTICES : 1;
            final var count = statementLine.argumentCount();
            final var last = chunkPass == PASS_LINES ? count - 1 : count;
            while (pendingNext < last) {
                if ((long) verticesInChunk + verticesPerPrimitive > reader.getEffectiveMaxVerticesInChunk()
                        || (long) indicesInChunk + verticesPerPrimitive > ChunkArrays.MAX_ARRAY_LENGTH) {
                    return false;
                }
                registerName();
                for (var i = 0; i < verticesPerPrimitive; i++) {
                    final var argument = pendingNext + i;
                    if (statementLine.argumentStartsWith(argument, INDEX_SEPARATOR)) {
                        // the vertex index is mandatory
                        throw new GeometryDataException();
                    }
                    addFaceElement(statementLine, argument);
                }
                pendingNext++;
            }
            return true;
        }

        /**
         * Adds data of last vertex being read to current chunk of data as a
         * new vertex.
         *
         * @throws GeometryDataException if arrays cannot grow any more.
         */
        private void addNewVertexDataToChunk() throws GeometryDataException {
            if (verticesInChunk >= verticesCapacity) {
                increaseVertexArraysSize();
            }
            var pos = TRIPLET_SIZE * verticesInChunk;
            var textPos = 2 * verticesInChunk;

            coordsInChunkArray[pos] = coordX;
            normalsInChunkArray[pos] = nX;
            textureCoordsInChunkArray[textPos] = textureU;

            pos++;
            textPos++;

            coordsInChunkArray[pos] = coordY;
            normalsInChunkArray[pos] = nY;
            textureCoordsInChunkArray[textPos] = textureV;

            pos++;

            coordsInChunkArray[pos] = coordZ;
            normalsInChunkArray[pos] = nZ;

            if (colorsInChunkArray != null) {
                System.arraycopy(vertexColor, 0, colorsInChunkArray, COLOR_COMPONENTS * verticesInChunk,
                        COLOR_COMPONENTS);
            }

            // update bounding box values
            if (coordX < minX) {
                minX = coordX;
            }
            if (coordY < minY) {
                minY = coordY;
            }
            if (coordZ < minZ) {
                minZ = coordZ;
            }

            if (coordX > maxX) {
                maxX = coordX;
            }
            if (coordY > maxY) {
                maxY = coordY;
            }
            if (coordZ > maxZ) {
                maxZ = coordZ;
            }

            // if arrays of indices become full, we need to resize them
            if (indicesInChunk >= indicesInChunkSize) {
                increaseIndicesArraySize();
            }
            indicesInChunkArray[indicesInChunk] = verticesInChunk;
            // store original indices in a map, so we can search vertices of the
            // chunk by the original indices of vertex, texture and normal
            if (!reader.allowDuplicateVerticesInChunk) {
                vertexKeysInChunk.put(vertexIndex, textureIndex, normalIndex, verticesInChunk);
            }

            verticesInChunk++;
            indicesInChunk++;
        }

        /**
         * Adds index to current chunk of data referring to a previously
         * existing vertex in the chunk.
         *
         * @param existingIndex index of vertex that already exists in the chunk.
         * @throws GeometryDataException if arrays cannot grow any more.
         */
        private void addExistingVertexToChunk(final int existingIndex) throws GeometryDataException {
            // if arrays of indices become full, we need to resize them
            if (indicesInChunk >= indicesInChunkSize) {
                increaseIndicesArraySize();
            }
            indicesInChunkArray[indicesInChunk] = existingIndex;

            indicesInChunk++;
        }

        /**
         * Increases size of the array of indices. This method is called when
         * needed.
         *
         * @throws GeometryDataException if the array would exceed the maximum length
         *                         of Java arrays.
         */
        private void increaseIndicesArraySize() throws GeometryDataException {
            indicesInChunkSize = ChunkArrays.grow(indicesInChunkSize, (long) indicesInChunk + 1,
                    ChunkArrays.MAX_ARRAY_LENGTH);
            indicesInChunkArray = Arrays.copyOf(indicesInChunkArray, indicesInChunkSize);
        }

        /**
         * Increases size of the arrays of vertex data (coordinates, textures,
         * normals and colors) together. This method is called when a vertex
         * does not fit in the current arrays.
         *
         * @throws GeometryDataException if the maximum number of vertices in a chunk
         *                         would be exceeded.
         */
        private void increaseVertexArraysSize() throws GeometryDataException {
            verticesCapacity = ChunkArrays.grow(verticesCapacity, (long) verticesInChunk + 1,
                    reader.getEffectiveMaxVerticesInChunk());
            coordsInChunkArray = Arrays.copyOf(coordsInChunkArray, verticesCapacity * TRIPLET_SIZE);
            textureCoordsInChunkArray = Arrays.copyOf(textureCoordsInChunkArray, verticesCapacity * 2);
            normalsInChunkArray = Arrays.copyOf(normalsInChunkArray, verticesCapacity * TRIPLET_SIZE);
            if (colorsInChunkArray != null) {
                colorsInChunkArray = Arrays.copyOf(colorsInChunkArray, verticesCapacity * COLOR_COMPONENTS);
            }
        }

        /**
         * Trims arrays of data to reduce size of arrays to fit chunk data. This
         * method is called just before copying data to chunk being returned.
         */
        private void trimArrays() {
            if (verticesInChunk > 0) {
                final var elems = verticesInChunk * 3;
                final var textElems = verticesInChunk * 2;

                final var newCoordsInChunkArray = new float[elems];
                final var newTextureCoordsInChunkArray = new float[textElems];
                final var newNormalsInChunkArray = new float[elems];
                if (colorsInChunkArray != null) {
                    final var newColorsInChunkArray = new short[verticesInChunk * COLOR_COMPONENTS];
                    System.arraycopy(colorsInChunkArray, 0, newColorsInChunkArray, 0, newColorsInChunkArray.length);
                    colorsInChunkArray = newColorsInChunkArray;
                }

                // copy contents of old arrays
                System.arraycopy(coordsInChunkArray, 0, newCoordsInChunkArray, 0, elems);
                System.arraycopy(textureCoordsInChunkArray, 0, newTextureCoordsInChunkArray, 0,
                        textElems);
                System.arraycopy(normalsInChunkArray, 0, newNormalsInChunkArray, 0, elems);

                // set new arrays
                coordsInChunkArray = newCoordsInChunkArray;
                textureCoordsInChunkArray = newTextureCoordsInChunkArray;
                normalsInChunkArray = newNormalsInChunkArray;
            } else {
                // allow garbage collection
                coordsInChunkArray = null;
                textureCoordsInChunkArray = null;
                normalsInChunkArray = null;
                colorsInChunkArray = null;
            }

            if (indicesInChunk > 0) {
                final var newIndicesInChunkArray = new int[indicesInChunk];
                System.arraycopy(indicesInChunkArray, 0, newIndicesInChunkArray, 0, indicesInChunk);

                // set new array
                indicesInChunkArray = newIndicesInChunkArray;
            } else {
                // allow garbage collection
                indicesInChunkArray = null;
            }
        }

        /**
         * Setups reader iterator. This method is called when constructing
         * this iterator.
         *
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if data is corrupted or cannot be understood.
         */
        private void setUp() throws IOException, GeometryDataException {
            numberOfVertices = numberOfTextureCoords = numberOfNormals = numberOfFaces = 0;

            numberOfLines = numberOfPoints = 0;

            // state when the first material and the first face are found
            PassStart materialStart = null;
            PassStart faceStart = null;
            var scanMaterial = "";
            objectName = null;
            currentName = null;

            while (true) {
                final var streamPosition = fileAccess.getPosition();
                if (!readLine(statementLine)) {
                    break;
                }

                final var kind = statementLine.kind();
                final var hasArguments = statementLine.argumentCount() > 0;

                if (kind == OBJLine.Kind.COMMENT) {
                    // line is a comment, so we should add it to the list of
                    // comments
                    reader.comments.add(statementLine.text().strip().substring(COMMENT_PREFIX.length()).trim());
                } else if (kind == OBJLine.Kind.TEXTURE && hasArguments) {
                    // line contains texture coordinates, so we keep its stream
                    // position and indicate that chunks will contain texture
                    // coordinates
                    if (!firstTextureCoordStreamPositionAvailable) {
                        firstTextureCoordStreamPosition = streamPosition;
                        firstTextureCoordStreamPositionAvailable = true;
                        textureAvailable = true;
                    }
                    textureCoordsStreamPositions.add(numberOfTextureCoords, streamPosition);
                    numberOfTextureCoords++;
                } else if (kind == OBJLine.Kind.NORMAL && hasArguments) {
                    // line contains normal, so we keep its stream position and
                    // indicate that chunks will contain normals
                    if (!firstNormalStreamPositionAvailable) {
                        firstNormalStreamPosition = streamPosition;
                        firstNormalStreamPositionAvailable = true;
                        normalsAvailable = true;
                    }
                    normalsStreamPositions.add(numberOfNormals, streamPosition);
                    numberOfNormals++;
                } else if (kind == OBJLine.Kind.VERTEX && hasArguments) {
                    // line contains vertex coordinates, so we keep its stream
                    // position and indicate that chunks will contain vertex
                    // coordinates
                    if (!firstVertexStreamPositionAvailable) {
                        firstVertexStreamPosition = streamPosition;
                        firstVertexStreamPositionAvailable = true;
                        verticesAvailable = true;
                    }
                    verticesStreamPositions.add(numberOfVertices, streamPosition);
                    numberOfVertices++;
                    if (statementLine.argumentCount() >= COLORED_VERTEX_SIZE) {
                        colorsAvailable = true;
                        updateColorScale(statementLine);
                    }
                } else if (kind == OBJLine.Kind.FACE && hasArguments) {
                    // line contains face definition, so we keep its stream
                    // position and indicate that chunks will contain indices
                    if (!firstFaceStreamPositionAvailable) {
                        firstFaceStreamPosition = streamPosition;
                        firstFaceStreamPositionAvailable = true;
                        indicesAvailable = true;
                        faceStart = snapshotStart(streamPosition, scanMaterial);
                    }

                    numberOfFaces++;

                } else if (kind == OBJLine.Kind.MTLLIB && hasArguments) {
                    // a material library is found
                    final var path = TextLines.argumentsOf(statementLine.text(), MTLLIB);
                    if (reader.listener instanceof final OBJReaderListener readerListener) {
                        materialReader = readerListener.onMaterialReaderRequested(reader, path);
                    } else {
                        materialReader = new OBJMaterialReader(
                                WriterHooks.resolveMaterialLibrary(reader.file, path));
                    }

                    // now read library of materials
                    try {
                        if (materialReader != null) {
                            reader.materials = materialReader.read();
                            // to release file resources
                            materialReader.close();
                        }
                    } catch (final GeometryDataException e) {
                        throw e;
                    } catch (final Exception e) {
                        throw new GeometryDataException(e);
                    }

                } else if (kind == OBJLine.Kind.USEMTL && hasArguments) {
                    if (!firstMaterialStreamPositionAvailable) {
                        firstMaterialStreamPositionAvailable = true;
                        firstMaterialStreamPosition = streamPosition;
                        materialsAvailable = true;
                        materialStart = snapshotStart(streamPosition, scanMaterial);
                    }
                    scanMaterial = TextLines.argumentsOf(statementLine.text(), USEMTL);
                } else if (reader.linesAndPointsEnabled && kind == OBJLine.Kind.LINE && hasArguments) {
                    if (numberOfLines == 0) {
                        passStarts[PASS_LINES] = snapshotStart(streamPosition, scanMaterial);
                    }
                    numberOfLines++;
                } else if (reader.linesAndPointsEnabled && kind == OBJLine.Kind.POINT && hasArguments) {
                    if (numberOfPoints == 0) {
                        passStarts[PASS_POINTS] = snapshotStart(streamPosition, scanMaterial);
                    }
                    numberOfPoints++;
                } else {
                    updateName(statementLine);
                }

                // ignore any other line
            }

            vertexCache = new OBJRecordCache(numberOfVertices,
                    colorsAvailable ? COLOR_INDEX + COLOR_COMPONENTS : TRIPLET_SIZE);
            textureCache = new OBJRecordCache(numberOfTextureCoords, 2);
            normalCache = new OBJRecordCache(numberOfNormals, TRIPLET_SIZE);

            // a file needs faces, or lines or points if they are enabled
            if (!firstFaceStreamPositionAvailable && numberOfLines == 0 && numberOfPoints == 0) {
                throw new GeometryDataException();
            }

            // relative indices are resolved respect to the vertices, textures
            // and normals declared before the position where reading starts
            if (firstFaceStreamPositionAvailable) {
                passStarts[PASS_FACES] = materialsAvailable && firstMaterialStreamPosition < firstFaceStreamPosition
                        ? materialStart : faceStart;
            }

            totalStatements = numberOfFaces + numberOfLines + numberOfPoints;
            statementsDone = 0;
            pass = 0;
            while (countOf(pass) == 0) {
                pass++;
            }
            passRead = 0;
            passStarted = false;
        }

        /**
         * Records the state of the file at a position: counts used by relative
         * indices, and the material and names in force.
         *
         * @param position stream position of a statement.
         * @param material material in force at that position.
         * @return state at the position.
         */
        private PassStart snapshotStart(final long position, final String material) {
            return new PassStart(position, numberOfVertices, numberOfTextureCoords, numberOfNormals, material,
                    objectName, currentName);
        }

        /**
         * State of the file where a pass starts reading.
         *
         * @param position   stream position where reading starts.
         * @param vertices   number of vertices declared before the position.
         * @param textures   number of texture coordinates declared before the
         *                   position.
         * @param normals    number of normals declared before the position.
         * @param material   name of the material in force, empty if none.
         * @param objectName name of the latest {@code o} statement, or null.
         * @param name       name in force, or null.
         */
        private record PassStart(long position, long vertices, long textures, long normals, String material,
                                 String objectName, String name) {
        }
    }
}
