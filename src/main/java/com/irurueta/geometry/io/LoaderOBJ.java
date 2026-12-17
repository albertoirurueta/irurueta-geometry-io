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
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Set;

/**
 * Loads an OBJ file.
 * Statements can be separated by any run of blanks or tabs, can start with
 * blanks and can be continued on the next line with a trailing backslash.
 * Indices of faces can be negative, in which case they are relative to the
 * vertices, texture coordinates or normals declared before the face (-1 is the
 * last one declared).
 * If a LoaderListenerOBJ is provided, it is asked for the loader of the
 * material library declared by {@code mtllib}. Otherwise, the library is loaded
 * from its path: absolute paths are used as they are, and relative paths are
 * resolved against the folder containing the OBJ file.
 */
public class LoaderOBJ extends Loader {

    /**
     * Constant defining the default value of maximum number of vertices to keep
     * in a chunk. This is 65535, which corresponds to the maximum value allowed
     * by graphical layer such as OpenGL when working with Vertex Buffer Objects.
     */
    public static final int DEFAULT_MAX_VERTICES_IN_CHUNK = 0xffff;

    /**
     * Minimum allowed value for maximum number of vertices in chunk, which is
     * one.
     */
    public static final int MIN_MAX_VERTICES_IN_CHUNK = 1;

    /**
     * Constant indicating that duplicated vertices are allowed by default,
     * which allows faster loading.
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
     * Indicates that loading should continue even if triangulation of some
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
     * Separator of vertex, texture and normal indices of a face element.
     */
    private static final String INDEX_SEPARATOR = "/";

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
            FACE_PREFIX, "p", "l", "g", "o", "s", "mg", MTLLIB, USEMTL, "usemap", "maplib", "shadow_obj",
            "trace_obj", "cstype", "deg", "bmat", "step", "curv", "curv2", "surf", "parm", "trim", "hole", "scrv",
            "sp", "end", "con", "bevel", "c_interp", "d_interp", "lod", "ctech", "stech");

    /**
     * Iterator to load OBJ file data in small chunks.
     * Usually data is divided in chunks that can be directly loaded by
     * graphic layers such as OpenGL.
     */
    private LoaderIteratorOBJ loaderIterator;

    /**
     * Maximum number of vertices allowed in a chunk. Once this value is
     * exceeded when loading a file, a new chunk of data is created.
     */
    private int maxVerticesInChunk;

    /**
     * To allow faster file loading, it might be allowed to repeat points in a
     * chunk. When representing data graphically, this has no visual.
     * consequences but chunks will take up more memory. This value represents
     * a trade-off between loading speed and memory usage.
     */
    private boolean allowDuplicateVerticesInChunk;

    /**
     * Maximum number of file stream positions to be cached.
     * This class keeps a cache of positions in the file to allow faster file
     * loading at the expense of larger memory usage.
     * If the geometry of a file reuses a large number of points, keeping a
     * large cache will increase the speed of loading a file, otherwise the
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
     * Determines if file loading should continue even if the triangulation of
     * a polygon fails. The triangulation of a polygon might fail if the polygon
     * is degenerate or has invalid numerical values such as NaN of infinity.
     * If true, loading will continue but the result will lack the polygons that
     * failed.
     */
    private boolean continueIfTriangulationError;

    /**
     * Determines if faces with more than three vertices are triangulated. If
     * false, such faces are not loaded.
     */
    private boolean triangulationEnabled = DEFAULT_TRIANGULATION_ENABLED;

    /**
     * Method used to triangulate faces with more than three vertices.
     */
    private TriangulatorMethod triangulatorMethod = DEFAULT_TRIANGULATOR_METHOD;

    /**
     * Number of polygon faces skipped by the last load, either because their
     * triangulation failed or because triangulation is disabled.
     */
    private long skippedFaces;

    /**
     * Constructor.
     */
    public LoaderOBJ() {
        loaderIterator = null;
        maxVerticesInChunk = DEFAULT_MAX_VERTICES_IN_CHUNK;
        allowDuplicateVerticesInChunk = DEFAULT_ALLOW_DUPLICATE_VERTICES_IN_CHUNK;
        maxStreamPositions = DEFAULT_MAX_STREAM_POSITIONS;
        comments = new LinkedList<>();
        continueIfTriangulationError = DEFAULT_CONTINUE_IF_TRIANGULATION_ERROR;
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
    public LoaderOBJ(final int maxVerticesInChunk) {
        loaderIterator = null;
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
     *                                      Once this value is exceeded when loading a file, a new chunk of data is
     *                                      created.
     * @param allowDuplicateVerticesInChunk indicates if repeated vertices in a
     *                                      chunk are allowed to provide faster file loading. When representing data
     *                                      graphically, this has no visual consequences but chunks will take up more
     *                                      memory.
     * @throws IllegalArgumentException if maximum number of vertices allowed in
     *                                  a chunk is lower than 1.
     */
    public LoaderOBJ(final int maxVerticesInChunk, final boolean allowDuplicateVerticesInChunk) {
        loaderIterator = null;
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
     *                                      Once this value is exceeded when loading a file, a new chunk of data is
     *                                      created.
     * @param allowDuplicateVerticesInChunk indicates if repeated vertices in a
     *                                      chunk are allowed to provide faster file loading. When representing data
     *                                      graphically, this has no visual consequences but chunks will take up more
     *                                      memory.
     * @param maxStreamPositions            Maximum number of file stream positions to be
     *                                      cached.
     * @throws IllegalArgumentException if maximum number of vertices allowed in
     *                                  a chunk is lower than 1.
     */
    public LoaderOBJ(final int maxVerticesInChunk, final boolean allowDuplicateVerticesInChunk,
                     final long maxStreamPositions) {
        loaderIterator = null;
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
        this.allowDuplicateVerticesInChunk = allowDuplicateVerticesInChunk;
        internalSetMaxStreamPositions(maxStreamPositions);
        comments = new LinkedList<>();
        continueIfTriangulationError = DEFAULT_CONTINUE_IF_TRIANGULATION_ERROR;
    }

    /**
     * Constructor.
     *
     * @param f file to be loaded.
     * @throws IOException if an I/O error occurs.
     */
    public LoaderOBJ(final File f) throws IOException {
        super(f);
        loaderIterator = null;
        maxVerticesInChunk = DEFAULT_MAX_VERTICES_IN_CHUNK;
        allowDuplicateVerticesInChunk = DEFAULT_ALLOW_DUPLICATE_VERTICES_IN_CHUNK;
        maxStreamPositions = DEFAULT_MAX_STREAM_POSITIONS;
        comments = new LinkedList<>();
        continueIfTriangulationError = DEFAULT_CONTINUE_IF_TRIANGULATION_ERROR;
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
    public LoaderOBJ(final File f, final int maxVerticesInChunk) throws IOException {
        super(f);
        loaderIterator = null;
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
        allowDuplicateVerticesInChunk = DEFAULT_ALLOW_DUPLICATE_VERTICES_IN_CHUNK;
        maxStreamPositions = DEFAULT_MAX_STREAM_POSITIONS;
        comments = new LinkedList<>();
        continueIfTriangulationError = DEFAULT_CONTINUE_IF_TRIANGULATION_ERROR;
    }

    /**
     * Constructor.
     *
     * @param f                             file to be loaded.
     * @param maxVerticesInChunk            Maximum number of vertices allowed in a chunk.
     *                                      Once this value is exceeded when loading a file, a new chunk of data is
     *                                      created.
     * @param allowDuplicateVerticesInChunk indicates if repeated vertices in a
     *                                      chunk are allowed to provide faster file loading. When representing data
     *                                      graphically, this has no visual consequences but chunks will take up more
     *                                      memory.
     * @throws IllegalArgumentException if maximum number of vertices allowed in
     *                                  a chunk is lower than 1.
     * @throws IOException              if an I/O error occurs.
     */
    public LoaderOBJ(final File f, final int maxVerticesInChunk, final boolean allowDuplicateVerticesInChunk)
            throws IOException {
        super(f);
        loaderIterator = null;
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
        this.allowDuplicateVerticesInChunk = allowDuplicateVerticesInChunk;
        maxStreamPositions = DEFAULT_MAX_STREAM_POSITIONS;
        comments = new LinkedList<>();
        continueIfTriangulationError = DEFAULT_CONTINUE_IF_TRIANGULATION_ERROR;
    }

    /**
     * Constructor.
     *
     * @param f                             file to be loaded.
     * @param maxVerticesInChunk            Maximum number of vertices allowed in a chunk.
     *                                      Once this value is exceeded when loading a file, a new chunk of data is
     *                                      created.
     * @param allowDuplicateVerticesInChunk indicates if repeated vertices in a
     *                                      chunk are allowed to provide faster file loading. When representing data
     *                                      graphically, this has no visual consequences but chunks will take up more
     *                                      memory.
     * @param maxStreamPositions            Maximum number of file stream positions to be
     *                                      cached.
     * @throws IllegalArgumentException if maximum number of vertices allowed in
     *                                  a chunk is lower than 1.
     * @throws IOException              if an I/O error occurs.
     */
    public LoaderOBJ(final File f, final int maxVerticesInChunk, final boolean allowDuplicateVerticesInChunk,
                     final long maxStreamPositions) throws IOException {
        super(f);
        loaderIterator = null;
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
        this.allowDuplicateVerticesInChunk = allowDuplicateVerticesInChunk;
        internalSetMaxStreamPositions(maxStreamPositions);
        comments = new LinkedList<>();
        continueIfTriangulationError = DEFAULT_CONTINUE_IF_TRIANGULATION_ERROR;
    }

    /**
     * Constructor.
     *
     * @param listener listener to be notified of loading progress and when
     *                 loading process starts or finishes.
     */
    public LoaderOBJ(final LoaderListener listener) {
        super(listener);
        maxVerticesInChunk = DEFAULT_MAX_VERTICES_IN_CHUNK;
        allowDuplicateVerticesInChunk = DEFAULT_ALLOW_DUPLICATE_VERTICES_IN_CHUNK;
        maxStreamPositions = DEFAULT_MAX_STREAM_POSITIONS;
        comments = new LinkedList<>();
        continueIfTriangulationError = DEFAULT_CONTINUE_IF_TRIANGULATION_ERROR;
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
    public LoaderOBJ(final LoaderListener listener, final int maxVerticesInChunk) {
        super(listener);
        loaderIterator = null;
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
        allowDuplicateVerticesInChunk = DEFAULT_ALLOW_DUPLICATE_VERTICES_IN_CHUNK;
        maxStreamPositions = DEFAULT_MAX_STREAM_POSITIONS;
        comments = new LinkedList<>();
        continueIfTriangulationError = DEFAULT_CONTINUE_IF_TRIANGULATION_ERROR;
    }

    /**
     * Constructor.
     *
     * @param listener                      listener to be notified of loading progress and when
     *                                      loading process starts or finishes.
     * @param maxVerticesInChunk            Maximum number of vertices allowed in a chunk.
     *                                      Once this value is exceeded when loading a file, a new chunk of data is
     *                                      created.
     * @param allowDuplicateVerticesInChunk indicates if repeated vertices in a
     *                                      chunk are allowed to provide faster file loading. When representing data
     *                                      graphically, this has no visual consequences but chunks will take up more
     *                                      memory.
     * @throws IllegalArgumentException if maximum number of vertices allowed in
     *                                  a chunk is lower than 1.
     */
    public LoaderOBJ(final LoaderListener listener, final int maxVerticesInChunk,
                     final boolean allowDuplicateVerticesInChunk) {
        super(listener);
        loaderIterator = null;
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
        this.allowDuplicateVerticesInChunk = allowDuplicateVerticesInChunk;
        maxStreamPositions = DEFAULT_MAX_STREAM_POSITIONS;
        comments = new LinkedList<>();
        continueIfTriangulationError = DEFAULT_CONTINUE_IF_TRIANGULATION_ERROR;
    }

    /**
     * Constructor.
     *
     * @param listener                      listener to be notified of loading progress and when
     *                                      loading process starts or finishes.
     * @param maxVerticesInChunk            Maximum number of vertices allowed in a chunk.
     *                                      Once this value is exceeded when loading a file, a new chunk of data is
     *                                      created.
     * @param allowDuplicateVerticesInChunk indicates if repeated vertices in a
     *                                      chunk are allowed to provide faster file loading. When representing data
     *                                      graphically, this has no visual consequences but chunks will take up more
     *                                      memory.
     * @param maxStreamPositions            Maximum number of file stream positions to be
     *                                      cached.
     * @throws IllegalArgumentException if maximum number of vertices allowed in
     *                                  a chunk is lower than 1.
     */
    public LoaderOBJ(final LoaderListener listener, final int maxVerticesInChunk,
                     final boolean allowDuplicateVerticesInChunk, final long maxStreamPositions) {
        super(listener);
        loaderIterator = null;
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
        this.allowDuplicateVerticesInChunk = allowDuplicateVerticesInChunk;
        internalSetMaxStreamPositions(maxStreamPositions);
        comments = new LinkedList<>();
        continueIfTriangulationError = DEFAULT_CONTINUE_IF_TRIANGULATION_ERROR;
    }

    /**
     * Constructor.
     *
     * @param f        file to be loaded.
     * @param listener listener to be notified of loading progress and when
     *                 loading process starts or finishes.
     * @throws IOException if an I/O error occurs.
     */
    public LoaderOBJ(final File f, final LoaderListener listener) throws IOException {
        super(f, listener);
        loaderIterator = null;
        maxVerticesInChunk = DEFAULT_MAX_VERTICES_IN_CHUNK;
        allowDuplicateVerticesInChunk = DEFAULT_ALLOW_DUPLICATE_VERTICES_IN_CHUNK;
        maxStreamPositions = DEFAULT_MAX_STREAM_POSITIONS;
        comments = new LinkedList<>();
        continueIfTriangulationError = DEFAULT_CONTINUE_IF_TRIANGULATION_ERROR;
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
    public LoaderOBJ(final File f, final LoaderListener listener, final int maxVerticesInChunk) throws IOException {
        super(f, listener);
        loaderIterator = null;
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
        allowDuplicateVerticesInChunk = DEFAULT_ALLOW_DUPLICATE_VERTICES_IN_CHUNK;
        maxStreamPositions = DEFAULT_MAX_STREAM_POSITIONS;
        comments = new LinkedList<>();
        continueIfTriangulationError = DEFAULT_CONTINUE_IF_TRIANGULATION_ERROR;
    }

    /**
     * Constructor.
     *
     * @param f                             file to be loaded.
     * @param listener                      listener to be notified of loading progress and when
     *                                      loading process starts or finishes.
     * @param maxVerticesInChunk            Maximum number of vertices allowed in a chunk.
     *                                      Once this value is exceeded when loading a file, a new chunk of data is
     *                                      created.
     * @param allowDuplicateVerticesInChunk indicates if repeated vertices in a
     *                                      chunk are allowed to provide faster file loading. When representing data
     *                                      graphically, this has no visual consequences but chunks will take up more
     *                                      memory.
     * @throws IllegalArgumentException if maximum number of vertices allowed in
     *                                  a chunk is lower than 1.
     * @throws IOException              if an I/O error occurs.
     */
    public LoaderOBJ(final File f, final LoaderListener listener, final int maxVerticesInChunk,
                     final boolean allowDuplicateVerticesInChunk) throws IOException {
        super(f, listener);
        loaderIterator = null;
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
        this.allowDuplicateVerticesInChunk = allowDuplicateVerticesInChunk;
        maxStreamPositions = DEFAULT_MAX_STREAM_POSITIONS;
        comments = new LinkedList<>();
        continueIfTriangulationError = DEFAULT_CONTINUE_IF_TRIANGULATION_ERROR;
    }

    /**
     * Constructor.
     *
     * @param f                             file to be loaded.
     * @param listener                      listener to be notified of loading progress and when
     *                                      loading process starts or finishes.
     * @param maxVerticesInChunk            Maximum number of vertices allowed in a chunk.
     *                                      Once this value is exceeded when loading a file, a new chunk of data is
     *                                      created.
     * @param allowDuplicateVerticesInChunk indicates if repeated vertices in a
     *                                      chunk are allowed to provide faster file loading. When representing data
     *                                      graphically, this has no visual consequences but chunks will take up more
     *                                      memory.
     * @param maxStreamPositions            Maximum number of file stream positions to be
     *                                      cached.
     * @throws IllegalArgumentException if maximum number of vertices allowed in
     *                                  a chunk is lower than 1.
     * @throws IOException              if an I/O error occurs.
     */
    public LoaderOBJ(final File f, final LoaderListener listener, final int maxVerticesInChunk,
                     final boolean allowDuplicateVerticesInChunk, final long maxStreamPositions) throws IOException {
        super(f, listener);
        loaderIterator = null;
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
        this.allowDuplicateVerticesInChunk = allowDuplicateVerticesInChunk;
        internalSetMaxStreamPositions(maxStreamPositions);
        comments = new LinkedList<>();
        continueIfTriangulationError = DEFAULT_CONTINUE_IF_TRIANGULATION_ERROR;
    }

    /**
     * Returns maximum number of vertices allowed in a chunk.
     * Once this value is exceeded when loading a file, a new chunk of data is
     * created.
     *
     * @return maximum number of vertices allowed in a chunk.
     */
    public int getMaxVerticesInChunk() {
        return maxVerticesInChunk;
    }

    /**
     * Sets maximum number of vertices allowed in a chunk.
     * Once this value is exceeded when loading a file, a new chunk of data is
     * created.
     *
     * @param maxVerticesInChunk maximum allowed number of vertices to be set.
     * @throws IllegalArgumentException if provided value is lower than 1.
     * @throws LockedException          if this loader is currently loading a file.
     */
    public void setMaxVerticesInChunk(final int maxVerticesInChunk) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
    }

    /**
     * Returns boolean indicating if repeated vertices in a chunk are allowed to
     * provide faster file loading. When representing data graphically, this has
     * no visual consequences but chunks will take up more memory.
     *
     * @return true if duplicate vertices are allowed, false otherwise.
     */
    public boolean areDuplicateVerticesInChunkAllowed() {
        return allowDuplicateVerticesInChunk;
    }

    /**
     * Sets boolean indicating if repeated vertices in a chunk are allowed to
     * provide faster file loading. When representing data graphically, this has
     * no visual consequences but chunks will take up more memory.
     *
     * @param allow true if duplicate vertices are allowed, false otherwise.
     * @throws LockedException if this loader is currently loading a file.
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
     * loading at the expense of larger memory usage.
     * If the geometry of a file reuses a large number of points, keeping a
     * large cache will increase the speed of loading a file, otherwise the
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
     * loading at the expense of larger memory usage.
     * If the geometry of a file reuses a large number of points, keeping a
     * large cache will increase the speed of loading a file, otherwise the
     * impact of this parameter will be low.
     * The default value will work fine for most cases.
     *
     * @param maxStreamPositions maximum number of file stream positions to be
     *                           set.
     * @throws IllegalArgumentException if provided value is lower than 1.
     * @throws LockedException          if this loader is currently loading a file.
     */
    public void setMaxStreamPositions(final long maxStreamPositions) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        internalSetMaxStreamPositions(maxStreamPositions);
    }

    /**
     * Returns boolean indicating if file loading should continue even if the
     * triangulation of a polygon fails. The triangulation of a polygon might
     * fail if the polygon is degenerate or has invalid numerical values such as
     * NaN of infinity. It also indicates if polygons are skipped (instead of
     * making loading fail) when triangulation is disabled.
     *
     * @return If true, loading will continue but the result will lack the
     * polygons that failed or that were skipped because triangulation is
     * disabled.
     */
    public boolean isContinueIfTriangulationError() {
        return continueIfTriangulationError;
    }

    /**
     * Sets boolean indicating if file loading should continue even if the
     * triangulation of a polygon fails. The triangulation of a polygon might
     * fail if the polygon is degenerate or has invalid numerical values such as
     * NaN or infinity. It also indicates if polygons are skipped (instead of
     * making loading fail) when triangulation is disabled.
     *
     * @param continueIfTriangulationError if true, loading will continue but
     *                                     the result will lack the polygons that failed or that were
     *                                     skipped because triangulation is disabled.
     * @throws LockedException if this loader is currently loading a file.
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
     * (or make loading fail, depending on
     * {@link #isContinueIfTriangulationError()}).
     */
    public boolean isTriangulationEnabled() {
        return triangulationEnabled;
    }

    /**
     * Sets whether faces with more than three vertices are triangulated.
     *
     * @param triangulationEnabled true to triangulate polygons, false to skip
     *                             them (or make loading fail, depending on
     *                             {@link #isContinueIfTriangulationError()}).
     * @throws LockedException if this loader is currently loading a file.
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
     * @throws LockedException          if this loader is currently loading a file.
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
     * Gets the number of polygon faces skipped by the last load, either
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
     * If loader is ready to start loading a file.
     * This is true once a file has been provided.
     *
     * @return true if ready to start loading a file, false otherwise.
     */
    @Override
    public boolean isReady() {
        return hasFile();
    }

    /**
     * Returns mesh format supported by this class, which is MESH_FORMAT_OBJ.
     *
     * @return mesh format supported by this class.
     */
    @Override
    public MeshFormat getMeshFormat() {
        return MeshFormat.MESH_FORMAT_OBJ;
    }

    /**
     * Determines if provided file is a valid file that can be read by this
     * loader.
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
            reader.seek(0);
        }
    }

    /**
     * Starts the loading process of provided file.
     * This method returns a LoaderIterator to start the iterative process to
     * load a file in small chunks of data.
     *
     * @return a loader iterator to read the file in a step-by-step process.
     * @throws LockedException   raised if this instance is already locked.
     * @throws NotReadyException raised if this instance is not yet ready.
     * @throws IOException       if an I/O error occurs.
     * @throws LoaderException   if file is corrupted or cannot be interpreted.
     */
    @Override
    public LoaderIterator load() throws LockedException, NotReadyException, IOException, LoaderException {
        prepareLoading();
        skippedFaces = 0;

        // do not leave this loader locked if file cannot be loaded
        loaderIterator = loadReleasingLockOnFailure(
                () -> new LoaderIteratorOBJ(this));
        loaderIterator.setListener(createRestartingIteratorListener());
        return loaderIterator;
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
        reader.seek(0);
        // discard binary files before reading lines, since a large one might be a single line
        final var head = new byte[PROBE_SIZE];
        final var length = reader.read(head);
        for (var i = 0; i < length; i++) {
            if (head[i] == NUL) {
                return false;
            }
        }

        reader.seek(0);
        String line;
        while ((line = TextLines.readLogicalLine(reader)) != null) {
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
     * Internal method to set maximum number of vertices allowed in a chunk.
     * This method is reused both in the constructor and in the setter of
     * maximum number of vertices allowed in a chunk.
     *
     * @param newMaxVerticesInChunk maximum allowed number of vertices to be set.
     * @throws IllegalArgumentException if provided value is lower than 1.
     */
    private void internalSetMaxVerticesInChunk(final int newMaxVerticesInChunk) {
        if (newMaxVerticesInChunk < MIN_MAX_VERTICES_IN_CHUNK) {
            throw new IllegalArgumentException();
        }

        maxVerticesInChunk = newMaxVerticesInChunk;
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
     * Resolves the index of a vertex, texture coordinates or normal as found in
     * a face of the file. Positive indices start at 1 and may refer to data
     * declared after the face, while negative indices are relative to the
     * declared data, so that -1 is the last one declared before the face.
     *
     * @param value         index as found in the file.
     * @param declaredCount number of items of the same kind declared before the
     *                      face.
     * @return zero-based index.
     * @throws LoaderException if the index is zero, cannot be parsed or refers
     *                         to data that was not declared yet.
     */
    private static int resolveIndex(final String value, final long declaredCount) throws LoaderException {
        final long index;
        try {
            index = Long.parseLong(value);
        } catch (final NumberFormatException e) {
            throw new LoaderException(e);
        }
        final var resolved = index > 0 ? index - 1 : declaredCount + index;
        if (index == 0 || resolved < 0 || resolved > Integer.MAX_VALUE) {
            throw new LoaderException();
        }
        return (int) resolved;
    }

    /**
     * Resolves the path of a material library found in the file. Absolute paths
     * are used as they are, while relative ones are resolved against the folder
     * containing the OBJ file.
     *
     * @param path path of the material library as found in the file.
     * @return file of the material library.
     */
    private File resolveMaterialLibrary(final String path) {
        final var library = new File(path);
        if (library.isAbsolute()) {
            return library;
        }
        return new File(file.getAbsoluteFile().getParentFile(), path);
    }

    /**
     * Loader iterator in charge of loading file data in small chunks.
     * Usually data is divided in chunks small enough that can be directly
     * loaded by graphical layers such as OpenGL (which has a limit of 65535
     * indices when using Vertex Buffer Objects, which increase graphical
     * performance).
     */
    private class LoaderIteratorOBJ implements LoaderIterator {

        /**
         * Reference to loader loading OBJ file.
         */
        private final LoaderOBJ loader;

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
         * Red, green and blue components (0-255) of the vertex being loaded.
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
         * Indicates if vertices have been loaded and must be added to current
         * chunk being loaded.
         */
        private boolean verticesAvailable;

        /**
         * Indicates if texture coordinates have been loaded and must be added
         * to current chunk being loaded.
         */
        private boolean textureAvailable;

        /**
         * Indicates if normals have been loaded and must be added to current
         * chunk being loaded.
         */
        private boolean normalsAvailable;

        /**
         * Indicates if indices have been loaded and must be added to current
         * chunk being loaded.
         */
        private boolean indicesAvailable;

        /**
         * Indicates if materials have been loaded and must be added to current
         * chunk being loaded.
         */
        private boolean materialsAvailable;

        /**
         * Number of vertices that have been loaded in current chunk.
         */
        private long numberOfVertices;

        /**
         * Number of texture coordinates that have been loaded in current chunk.
         */
        private long numberOfTextureCoords;

        /**
         * Number of normals that have been loaded in current chunk.
         */
        private long numberOfNormals;

        /**
         * Number of faces (i.e. polygons) that have been loaded in current
         * chunk.
         */
        private long numberOfFaces;

        /**
         * Index of current face (i.e. polygon) that has been loaded.
         */
        private long currentFace;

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
         * Contains position where file is currently being loaded.
         */
        private long currentStreamPosition;

        /**
         * Reference to the listener of this loader iterator. This listener will
         * be notified when the loading process finishes so that resources can
         * be freed.
         */
        private LoaderIteratorListener listener;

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
        private final HashMap<VertexKey, Integer> vertexKeysInChunk;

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
         * Name of current material of data being loaded.
         */
        private String currentChunkMaterialName;

        /**
         * Reference to current material of data being loaded.
         */
        private MaterialOBJ currentMaterial;

        /**
         * Reference to material loader in charge of loading the associated MTL
         * of file to this OBJ file.
         */
        private MaterialLoaderOBJ materialLoader;

        /**
         * Triangulator of faces, or null if triangulation is disabled.
         */
        private final FaceTriangulator faceTriangulator;

        /**
         * Constructor.
         *
         * @param loader reference to loader loading binary file.
         * @throws IOException     if an I/O error occurs.
         * @throws LoaderException if file data is corrupt or cannot be
         *                         understood.
         */
        LoaderIteratorOBJ(final LoaderOBJ loader) throws IOException, LoaderException {
            this.loader = loader;
            faceTriangulator = loader.triangulationEnabled ? new FaceTriangulator(loader.triangulatorMethod) : null;
            nX = nY = nZ = 1.0f;
            vertexIndex = textureIndex = normalIndex = 0;
            verticesAvailable = textureAvailable = normalsAvailable = indicesAvailable = materialsAvailable = false;
            numberOfVertices = numberOfTextureCoords = numberOfNormals = numberOfFaces = 0;
            currentFace = 0;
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

            vertexKeysInChunk = new HashMap<>();
            declaredVertices = declaredTextureCoords = declaredNormals = 0;

            verticesStreamPositions = new StreamPositionIndex(loader.maxStreamPositions);
            textureCoordsStreamPositions = new StreamPositionIndex(loader.maxStreamPositions);
            normalsStreamPositions = new StreamPositionIndex(loader.maxStreamPositions);

            verticesInChunk = indicesInChunk = 0;
            indicesInChunkSize = 0;

            minX = minY = minZ = Float.MAX_VALUE;
            maxX = maxY = maxZ = -Float.MAX_VALUE;

            currentChunkMaterialName = "";

            materialLoader = null;

            setUp();
        }

        /**
         * Method to set listener of this loader iterator.
         * This listener will be notified when the loading process finishes.
         *
         * @param listener listener of this loader iterator.
         */
        public void setListener(final LoaderIteratorListener listener) {
            this.listener = listener;
        }

        /**
         * Indicates if there is another chunk of data to be loaded.
         *
         * @return true if there is another chunk of data, false otherwise.
         */
        @Override
        public boolean hasNext() {
            return currentFace < numberOfFaces;
        }

        /**
         * Loads and returns next chunk of data, if available.
         *
         * @return next chunk of data.
         * @throws NotAvailableException thrown if no more data is available.
         * @throws LoaderException       if file data is corrupt or cannot be
         *                               understood.
         * @throws IOException           if an I/O error occurs.
         */
        @Override
        public DataChunk next() throws NotAvailableException, LoaderException, IOException {
            if (reader == null) {
                throw new IOException();
            }

            if (!hasNext()) {
                throw new NotAvailableException();
            }

            // do not leave loader locked if file cannot be read
            return readReleasingLockOnFailure(this::readNextChunk);
        }

        /**
         * Fetches vertex data in the file using provided index. Index refers
         * to indices contained in OBJ file.
         *
         * @param index index corresponding to vertex being fetched.
         * @throws LoaderException if data is corrupted or cannot be understood.
         * @throws IOException     if an I/O error occurs.
         */
        public void fetchVertex(final long index) throws LoaderException, IOException {
            fetch(index, numberOfVertices, firstVertexStreamPosition, verticesStreamPositions, VERTEX_PREFIX);
        }

        /**
         * Fetches texture data in the file using provided index. Index refers
         * to indices contained in OBJ file.
         *
         * @param index index corresponding to texture being fetched.
         * @throws LoaderException if data is corrupted or cannot be understood.
         * @throws IOException     if an I/O error occurs.
         */
        public void fetchTexture(final long index) throws LoaderException, IOException {
            fetch(index, numberOfTextureCoords, firstTextureCoordStreamPosition,
                    textureCoordsStreamPositions, TEXTURE_PREFIX);
        }

        /**
         * Fetches normal data in the file using provided index. Index refers
         * to indices contained in OBJ file.
         *
         * @param index index corresponding to normal being fetched.
         * @throws LoaderException if data is corrupted or cannot be understood.
         * @throws IOException     if an I/O error occurs.
         */
        public void fetchNormal(final long index) throws LoaderException, IOException {
            fetch(index, numberOfNormals, firstNormalStreamPosition, normalsStreamPositions, NORMAL_PREFIX);
        }

        /**
         * Reads next chunk of data.
         *
         * @return next chunk of data.
         * @throws NotAvailableException if no more data is available.
         * @throws LoaderException       if file data is corrupt or cannot be
         *                               understood.
         * @throws IOException           if an I/O error occurs.
         */
        private DataChunk readNextChunk()
                throws NotAvailableException, LoaderException, IOException {
            initChunkArrays();

            // reset chunk bounding box values
            minX = minY = minZ = Float.MAX_VALUE;
            maxX = maxY = maxZ = -Float.MAX_VALUE;

            final var progressStep = Math.max((long) (PROGRESS_DELTA * numberOfFaces), 1);

            var materialChange = false;

            try {
                while (currentFace < numberOfFaces) {

                    final var faceStreamPos = reader.getPosition();
                    final var line = TextLines.readLogicalLine(reader);
                    if ((line == null) && (currentFace < (numberOfFaces - 1))) {
                        // unexpected end of file
                        throw new LoaderException();
                    } else if (line == null) {
                        break;
                    }

                    // check if line corresponds to face or material, otherwise,
                    // count declared vertices, textures and normals and ignore
                    final var materialName = TextLines.argumentsOf(line, USEMTL);
                    final var faceArguments = TextLines.argumentsOf(line, FACE_PREFIX);
                    if (materialName != null) {

                        if (indicesInChunk == 0) {
                            // chunk has no faces yet, so they will use this
                            // material
                            currentChunkMaterialName = materialName;
                            // search current material on material library
                            currentMaterial = null;
                            if (materialLoader != null) {
                                currentMaterial = materialLoader.getMaterialByName(currentChunkMaterialName);
                            }
                        } else {
                            // faces already read use another material, or none
                            // if they are located before the first usemtl.
                            // Stop reading this chunk and reset position to
                            // beginning of line so that usemtl is read again
                            materialChange = true;
                            reader.seek(faceStreamPos);
                            break;
                        }

                    } else if (faceArguments != null) {

                        // retrieve words in data
                        final var valuesTemp = TextLines.split(faceArguments);
                        final var valuesSet = new ArrayList<String[]>();

                        // check that each face contains three elements to define a
                        // triangle only
                        if (valuesTemp.length == TRIPLET_SIZE) {
                            valuesSet.add(valuesTemp);

                        } else if (valuesTemp.length > TRIPLET_SIZE && faceTriangulator == null) {
                            // triangulation is disabled, so polygon is skipped
                            // or loading fails
                            if (!continueIfTriangulationError) {
                                throw new LoaderException();
                            }
                            loader.skippedFaces++;
                        } else if (valuesTemp.length > TRIPLET_SIZE) {
                            // if instead of a triangle we have a polygon then we
                            // to divide valuesTemp into a set of values forming
                            // triangles. A polygon whose triangulation will
                            // never fit in a chunk is rejected before
                            // triangulating it
                            if (VERTICES_PER_TRIANGLE * (valuesTemp.length - 2L)
                                    > loader.maxVerticesInChunk) {
                                throw new LoaderException();
                            }
                            final var verticesList = getFaceValues(valuesTemp);
                            try {
                                valuesSet.addAll(buildTriangulatedIndices(verticesList));
                            } catch (final TriangulatorException e) {
                                // triangulation failed for some reason, but
                                // file reading continues if configured like that
                                // (by default it is)
                                if (!continueIfTriangulationError) {
                                    throw new LoaderException(e);
                                }
                                loader.skippedFaces++;
                            }
                        } else {
                            throw new LoaderException();
                        }


                        // a face that never fits in a chunk cannot be loaded
                        if (valuesSet.size() * VERTICES_PER_TRIANGLE
                                > loader.maxVerticesInChunk) {
                            throw new LoaderException();
                        }

                        // each word corresponds to a vertex/texture/normal index,
                        // so we check if such number of indices can be added into
                        // this chunk
                        if ((verticesInChunk + valuesSet.size() * TRIPLET_SIZE) > loader.maxVerticesInChunk) {
                            // no more vertices can be added to chunk, so we reset
                            // stream to start on current face
                            reader.seek(faceStreamPos);
                            break;
                        }

                        // keep current stream position for next face
                        currentStreamPosition = reader.getPosition();

                        for (final var values : valuesSet) {
                            for (final var value : values) {
                                addFaceElement(value);
                            }
                        }
                        // reset face stream position
                        reader.seek(currentStreamPosition);
                        currentFace++;
                    } else {
                        countDeclaration(line);
                    }

                    // compute progress
                    if (loader.listener != null && (currentFace % progressStep) == 0) {
                        loader.listener.onLoadProgressChange(loader,
                                (float) currentFace / (float) numberOfFaces);
                    }
                }
            } catch (final NumberFormatException e) {
                throw new LoaderException(e);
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

            if (materialChange) {
                currentChunkMaterialName = "";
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

            if (!hasNext() && listener != null) {
                // notify iterator finished
                listener.onIteratorFinished(this);
            }

            // if no more chunks are available, then close input reader
            if (!hasNext()) {
                reader.close();
            }

            return dataChunk;
        }

        /**
         * Fetches data of a given kind (vertex, texture coordinate or normal) in
         * the file using provided index. Index refers to indices contained in
         * OBJ file.
         *
         * @param index                index of the data being fetched.
         * @param count                number of items of this kind in the file.
         * @param firstStreamPosition  stream position of the first item of this
         *                             kind.
         * @param positions            cache of stream positions for this kind.
         * @param prefix               line prefix identifying this kind of data.
         * @throws LoaderException if data is corrupted or cannot be understood.
         * @throws IOException     if an I/O error occurs.
         */
        private void fetch(final long index, final long count, final long firstStreamPosition,
                           final StreamPositionIndex positions, final String prefix)
                throws LoaderException, IOException {
            if (index >= count) {
                throw new LoaderException();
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
            if (reader.getPosition() != startStreamPos) {
                reader.seek(startStreamPos);
            }

            // read from stream until start of data of desired item
            var streamPosition = 0L;
            for (var i = startIndex; i <= index; i++) {

                // when traversing stream of data until reaching desired
                // index, we add all positions into maps
                String str;
                var end = false;
                do {
                    streamPosition = reader.getPosition();
                    str = TextLines.readLogicalLine(reader);
                    if (str == null) {
                        end = true;
                        break;
                    }

                    if (TextLines.argumentsOf(str, prefix) != null) {
                        // line contains data of this kind, so we store
                        // stream position and exit while loop
                        positions.add(i, streamPosition);
                        break;
                    }
                } while (true);

                // unexpected end
                if (end) {
                    throw new LoaderException();
                }
            }

            // seek to last streamPosition which contains the desired data
            reader.seek(streamPosition);
        }

        /**
         * Internal method to decompose an array of vertices forming a polygon
         * in a set of arrays of vertices corresponding to triangles after
         * triangulation of the polygon. This method is used to triangulate
         * polygons with more than 3 vertices contained in the file.
         *
         * @param vertices list of vertices forming a polygon to be triangulated.
         * @return a list containing arrays of indices of vertices (in string
         * format) corresponding to the triangles forming the polygon after the
         * triangulation, in triangulator output order.
         * @throws TriangulatorException if triangulation fails (because polygon
         *                               is degenerate or contains invalid values such as NaN or infinity).
         */
        private List<String[]> buildTriangulatedIndices(final List<VertexOBJ> vertices) throws TriangulatorException {
            final var polygonVertices = new ArrayList<Point3D>(vertices.size());
            for (final var v : vertices) {
                if (v.getVertex() == null) {
                    throw new TriangulatorException();
                }
                polygonVertices.add(v.getVertex());
            }
            final var indices = faceTriangulator.triangulate(polygonVertices);

            final var result = new ArrayList<String[]>(indices.size());
            for (final var triangleIndices : indices) {
                final var face = new String[Triangle3D.NUM_VERTICES];
                for (var i = 0; i < Triangle3D.NUM_VERTICES; i++) {
                    final var index = triangleIndices[i];
                    final var vertex = vertices.get(index);
                    final var builder = new StringBuilder();
                    if (vertex.isVertexIndexAvailable()) {
                        builder.append(vertex.getVertexIndex());
                    }
                    if (vertex.isTextureIndexAvailable() || vertex.isNormalIndexAvailable()) {
                        builder.append(INDEX_SEPARATOR);
                        if (vertex.isTextureIndexAvailable()) {
                            builder.append(vertex.getTextureIndex());
                        }
                        if (vertex.isNormalIndexAvailable()) {
                            builder.append(INDEX_SEPARATOR);
                            builder.append(vertex.getNormalIndex());
                        }
                    }

                    face[i] = builder.toString();
                }
                result.add(face);
            }

            return result;
        }

        /**
         * This method reads a line containing face (i.e. polygon) indices of
         * vertices and fetches those vertices coordinates and associated data
         * such as texture coordinates or normal coordinates.
         *
         * @param values a string containing vertex indices forming a polygon.
         *               Note that indices refer to the values contained in OBJ file, not the
         *               indices in the chunk of data.
         * @return a list of vertices forming a face (i.e, polygon).
         * @throws IOException     if an I/O error occurs.
         * @throws LoaderException if loading fails because data is corrupted or
         *                         cannot be interpreted.
         */
        private List<VertexOBJ> getFaceValues(final String[] values) throws IOException, LoaderException {

            VertexOBJ tmpVertex;
            Point3D point;
            final var vertices = new ArrayList<VertexOBJ>(values.length);

            // keep current stream position for next face
            final var tempPosition = reader.getPosition();

            for (final var value : values) {
                tmpVertex = new VertexOBJ();
                point = Point3D.create();
                tmpVertex.setVertex(point);

                final var indices = value.split(INDEX_SEPARATOR);

                if (indices.length >= 1 && (!indices[0].isEmpty())) {
                    final var index = resolveIndex(indices[0], declaredVertices);
                    tmpVertex.setVertexIndex(index + 1);
                    fetchVertex(index);

                    final var vertexCoordinates = readDeclaration(VERTEX_PREFIX);

                    if (vertexCoordinates.length == HOMOGENEOUS_SIZE) {
                        try {
                            point.setHomogeneousCoordinates(
                                    Double.parseDouble(vertexCoordinates[0]),
                                    Double.parseDouble(vertexCoordinates[1]),
                                    Double.parseDouble(vertexCoordinates[2]),
                                    Double.parseDouble(vertexCoordinates[W_INDEX]));
                        } catch (final NumberFormatException e) {
                            // some vertex coordinate value could not be parsed
                            throw new LoaderException(e);
                        }
                    } else if (vertexCoordinates.length >= TRIPLET_SIZE) {
                        try {
                            point.setInhomogeneousCoordinates(
                                    Double.parseDouble(vertexCoordinates[0]),
                                    Double.parseDouble(vertexCoordinates[1]),
                                    Double.parseDouble(vertexCoordinates[2]));
                        } catch (final NumberFormatException e) {
                            // some vertex coordinate value could not be parsed
                            throw new LoaderException(e);
                        }
                    } else {
                        // unsupported length
                        throw new LoaderException();
                    }
                }
                if (indices.length >= 2 && (!indices[1].isEmpty())) {
                    tmpVertex.setTextureIndex(resolveIndex(indices[1], declaredTextureCoords) + 1);
                }
                if (indices.length >= TRIPLET_SIZE && !indices[2].isEmpty()) {
                    tmpVertex.setNormalIndex(resolveIndex(indices[2], declaredNormals) + 1);
                }

                vertices.add(tmpVertex);
            }

            reader.seek(tempPosition);
            return vertices;
        }

        /**
         * Initializes arrays forming current chunk of data.
         */
        private void initChunkArrays() {
            coordsInChunkArray = new float[loader.maxVerticesInChunk * TRIPLET_SIZE];
            textureCoordsInChunkArray = new float[loader.maxVerticesInChunk * 2];
            normalsInChunkArray = new float[loader.maxVerticesInChunk * TRIPLET_SIZE];
            indicesInChunkArray = new int[loader.maxVerticesInChunk];
            colorsInChunkArray = colorsAvailable ? new short[loader.maxVerticesInChunk * COLOR_COMPONENTS] : null;

            verticesInChunk = 0;
            indicesInChunk = 0;
            indicesInChunkSize = loader.maxVerticesInChunk;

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
         * @param value element of a face, as found in the file or as generated
         *              by the triangulation of a polygon.
         * @throws LoaderException if data is corrupted or cannot be understood.
         * @throws IOException     if an I/O error occurs.
         */
        private void addFaceElement(final String value) throws LoaderException, IOException {
            // value can be of the form v/vt/vn, where v stands for vertex index,
            // vt for texture index and vn for normal index, and where vt and vn
            // are optional
            final var indices = value.split(INDEX_SEPARATOR);
            final var hasVertex = indices.length >= 1 && !indices[0].isEmpty();
            final var hasTexture = indices.length >= 2 && !indices[1].isEmpty();
            final var hasNormal = indices.length >= TRIPLET_SIZE && !indices[2].isEmpty();

            vertexIndex = hasVertex ? resolveIndex(indices[0], declaredVertices) : -1;
            textureIndex = hasTexture ? resolveIndex(indices[1], declaredTextureCoords) : -1;
            normalIndex = hasNormal ? resolveIndex(indices[2], declaredNormals) : -1;

            indicesAvailable |= hasVertex;
            textureAvailable |= hasTexture;
            normalsAvailable |= hasNormal;

            if (!loader.allowDuplicateVerticesInChunk) {
                final var existing = vertexKeysInChunk.get(new VertexKey(vertexIndex, textureIndex, normalIndex));
                if (existing != null) {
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
         * Reads the coordinates of the vertex whose index is {@link #vertexIndex}.
         *
         * @throws LoaderException if data is corrupted or cannot be understood.
         * @throws IOException     if an I/O error occurs.
         */
        private void readVertex() throws LoaderException, IOException {
            fetchVertex(vertexIndex);
            final var vertexCoordinates = readDeclaration(VERTEX_PREFIX);
            Arrays.fill(vertexColor, MAX_COLOR);
            if (vertexCoordinates.length >= COLORED_VERTEX_SIZE) {
                // coordinates x, y, z followed by color r, g, b
                coordX = Float.parseFloat(vertexCoordinates[0]);
                coordY = Float.parseFloat(vertexCoordinates[1]);
                coordZ = Float.parseFloat(vertexCoordinates[2]);
                final var scale = colorsAreBytes() ? 1 : MAX_COLOR;
                for (var i = 0; i < COLOR_COMPONENTS; i++) {
                    final var value = Math.round(Float.parseFloat(vertexCoordinates[COLOR_INDEX + i]) * scale);
                    vertexColor[i] = (short) Math.clamp(value, 0, MAX_COLOR);
                }
            } else if (vertexCoordinates.length == HOMOGENEOUS_SIZE) {
                // homogeneous coordinates x, y, z, w
                final var w = Float.parseFloat(vertexCoordinates[W_INDEX]);
                coordX = Float.parseFloat(vertexCoordinates[0]) / w;
                coordY = Float.parseFloat(vertexCoordinates[1]) / w;
                coordZ = Float.parseFloat(vertexCoordinates[2]) / w;
            } else if (vertexCoordinates.length >= TRIPLET_SIZE) {
                // inhomogeneous coordinates x, y, z
                coordX = Float.parseFloat(vertexCoordinates[0]);
                coordY = Float.parseFloat(vertexCoordinates[1]);
                coordZ = Float.parseFloat(vertexCoordinates[2]);
            } else {
                // unsupported length
                throw new LoaderException();
            }
        }

        /**
         * Indicates whether the colors of the file are in the range 0-255 instead of 0-1. The format does not define it,
         * so it is decided for the whole file: colors are in the range 0-255 when all the components are whole numbers
         * and any of them is larger than 1. Hence, floating point colors slightly above 1 are still in the range 0-1.
         *
         * @return true if colors are in the range 0-255, false if they are in the range 0-1.
         */
        private boolean colorsAreBytes() {
            return wholeColors && colorsAboveOne;
        }

        /**
         * Updates what is known about the range of the colors of the file. Nothing else is checked once a component that
         * is not a whole number has been found.
         *
         * @param values coordinates of a vertex followed by its color.
         */
        private void updateColorScale(final String[] values) {
            for (var i = COLOR_INDEX; i < COLORED_VERTEX_SIZE && wholeColors; i++) {
                try {
                    final var value = Float.parseFloat(values[i]);
                    wholeColors = value == Math.rint(value);
                    colorsAboveOne |= value > 1.0f;
                } catch (final NumberFormatException e) {
                    // loading fails later, only if the vertex is used by any face
                    wholeColors = false;
                }
            }
        }

        /**
         * Reads the coordinates of the texture whose index is {@link #textureIndex}.
         *
         * @throws LoaderException if data is corrupted or cannot be understood.
         * @throws IOException     if an I/O error occurs.
         */
        private void readTexture() throws LoaderException, IOException {
            fetchTexture(textureIndex);
            // texture coordinates are either u, v or u, v, w
            final var textureCoordinates = readDeclaration(TEXTURE_PREFIX);
            if (textureCoordinates.length == TRIPLET_SIZE) {
                // homogeneous coordinates u, v, w
                final var w = Float.parseFloat(textureCoordinates[2]);

                textureU = Float.parseFloat(textureCoordinates[0]) / w;
                textureV = Float.parseFloat(textureCoordinates[1]) / w;
                if (Math.abs(w) < Float.MIN_VALUE || Float.isInfinite(textureU)
                        || Float.isNaN(textureU) || Float.isInfinite(textureV)
                        || Float.isNaN(textureV)) {
                    textureU = Float.parseFloat(textureCoordinates[0]);
                    textureV = Float.parseFloat(textureCoordinates[1]);
                }
            } else if (textureCoordinates.length >= 2) {
                // inhomogeneous coordinates u, v
                textureU = Float.parseFloat(textureCoordinates[0]);
                textureV = Float.parseFloat(textureCoordinates[1]);
            } else {
                // unsupported length
                throw new LoaderException();
            }
        }

        /**
         * Reads the coordinates of the normal whose index is {@link #normalIndex}.
         *
         * @throws LoaderException if data is corrupted or cannot be understood.
         * @throws IOException     if an I/O error occurs.
         */
        private void readNormal() throws LoaderException, IOException {
            fetchNormal(normalIndex);
            final var normalCoordinates = readDeclaration(NORMAL_PREFIX);
            if (normalCoordinates.length != TRIPLET_SIZE) {
                // unsupported length
                throw new LoaderException();
            }
            nX = Float.parseFloat(normalCoordinates[0]);
            nY = Float.parseFloat(normalCoordinates[1]);
            nZ = Float.parseFloat(normalCoordinates[2]);
        }

        /**
         * Reads the logical line at current stream position, which must be a
         * declaration of the given kind (vertex, texture or normal), and splits
         * its words.
         *
         * @param keyword keyword the line must start with.
         * @return words following the keyword, none of which is empty.
         * @throws LoaderException if line is not a declaration of the given kind.
         * @throws IOException     if an I/O error occurs.
         */
        private String[] readDeclaration(final String keyword) throws LoaderException, IOException {
            final var arguments = TextLines.argumentsOf(TextLines.readLogicalLine(reader), keyword);
            if (arguments == null) {
                throw new LoaderException();
            }
            return TextLines.split(arguments);
        }

        /**
         * Counts a line as a declared vertex, texture coordinate or normal if it
         * is one, so that negative (relative) indices of the following faces
         * can be resolved.
         *
         * @param line logical line that has just been passed.
         */
        private void countDeclaration(final String line) {
            if (TextLines.argumentsOf(line, VERTEX_PREFIX) != null) {
                declaredVertices++;
            } else if (TextLines.argumentsOf(line, TEXTURE_PREFIX) != null) {
                declaredTextureCoords++;
            } else if (TextLines.argumentsOf(line, NORMAL_PREFIX) != null) {
                declaredNormals++;
            }
        }

        /**
         * Adds data of last vertex being loaded to current chunk of data as a
         * new vertex.
         */
        private void addNewVertexDataToChunk() {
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
            if (!loader.allowDuplicateVerticesInChunk) {
                vertexKeysInChunk.put(new VertexKey(vertexIndex, textureIndex, normalIndex), verticesInChunk);
            }

            verticesInChunk++;
            indicesInChunk++;
        }

        /**
         * Adds index to current chunk of data referring to a previously
         * existing vertex in the chunk.
         *
         * @param existingIndex index of vertex that already exists in the chunk.
         */
        private void addExistingVertexToChunk(final int existingIndex) {
            // if arrays of indices become full, we need to resize them
            if (indicesInChunk >= indicesInChunkSize) {
                increaseIndicesArraySize();
            }
            indicesInChunkArray[indicesInChunk] = existingIndex;

            indicesInChunk++;
        }

        /**
         * Increases size of arrays of data. This method is called when needed.
         */
        private void increaseIndicesArraySize() {
            final var newIndicesInChunkSize = indicesInChunkSize + loader.maxVerticesInChunk;
            final var newIndicesInChunkArray = new int[newIndicesInChunkSize];

            // copy contents of old array
            System.arraycopy(indicesInChunkArray, 0, newIndicesInChunkArray, 0, indicesInChunkSize);

            // set new arrays and new size
            indicesInChunkArray = newIndicesInChunkArray;
            indicesInChunkSize = newIndicesInChunkSize;
        }

        /**
         * Trims arrays of data to reduce size of arrays to fit chunk data. This
         * method is loaded just before copying data to chunk being returned.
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
         * Setups loader iterator. This method is called when constructing
         * this iterator.
         *
         * @throws IOException     if an I/O error occurs.
         * @throws LoaderException if data is corrupted or cannot be understood.
         */
        private void setUp() throws IOException, LoaderException {
            numberOfVertices = numberOfTextureCoords = numberOfNormals = numberOfFaces = 0;

            // number of vertices, textures and normals passed when the first
            // material and the first face are found
            var materialCounts = new long[TRIPLET_SIZE];
            var faceCounts = new long[TRIPLET_SIZE];

            do {
                final var streamPosition = reader.getPosition();
                final var str = TextLines.readLogicalLine(reader);
                if (str == null) {
                    break;
                }

                if (str.stripLeading().startsWith(COMMENT_PREFIX)) {
                    // line is a comment, so we should add it to the list of
                    // comments
                    loader.comments.add(str.strip().substring(COMMENT_PREFIX.length()).trim());
                } else if (TextLines.argumentsOf(str, TEXTURE_PREFIX) != null) {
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
                } else if (TextLines.argumentsOf(str, NORMAL_PREFIX) != null) {
                    // line contains normal, so we keep its stream position and
                    // indicate that chunks will contain normals
                    if (!firstNormalStreamPositionAvailable) {
                        firstNormalStreamPosition = streamPosition;
                        firstNormalStreamPositionAvailable = true;
                        normalsAvailable = true;
                    }
                    normalsStreamPositions.add(numberOfNormals, streamPosition);
                    numberOfNormals++;
                } else if (TextLines.argumentsOf(str, VERTEX_PREFIX) != null) {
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
                    final var values = TextLines.split(TextLines.argumentsOf(str, VERTEX_PREFIX));
                    if (values.length >= COLORED_VERTEX_SIZE) {
                        colorsAvailable = true;
                        updateColorScale(values);
                    }
                } else if (TextLines.argumentsOf(str, FACE_PREFIX) != null) {
                    // line contains face definition, so we keep its stream
                    // position and indicate that chunks will contain indices
                    if (!firstFaceStreamPositionAvailable) {
                        firstFaceStreamPosition = streamPosition;
                        firstFaceStreamPositionAvailable = true;
                        indicesAvailable = true;
                        faceCounts = new long[]{numberOfVertices, numberOfTextureCoords, numberOfNormals};
                    }

                    numberOfFaces++;

                } else if (TextLines.argumentsOf(str, MTLLIB) != null) {
                    // a material library is found
                    final var path = TextLines.argumentsOf(str, MTLLIB);
                    if (loader.listener instanceof final LoaderListenerOBJ loaderListener) {
                        materialLoader = loaderListener.onMaterialLoaderRequested(loader, path);
                    } else {
                        materialLoader = new MaterialLoaderOBJ(resolveMaterialLibrary(path));
                    }

                    // now load library of materials
                    try {
                        if (materialLoader != null) {
                            loader.materials = materialLoader.load();
                            // to release file resources
                            materialLoader.close();
                        }
                    } catch (final LoaderException e) {
                        throw e;
                    } catch (final Exception e) {
                        throw new LoaderException(e);
                    }

                } else if (TextLines.argumentsOf(str, USEMTL) != null && !firstMaterialStreamPositionAvailable) {
                    firstMaterialStreamPositionAvailable = true;
                    firstMaterialStreamPosition = streamPosition;
                    materialsAvailable = true;
                    materialCounts = new long[]{numberOfVertices, numberOfTextureCoords, numberOfNormals};
                }

                // ignore any other line
            } while (true);

            // move to first face or material stream position
            if (!firstFaceStreamPositionAvailable) {
                throw new LoaderException();
            }

            // relative indices are resolved respect to the vertices, textures
            // and normals declared before the position where reading starts
            final long[] startCounts;
            if (materialsAvailable && firstMaterialStreamPosition < firstFaceStreamPosition) {
                reader.seek(firstMaterialStreamPosition);
                startCounts = materialCounts;
            } else {
                reader.seek(firstFaceStreamPosition);
                startCounts = faceCounts;
            }
            declaredVertices = startCounts[0];
            declaredTextureCoords = startCounts[1];
            declaredNormals = startCounts[2];
        }

        /**
         * Identifies a vertex of a chunk by the indices it has in the file.
         *
         * @param vertex  zero-based vertex index, or -1 if not present.
         * @param texture zero-based texture index, or -1 if not present.
         * @param normal  zero-based normal index, or -1 if not present.
         */
        private record VertexKey(int vertex, int texture, int normal) {
        }
    }
}
