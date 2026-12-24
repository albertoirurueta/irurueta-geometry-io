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

import com.irurueta.geometry.InhomogeneousPoint3D;
import com.irurueta.geometry.Point3D;
import com.irurueta.geometry.Triangulator3D;
import com.irurueta.geometry.TriangulatorException;
import com.irurueta.geometry.TriangulatorMethod;
import com.irurueta.geometry.io.internal.core.ChunkArrays;
import com.irurueta.geometry.io.internal.core.FaceTriangulator;
import com.irurueta.geometry.io.internal.core.StreamPositionIndex;
import com.irurueta.geometry.io.internal.core.TextLines;
import java.io.File;
import java.io.IOException;
import java.nio.BufferUnderflowException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Loads PLY files.
 * This class is meant to read PLY files using an iterative process to read
 * the file in small pieces of data.
 * Because the file is loaded in small pieces, this class has a low memory
 * impact. Besides parameters such as maxVerticesInChunk or maxStreamPositions
 * can be adjusted in order to increase or reduce memory usage at the expense of
 * performance (the greater the memory usage the better the performance).
 * This class needs random access to file positions, and for that reason it
 * cannot be used with streams.
 * This class is based in the work of:
 * <a href="http://w3.impa.br/~diego/software/rply/">http://w3.impa.br/~diego/software/rply/</a>
 */
public class PLYReader extends GeometryReader {
    /**
     * Size of internal buffer where bytes from stream of data read into.
     * This size (8 bytes) is meant to be able to fit any data type.
     *
     * @see PLYDataType
     */
    public static final int BUFFER_SIZE = 8;

    /**
     * Constant defining if by default duplicate vertices are allowed in a data
     * chunk. By allowing duplicate vertices, PLY loading can be speed up a
     * little bit at the expense of getting larger sets of data which will
     * contain redundant vertices. If your environment is memory constrained,
     * this should be disabled. By default, it is disabled.
     */
    public static final boolean DEFAULT_ALLOW_DUPLICATE_VERTICES_IN_CHUNK = false;

    /**
     * Constant defining default maximum number of stream positions to be
     * cached.
     * This loader keeps track of a set of stream positions that have been
     * parsed on ASCII mode. By keeping a cache of positions loading times can
     * be largely reduced at the expense of using more memory during loading.
     * By default, this is set to 1000000 positions.
     * This only has effect on ASCII PLY files. For binary PLY files this
     * constant is ignored.
     */
    public static final int DEFAULT_MAX_STREAM_POSITIONS = 1000000;

    /**
     * Constant defining minimum allowed value for maximum stream positions.
     */
    public static final int MIN_STREAM_POSITIONS = 1;

    /**
     * Constant defining whether faces having more than 3 vertices are
     * triangulated by default. When triangulation is disabled, such faces are
     * skipped and counted (see {@link #getSkippedFaces()}). By default, it is
     * enabled.
     */
    public static final boolean DEFAULT_TRIANGULATION_ENABLED = true;

    /**
     * Constant defining the default method used to triangulate faces having
     * more than 3 vertices.
     */
    public static final TriangulatorMethod DEFAULT_TRIANGULATOR_METHOD = Triangulator3D.DEFAULT_TRIANGULATOR_METHOD;

    /**
     * Constant defining whether loading continues by default when the
     * triangulation of a face fails (for instance because the face is
     * degenerate). If so, the face is skipped and counted (see
     * {@link #getSkippedFaces()}). By default, loading continues.
     */
    public static final boolean DEFAULT_CONTINUE_IF_TRIANGULATION_ERROR = true;

    /**
     * Constant defining whether extra vertex properties are read by default. Extra properties are the scalar
     * properties of the {@code vertex} element that are not coordinates, normals, colors or texture coordinates
     * (e.g. {@code confidence}, {@code intensity} or the values of Gaussian splats). Each one is returned as a
     * {@link VertexAttribute} of one component. By default, they are read.
     */
    public static final boolean DEFAULT_EXTRA_ATTRIBUTES_ENABLED = true;

    /**
     * Default value indicating whether the {@code edge} element is read and returned as chunks of lines. By default,
     * the element is skipped.
     */
    public static final boolean DEFAULT_EDGES_ENABLED = false;

    /**
     * Default value indicating whether the colors of faces ({@code red}, {@code green}, {@code blue} and optionally
     * {@code alpha} properties of the {@code face} element) are read. By default, they are ignored.
     */
    public static final boolean DEFAULT_FACE_COLORS_ENABLED = false;

    /**
     * Constant defining when progress change should be notified. When progress
     * is increased by this value from previous notification, then progress will
     * be notified again.
     */
    public static final float PROGRESS_DELTA = 0.01f;

    /**
     * Number of vertices of a triangle.
     */
    private static final int TRIANGLE_VERTICES = 3;

    /**
     * Number of coordinates (x, y, z) of a vertex or normal.
     */
    private static final int COORDS_PER_VERTEX = 3;

    /**
     * Number of color components when a color has no alpha channel (RGB).
     */
    private static final int RGB_COMPONENTS = 3;

    /**
     * Number of color components when a color has alpha channel (RGBA).
     */
    private static final int RGBA_COMPONENTS = 4;

    /**
     * Default (opaque) value of the alpha channel.
     */
    private static final short OPAQUE_ALPHA = 255;

    /**
     * Mask to treat a color component as an unsigned 16 bits value when packing colors.
     */
    private static final long COLOR_MASK = 0xFFFFL;

    /**
     * Bits to shift the red component when packing the color of a face.
     */
    private static final int RED_SHIFT = 48;

    /**
     * Bits to shift the green component when packing the color of a face.
     */
    private static final int GREEN_SHIFT = 32;

    /**
     * Bits to shift the blue component when packing the color of a face.
     */
    private static final int BLUE_SHIFT = 16;

    /**
     * Name of the alpha property of colors.
     */
    private static final String ALPHA_PROPERTY = "alpha";

    /**
     * Name of the vertex element in a PLY header.
     */
    private static final String VERTEX_ELEMENT = "vertex";

    /**
     * Name of the face element in a PLY header.
     */
    private static final String FACE_ELEMENT = "face";

    /**
     * Name of the element containing the edges.
     */
    private static final String EDGE_ELEMENT = "edge";

    /**
     * Name of the property of an edge containing the index of its first vertex.
     */
    private static final String EDGE_VERTEX1_PROPERTY = "vertex1";

    /**
     * Name of the property of an edge containing the index of its second vertex.
     */
    private static final String EDGE_VERTEX2_PROPERTY = "vertex2";

    /**
     * Number of vertices of an edge.
     */
    private static final int EDGE_VERTICES = 2;

    /**
     * Name of the element containing triangle strips in a PLY header, which is not supported.
     */
    private static final String TRISTRIPS_ELEMENT = "tristrips";

    /**
     * Name of the face list property containing vertex indices.
     */
    private static final String VERTEX_INDICES_PROPERTY = "vertex_indices";

    /**
     * Alternative name of the face list property containing vertex indices.
     */
    private static final String VERTEX_INDEX_PROPERTY = "vertex_index";

    /**
     * Name of the red vertex property.
     */
    private static final String RED_PROPERTY = "red";

    /**
     * Name of the green vertex property.
     */
    private static final String GREEN_PROPERTY = "green";

    /**
     * Name of the blue vertex property.
     */
    private static final String BLUE_PROPERTY = "blue";

    /**
     * Name of the face list property containing the texture coordinates of each corner of the face.
     */
    private static final String TEXCOORD_PROPERTY = "texcoord";

    /**
     * Name of the face scalar property containing the number of the texture used by the face.
     */
    private static final String TEXNUMBER_PROPERTY = "texnumber";

    /**
     * Prefix of the header comments that declare a texture file.
     */
    private static final String TEXTURE_FILE_COMMENT = "TextureFile";

    /**
     * Pairs of vertex property names holding texture coordinates, in order of preference. In each pair the first name
     * is the horizontal coordinate and the second one the vertical coordinate.
     */
    private static final String[][] TEXTURE_COORDINATE_NAMES = {
            {"u", "v"}, {"s", "t"}, {"texture_u", "texture_v"}};

    /**
     * Number of texture coordinates of each vertex.
     */
    private static final int TEXTURE_COORDS_PER_VERTEX = 2;

    /**
     * Name of the vertex property holding the red component of the diffuse color.
     */
    private static final String DIFFUSE_RED_PROPERTY = "diffuse_red";

    /**
     * Name of the vertex property holding the green component of the diffuse color.
     */
    private static final String DIFFUSE_GREEN_PROPERTY = "diffuse_green";

    /**
     * Name of the vertex property holding the blue component of the diffuse color.
     */
    private static final String DIFFUSE_BLUE_PROPERTY = "diffuse_blue";

    /**
     * Keeps PLY header data.
     */
    private PLYHeader header;

    /**
     * Boolean indicating if file is a valid PLY stream of data.
     */
    private boolean validStream;

    /**
     * Boolean indicating whether validity of file has already been checked.
     */
    private boolean validityChecked;

    /**
     * Iterator currently loading provided file.
     */
    private PLYReaderIterator readerIterator;

    /**
     * Indicates whether duplicate vertices in a chunk are allowed. By allowing
     * duplicate vertices, PLY loading can be speed up a little bit at the
     * expense of getting larger sets of data which will contain redundant
     * vertices. If your environment is memory constrained, this should be
     * disabled. By default, it is disabled.
     */
    private boolean allowDuplicateVerticesInChunk;

    /**
     * Maximum number of stream positions to be cached.
     * This loader keeps track of a set of stream positions that have been
     * parsed on ASCII mode. By keeping a cache of positions loading times can
     * be largely reduced at the expense of using more memory during loading.
     * By default, this is set to 1000000 positions.
     * This only has effect on ASCII PLY files. For binary PLY files this
     * setting is ignored.
     */
    private long maxStreamPositions;

    /**
     * Indicates whether faces having more than 3 vertices are triangulated.
     * When disabled, such faces are skipped and counted in
     * {@link #skippedFaces}.
     */
    private boolean triangulationEnabled = DEFAULT_TRIANGULATION_ENABLED;

    /**
     * Method used to triangulate faces having more than 3 vertices.
     */
    private TriangulatorMethod triangulatorMethod = DEFAULT_TRIANGULATOR_METHOD;

    /**
     * Indicates whether loading continues when the triangulation of a face
     * fails. If false, a {@link GeometryDataException} is raised instead.
     */
    private boolean continueIfTriangulationError = DEFAULT_CONTINUE_IF_TRIANGULATION_ERROR;

    /**
     * Indicates whether extra scalar vertex properties are returned as vertex attributes.
     */
    private boolean extraAttributesEnabled = DEFAULT_EXTRA_ATTRIBUTES_ENABLED;

    /**
     * Indicates whether the {@code edge} element is returned as chunks of lines.
     */
    private boolean edgesEnabled = DEFAULT_EDGES_ENABLED;

    /**
     * Indicates whether the colors of faces are applied to their vertices.
     */
    private boolean faceColorsEnabled = DEFAULT_FACE_COLORS_ENABLED;

    /**
     * Number of faces skipped during the last load because they were not
     * triangulated (triangulation disabled or failed).
     */
    private long skippedFaces;

    /**
     * Constructor.
     */
    public PLYReader() {
        fileAccess = null;
        header = null;
        validStream = false;
        validityChecked = false;
        readerIterator = null;
        allowDuplicateVerticesInChunk = DEFAULT_ALLOW_DUPLICATE_VERTICES_IN_CHUNK;
        maxStreamPositions = DEFAULT_MAX_STREAM_POSITIONS;
    }

    /**
     * Constructor.
     *
     * @param maxVerticesInChunk Indicates maximum number of vertices to keep in
     *                           a chunk of data.
     * @throws IllegalArgumentException Raised if maximum number of vertices is
     *                                  smaller than MIN_MAX_VERTICES_IN_CHUNK.
     */
    public PLYReader(final int maxVerticesInChunk) {
        fileAccess = null;
        header = null;
        validStream = false;
        validityChecked = false;
        readerIterator = null;
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
        allowDuplicateVerticesInChunk = DEFAULT_ALLOW_DUPLICATE_VERTICES_IN_CHUNK;
        maxStreamPositions = DEFAULT_MAX_STREAM_POSITIONS;
    }

    /**
     * Constructor.
     *
     * @param maxVerticesInChunk            Indicates maximum number of vertices to keep in
     *                                      a chunk of data.
     * @param allowDuplicateVerticesInChunk Indicates whether duplicate vertices
     *                                      in a chunk are allowed.
     * @throws IllegalArgumentException Raised if maximum number of vertices is
     *                                  smaller than MIN_MAX_VERTICES_IN_CHUNK.
     */
    public PLYReader(final int maxVerticesInChunk, final boolean allowDuplicateVerticesInChunk) {
        fileAccess = null;
        header = null;
        validStream = false;
        validityChecked = false;
        readerIterator = null;
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
        internalSetAllowDuplicateVerticesInChunk(allowDuplicateVerticesInChunk);
        maxStreamPositions = DEFAULT_MAX_STREAM_POSITIONS;
    }

    /**
     * Constructor.
     *
     * @param maxVerticesInChunk            Indicates maximum number of vertices to keep in
     *                                      a chunk of data.
     * @param allowDuplicateVerticesInChunk Indicates whether duplicate vertices
     *                                      in a chunk are allowed.
     * @param maxStreamPositions            Maximum number of stream positions to be
     *                                      cached.
     * @throws IllegalArgumentException Raised if maximum number of vertices is
     *                                  smaller than MIN_MAX_VERTICES_IN_CHUNK or if maximum stream positions is
     *                                  smaller than MIN_STREAM_POSITIONS.
     */
    public PLYReader(final int maxVerticesInChunk, final boolean allowDuplicateVerticesInChunk,
                     final long maxStreamPositions) {
        fileAccess = null;
        header = null;
        validStream = false;
        validityChecked = false;
        readerIterator = null;
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
        internalSetAllowDuplicateVerticesInChunk(allowDuplicateVerticesInChunk);
        internalSetMaxStreamPositions(maxStreamPositions);
    }

    /**
     * Constructor.
     *
     * @param f file to be loaded.
     * @throws IOException if file does not exist or cannot be loaded.
     */
    public PLYReader(final File f) throws IOException {
        super(f);
        header = null;
        validStream = false;
        validityChecked = false;
        readerIterator = null;
        allowDuplicateVerticesInChunk = DEFAULT_ALLOW_DUPLICATE_VERTICES_IN_CHUNK;
        maxStreamPositions = DEFAULT_MAX_STREAM_POSITIONS;
    }

    /**
     * Constructor.
     *
     * @param f                  file to be loaded.
     * @param maxVerticesInChunk Indicates maximum number of vertices to keep in
     *                           a chunk of data.
     * @throws IllegalArgumentException Raised if maximum number of vertices is
     *                                  smaller than MIN_MAX_VERTICES_IN_CHUNK.
     * @throws IOException              if file does not exist or cannot be loaded.
     */
    public PLYReader(final File f, final int maxVerticesInChunk) throws IOException {
        super(f);
        header = null;
        validStream = false;
        validityChecked = false;
        readerIterator = null;
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
        allowDuplicateVerticesInChunk = DEFAULT_ALLOW_DUPLICATE_VERTICES_IN_CHUNK;
        maxStreamPositions = DEFAULT_MAX_STREAM_POSITIONS;
    }

    /**
     * Constructor.
     *
     * @param f                             file to be loaded.
     * @param maxVerticesInChunk            Indicates maximum number of vertices to keep in
     *                                      a chunk of data.
     * @param allowDuplicateVerticesInChunk Indicates whether duplicate vertices
     *                                      in a chunk are allowed.
     * @throws IllegalArgumentException Raised if maximum number of vertices is
     *                                  smaller than MIN_MAX_VERTICES_IN_CHUNK.
     * @throws IOException              if file does not exist or cannot be loaded.
     */
    public PLYReader(final File f, final int maxVerticesInChunk, final boolean allowDuplicateVerticesInChunk)
            throws IOException {
        super(f);
        header = null;
        validStream = false;
        validityChecked = false;
        readerIterator = null;
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
        internalSetAllowDuplicateVerticesInChunk(allowDuplicateVerticesInChunk);
        maxStreamPositions = DEFAULT_MAX_STREAM_POSITIONS;
    }

    /**
     * Constructor.
     *
     * @param f                             file to be loaded.
     * @param maxVerticesInChunk            Indicates maximum number of vertices to keep in
     *                                      a chunk of data.
     * @param allowDuplicateVerticesInChunk Indicates whether duplicate vertices
     *                                      in a chunk are allowed.
     * @param maxStreamPositions            Maximum number of stream positions to be
     *                                      cached.
     * @throws IllegalArgumentException Raised if maximum number of vertices is
     *                                  smaller than MIN_MAX_VERTICES_IN_CHUNK or if maximum stream positions is
     *                                  smaller than MIN_STREAM_POSITIONS.
     * @throws IOException              if file does not exist or cannot be loaded.
     */
    public PLYReader(final File f, final int maxVerticesInChunk, final boolean allowDuplicateVerticesInChunk,
                     final long maxStreamPositions) throws IOException {
        super(f);
        header = null;
        validStream = false;
        validityChecked = false;
        readerIterator = null;
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
        internalSetAllowDuplicateVerticesInChunk(allowDuplicateVerticesInChunk);
        internalSetMaxStreamPositions(maxStreamPositions);
    }

    /**
     * Constructor.
     *
     * @param listener listener to notify start, end and progress events.
     */
    public PLYReader(final GeometryReaderListener listener) {
        super(listener);
        fileAccess = null;
        header = null;
        validStream = false;
        validityChecked = false;
        readerIterator = null;
        allowDuplicateVerticesInChunk = DEFAULT_ALLOW_DUPLICATE_VERTICES_IN_CHUNK;
        maxStreamPositions = DEFAULT_MAX_STREAM_POSITIONS;
    }

    /**
     * Constructor.
     *
     * @param listener           listener to notify start, end and progress events.
     * @param maxVerticesInChunk Indicates maximum number of vertices to keep in
     *                           a chunk of data.
     * @throws IllegalArgumentException Raised if maximum number of vertices is
     *                                  smaller than MIN_MAX_VERTICES_IN_CHUNK.
     */
    public PLYReader(final GeometryReaderListener listener, final int maxVerticesInChunk) {
        super(listener);
        fileAccess = null;
        header = null;
        validStream = false;
        validityChecked = false;
        readerIterator = null;
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
        allowDuplicateVerticesInChunk = DEFAULT_ALLOW_DUPLICATE_VERTICES_IN_CHUNK;
        maxStreamPositions = DEFAULT_MAX_STREAM_POSITIONS;
    }

    /**
     * Constructor.
     *
     * @param listener                      listener to notify start, end and progress events.
     * @param maxVerticesInChunk            Indicates maximum number of vertices to keep in
     *                                      a chunk of data.
     * @param allowDuplicateVerticesInChunk Indicates whether duplicate vertices
     *                                      in a chunk are allowed.
     * @throws IllegalArgumentException Raised if maximum number of vertices is
     *                                  smaller than MIN_MAX_VERTICES_IN_CHUNK.
     */
    public PLYReader(final GeometryReaderListener listener, final int maxVerticesInChunk,
                     final boolean allowDuplicateVerticesInChunk) {
        super(listener);
        fileAccess = null;
        header = null;
        validStream = false;
        validityChecked = false;
        readerIterator = null;
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
        internalSetAllowDuplicateVerticesInChunk(allowDuplicateVerticesInChunk);
        maxStreamPositions = DEFAULT_MAX_STREAM_POSITIONS;
    }

    /**
     * Constructor.
     *
     * @param listener                      listener to notify start, end and progress events.
     * @param maxVerticesInChunk            Indicates maximum number of vertices to keep in
     *                                      a chunk of data.
     * @param allowDuplicateVerticesInChunk Indicates whether duplicate vertices
     *                                      in a chunk are allowed.
     * @param maxStreamPositions            Maximum number of stream positions to be
     *                                      cached.
     * @throws IllegalArgumentException Raised if maximum number of vertices is
     *                                  smaller than MIN_MAX_VERTICES_IN_CHUNK or if maximum stream positions is
     *                                  smaller than MIN_STREAM_POSITIONS.
     */
    public PLYReader(final GeometryReaderListener listener, final int maxVerticesInChunk,
                     final boolean allowDuplicateVerticesInChunk, final long maxStreamPositions) {
        super(listener);
        fileAccess = null;
        header = null;
        validStream = false;
        validityChecked = false;
        readerIterator = null;
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
        internalSetAllowDuplicateVerticesInChunk(allowDuplicateVerticesInChunk);
        internalSetMaxStreamPositions(maxStreamPositions);
    }

    /**
     * Constructor.
     *
     * @param f        file to be loaded.
     * @param listener listener to notify start, end and progress events.
     * @throws IOException if file does not exist or cannot be loaded.
     */
    public PLYReader(final File f, final GeometryReaderListener listener) throws IOException {
        super(f, listener);
        header = null;
        validStream = false;
        validityChecked = false;
        readerIterator = null;
        allowDuplicateVerticesInChunk = DEFAULT_ALLOW_DUPLICATE_VERTICES_IN_CHUNK;
        maxStreamPositions = DEFAULT_MAX_STREAM_POSITIONS;
    }

    /**
     * Constructor.
     *
     * @param f                  file to be loaded.
     * @param listener           listener to notify start, end and progress events.
     * @param maxVerticesInChunk Indicates maximum number of vertices to keep in
     *                           a chunk of data.
     * @throws IllegalArgumentException Raised if maximum number of vertices is
     *                                  smaller than MIN_MAX_VERTICES_IN_CHUNK.
     * @throws IOException              if file does not exist or cannot be loaded.
     */
    public PLYReader(final File f, final GeometryReaderListener listener, final int maxVerticesInChunk)
            throws IOException {
        super(f, listener);
        header = null;
        validStream = false;
        validityChecked = false;
        readerIterator = null;
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
        allowDuplicateVerticesInChunk = DEFAULT_ALLOW_DUPLICATE_VERTICES_IN_CHUNK;
        maxStreamPositions = DEFAULT_MAX_STREAM_POSITIONS;
    }

    /**
     * Constructor.
     *
     * @param f                             file to be loaded.
     * @param listener                      listener to notify start, end and progress events.
     * @param maxVerticesInChunk            Indicates maximum number of vertices to keep in
     *                                      a chunk of data.
     * @param allowDuplicateVerticesInChunk Indicates whether duplicate vertices
     *                                      in a chunk are allowed.
     * @throws IllegalArgumentException Raised if maximum number of vertices is
     *                                  smaller than MIN_MAX_VERTICES_IN_CHUNK.
     * @throws IOException              if file does not exist or cannot be loaded.
     */
    public PLYReader(final File f, final GeometryReaderListener listener, final int maxVerticesInChunk,
                     final boolean allowDuplicateVerticesInChunk) throws IOException {
        super(f, listener);
        header = null;
        validStream = false;
        validityChecked = false;
        readerIterator = null;
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
        internalSetAllowDuplicateVerticesInChunk(allowDuplicateVerticesInChunk);
        maxStreamPositions = DEFAULT_MAX_STREAM_POSITIONS;
    }

    /**
     * Constructor.
     *
     * @param f                             file to be loaded.
     * @param listener                      listener to notify start, end and progress events.
     * @param maxVerticesInChunk            Indicates maximum number of vertices to keep in
     *                                      a chunk of data.
     * @param allowDuplicateVerticesInChunk Indicates whether duplicate vertices
     *                                      in a chunk are allowed.
     * @param maxStreamPositions            Maximum number of stream positions to be
     *                                      cached.
     * @throws IllegalArgumentException Raised if maximum number of vertices is
     *                                  smaller than MIN_MAX_VERTICES_IN_CHUNK or if maximum stream positions is
     *                                  smaller than MIN_STREAM_POSITIONS.
     * @throws IOException              if file does not exist or cannot be loaded.
     */
    public PLYReader(final File f, final GeometryReaderListener listener, final int maxVerticesInChunk,
                     final boolean allowDuplicateVerticesInChunk, final long maxStreamPositions) throws IOException {
        super(f, listener);
        header = null;
        validStream = false;
        validityChecked = false;
        readerIterator = null;
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
        internalSetAllowDuplicateVerticesInChunk(allowDuplicateVerticesInChunk);
        internalSetMaxStreamPositions(maxStreamPositions);
    }

    /**
     * Determines whether duplicate vertices in a chunk are allowed. By allowing
     * duplicate vertices, PLY loading can be speed up a little bit at the
     * expense of getting larger sets of data which will contain redundant
     * vertices. If your environment is memory constrained, this should be
     * disabled. By default, it is disabled.
     *
     * @return Determines whether duplicate vertices in a chunk are allowed.
     */
    public boolean areDuplicateVerticesInChunkAllowed() {
        return allowDuplicateVerticesInChunk;
    }

    /**
     * Sets whether duplicate vertices in a chunk are allowed. By allowing
     * duplicate vertices, PLY loading can be speed up a little bit at the
     * expense of getting larger sets of data which will contain redundant
     * vertices. If your environment is memory constrained, this should be
     * disabled. By default, it is disabled.
     *
     * @param allow Indicates whether duplicates will be allowed or not.
     * @throws LockedException Raised if this instance is locked because loading
     *                         is in progress.
     */
    public void setAllowDuplicateVerticesInChunk(final boolean allow) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        internalSetAllowDuplicateVerticesInChunk(allow);
    }

    /**
     * Returns maximum number of stream positions to be cached.
     * This loader keeps track of a set of stream positions that have been
     * parsed on ASCII mode. By keeping a cache of positions loading times can
     * be largely reduced at the expense of using more memory during loading.
     * By default, this is set to 1000000 positions.
     * This only has effect on ASCII PLY files. For binary PLY files this
     * setting is ignored.
     *
     * @return maximum number of stream positions to be cached.
     */
    public long getMaxStreamPositions() {
        return maxStreamPositions;
    }

    /**
     * Sets maximum number of stream positions to be cached.
     * This loader keeps track of a set of stream positions that have been
     * parsed on ASCII mode. By keeping a cache of positions loading times can
     * be largely reduced at the expense of using more memory during loading.
     * By default, this is set to 1000000 positions.
     * This only has effect on ASCII PLY files. For binary PLY files this
     * setting is ignored.
     *
     * @param maxStreamPositions Maximum number of stream positions to be cached.
     * @throws IllegalArgumentException Raised if provided value is lower than
     *                                  DEFAULT_MAX_STREAM_POSITIONS.
     * @throws LockedException          Raised if this instance is locked because loading
     *                                  is in progress.
     */
    public void setMaxStreamPositions(final long maxStreamPositions) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        internalSetMaxStreamPositions(maxStreamPositions);
    }

    /**
     * Determines whether faces having more than 3 vertices are triangulated.
     * When disabled, such faces are skipped and counted (see
     * {@link #getSkippedFaces()}), and loading fails with a
     * {@link GeometryDataException} if {@link #isContinueIfTriangulationError()} is
     * false. By default, it is enabled.
     *
     * @return true if faces are triangulated, false if they are skipped.
     */
    public boolean isTriangulationEnabled() {
        return triangulationEnabled;
    }

    /**
     * Sets whether faces having more than 3 vertices are triangulated.
     * When disabled, such faces are skipped and counted (see
     * {@link #getSkippedFaces()}), and loading fails with a
     * {@link GeometryDataException} if {@link #isContinueIfTriangulationError()} is
     * false.
     *
     * @param triangulationEnabled true to triangulate faces, false to skip them.
     * @throws LockedException Raised if this instance is locked because loading
     *                         is in progress.
     */
    public void setTriangulationEnabled(final boolean triangulationEnabled) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        this.triangulationEnabled = triangulationEnabled;
    }

    /**
     * Determines whether extra scalar vertex properties (the ones that are not coordinates, normals, colors or
     * texture coordinates, such as {@code confidence}, {@code intensity} or {@code opacity}) are returned as
     * {@link VertexAttribute} of one component, named as the property. List properties are always dropped, and
     * when a name is repeated the first property is kept. By default, it is enabled.
     *
     * @return true if extra vertex properties are read, false if they are dropped.
     */
    public boolean isExtraAttributesEnabled() {
        return extraAttributesEnabled;
    }

    /**
     * Sets whether extra scalar vertex properties are returned as vertex attributes.
     *
     * @param extraAttributesEnabled true to read extra vertex properties, false to drop them.
     * @throws LockedException Raised if this instance is locked because loading
     *                         is in progress.
     */
    public void setExtraAttributesEnabled(final boolean extraAttributesEnabled) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        this.extraAttributesEnabled = extraAttributesEnabled;
    }

    /**
     * Determines whether the {@code edge} element is read. When enabled, after the faces (or the points of a point
     * cloud) the loader returns chunks of type {@link PrimitiveType#LINES} built from the scalar properties
     * {@code vertex1} and {@code vertex2} of each edge, with the same vertex data as the other chunks. Other
     * properties of edges are dropped. Finding the element can require reading the file once more, so when it is
     * disabled the element is skipped without any extra reading. By default, it is disabled.
     *
     * @return true if edges are read, false if they are skipped.
     */
    public boolean isEdgesEnabled() {
        return edgesEnabled;
    }

    /**
     * Sets whether the {@code edge} element is read and returned as chunks of lines.
     *
     * @param edgesEnabled true to read edges, false to skip them.
     * @throws LockedException Raised if this instance is locked because loading
     *                         is in progress.
     */
    public void setEdgesEnabled(final boolean edgesEnabled) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        this.edgesEnabled = edgesEnabled;
    }

    /**
     * Determines whether the colors of faces are read. When enabled and the {@code face} element has the scalar
     * properties {@code red}, {@code green} and {@code blue} (and optionally {@code alpha}), each vertex of a face
     * takes the color of that face, which wins over the color of the vertex (the alpha of the vertex is kept when
     * faces have no {@code alpha}). Values are converted as the colors of vertices are. Two faces only share a vertex
     * of a chunk when they also have the same color, so enabling this setting can increase the number of vertices.
     * By default, it is disabled.
     *
     * @return true if colors of faces are read, false if they are ignored.
     */
    public boolean isFaceColorsEnabled() {
        return faceColorsEnabled;
    }

    /**
     * Sets whether the colors of faces are applied to their vertices.
     *
     * @param faceColorsEnabled true to read colors of faces, false to ignore them.
     * @throws LockedException Raised if this instance is locked because loading
     *                         is in progress.
     */
    public void setFaceColorsEnabled(final boolean faceColorsEnabled) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        this.faceColorsEnabled = faceColorsEnabled;
    }

    /**
     * Gets the method used to triangulate faces having more than 3 vertices.
     * By default, it is {@link #DEFAULT_TRIANGULATOR_METHOD}.
     *
     * @return triangulator method.
     */
    public TriangulatorMethod getTriangulatorMethod() {
        return triangulatorMethod;
    }

    /**
     * Sets the method used to triangulate faces having more than 3 vertices.
     * <p>
     * Available methods are {@link TriangulatorMethod#VAN_GOGH_TRIANGULATOR},
     * {@link TriangulatorMethod#DELAUNAY_TRIANGULATOR},
     * {@link TriangulatorMethod#CONSTRAINED_DELAUNAY_TRIANGULATOR},
     * {@link TriangulatorMethod#CONVEX_HULL_TRIANGULATOR},
     * {@link TriangulatorMethod#ALPHA_SHAPE_TRIANGULATOR},
     * {@link TriangulatorMethod#COCONE_TRIANGULATOR} and
     * {@link TriangulatorMethod#AUTOMATIC_TRIANGULATOR}. Faces are polygons whose
     * boundary must be preserved, hence the point cloud methods
     * ({@code CONVEX_HULL_TRIANGULATOR}, {@code ALPHA_SHAPE_TRIANGULATOR} and
     * {@code COCONE_TRIANGULATOR}) behave like
     * {@code CONSTRAINED_DELAUNAY_TRIANGULATOR} for faces.
     *
     * @param triangulatorMethod triangulator method.
     * @throws IllegalArgumentException Raised if provided method is null.
     * @throws LockedException          Raised if this instance is locked because loading
     *                                  is in progress.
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
     * Determines whether loading continues when a face cannot be triangulated
     * (for instance because it is degenerate) or when it is skipped because
     * triangulation is disabled. If true, the face is skipped and counted (see
     * {@link #getSkippedFaces()}). If false, loading fails with a
     * {@link GeometryDataException}. By default, it is true.
     *
     * @return true if loading continues, false if loading fails.
     */
    public boolean isContinueIfTriangulationError() {
        return continueIfTriangulationError;
    }

    /**
     * Sets whether loading continues when a face cannot be triangulated
     * (for instance because it is degenerate) or when it is skipped because
     * triangulation is disabled. If true, the face is skipped and counted (see
     * {@link #getSkippedFaces()}). If false, loading fails with a
     * {@link GeometryDataException}.
     *
     * @param continueIfTriangulationError true to continue loading, false to
     *                                     fail.
     * @throws LockedException Raised if this instance is locked because loading
     *                         is in progress.
     */
    public void setContinueIfTriangulationError(final boolean continueIfTriangulationError)
            throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        this.continueIfTriangulationError = continueIfTriangulationError;
    }

    /**
     * Gets the number of faces skipped during the last load because they have
     * more than 3 vertices and triangulation is disabled, or because their
     * triangulation failed and {@link #isContinueIfTriangulationError()} is
     * true. The counter is reset each time {@link #read()} is called.
     *
     * @return number of skipped faces.
     */
    public long getSkippedFaces() {
        return skippedFaces;
    }

    /**
     * Indicates it this loader has enough parameters to start the loading
     * process.
     *
     * @return True if ready, false otherwise.
     */
    @Override
    public boolean isReady() {
        return hasFile();
    }

    /**
     * Returns mesh format supported by this loader, which is {@link GeometryFormat#PLY}.
     *
     * @return Format supported by this loader, which is {@link GeometryFormat#PLY}.
     */
    @Override
    public GeometryFormat getGeometryFormat() {
        return GeometryFormat.PLY;
    }

    /**
     * Reads the header of provided file and determines whether file is valid or
     * not.
     *
     * @return True if file is a valid PLY file, false otherwise.
     * @throws LockedException Raised if this instance is locked because loading
     *                         is in progress.
     * @throws IOException     if an i/O error occurs.
     */
    @Override
    public boolean isValidFile() throws LockedException, IOException {
        if (isLocked()) {
            throw new LockedException();
        }

        if (fileAccess == null) {
            throw new IOException();
        }

        setLocked(true);
        try {
            readHeader();
        } catch (final GeometryDataException | BufferUnderflowException ex) {
            validStream = false;
        } finally {
            setLocked(false);
        }
        return validStream;
    }

    /**
     * Starts the loading process.
     * This method reads the file header, checks its validity and prepares an
     * iterator so the loading process can be carried in an iterative process.
     *
     * @return Iterator to load the file in small chunks of data.
     * @throws LockedException       Raised if this instance is locked because loading
     *                               is in progress.
     * @throws NotReadyException     raised if this instance is not yet ready
     *                               because not enough parameters have been set.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException Raised if file is not a valid PLY or is corrupted.
     */
    @Override
    public DataChunkIterator read() throws LockedException, NotReadyException, IOException, GeometryDataException {
        if (!isReady()) {
            throw new NotReadyException();
        }

        readFromStream();
        return readerIterator;
    }

    /**
     * Gets the materials created from the texture files declared in the header of the file being loaded.
     *
     * @return materials of the last load, empty if there are none or nothing has been loaded.
     */
    @Override
    List<Material> getTextureMaterials() {
        return readerIterator != null ? readerIterator.materials : List.of();
    }

    /**
     * Abandons the loading process, if any. The header must be read again in
     * the next loading, because the stream is restarted.
     */
    @Override
    void abandonReading() {
        validityChecked = false;
        super.abandonReading();
    }

    /**
     * Internal method to set whether duplicate vertices in a chunk are allowed.
     * By allowing duplicate vertices, PLY loading can be speed up a little bit
     * at the expense of getting larger sets of data which will contain
     * redundant vertices. If your environment is memory constrained, this
     * should be disabled. By default, it is disabled.
     *
     * @param allow Indicates whether duplicates will be allowed or not.
     */
    private void internalSetAllowDuplicateVerticesInChunk(final boolean allow) {
        allowDuplicateVerticesInChunk = allow;
    }

    /**
     * Internal method to set maximum number of stream positions to be cached.
     * This loader keeps track of a set of stream positions that have been
     * parsed on ASCII mode. By keeping a cache of positions loading times can
     * be largely reduced at the expense of using more memory during loading.
     * By default, this is set to 1000000 positions.
     * This only has effect on ASCII PLY files. For binary PLY files this
     * setting is ignored.
     *
     * @param newMaxStreamPositions Maximum number of stream positions to be cached.
     * @throws IllegalArgumentException Raised if provided value is lower than
     *                                  DEFAULT_MAX_STREAM_POSITIONS.
     */
    private void internalSetMaxStreamPositions(final long newMaxStreamPositions) {
        if (newMaxStreamPositions < MIN_STREAM_POSITIONS) {
            throw new IllegalArgumentException();
        }

        maxStreamPositions = newMaxStreamPositions;
    }

    /**
     * Reads header of provided file and initializes iterator to read data
     * chunks of this file.
     *
     * @throws LockedException       Raised if this instance is locked because loading
     *                               is in progress.
     * @throws IOException           if an i/O error occurs.
     * @throws GeometryDataException Raised if file is not a valid PLY or is corrupted
     */
    private void readFromStream() throws LockedException, IOException, GeometryDataException {

        if (isLocked()) {
            throw new LockedException();
        }

        setLocked(true);
        skippedFaces = 0;
        if (listener != null) {
            listener.onReadStart(this);
        }

        // do not leave this loader locked if file cannot be loaded
        readerIterator = readReleasingLockOnFailure(() -> {
            if (fileAccess == null) {
                throw new IOException();
            }

            if (!validityChecked) {
                readHeader();
            }
            if (!validStream) {
                throw new GeometryDataException();
            }

            try {
                return new PLYReaderIterator(this);
            } catch (final CorruptValueException e) {
                // a value could not be parsed, hence file is corrupted
                throw new GeometryDataException(e);
            }
        });
        readerIterator.setListener(new DataChunkIteratorListenerImpl(this));
    }

    /**
     * Reads the header of provided file.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException Raised if file is not a valid PLY or is
     *                               corrupted.
     */
    private void readHeader() throws IOException, GeometryDataException {
        if (fileAccess == null) {
            throw new IOException();
        }

        validityChecked = true;

        // first line must be equal to string "ply"
        var str = fileAccess.readLine();

        if (!"ply".equals(str) || fileAccess.isEndOfStream()) {
            validStream = false;
            throw new GeometryDataException();
        }

        // second line contains format (i.e: format ascii 1.0)
        // must start with "format" word
        do {
            // loop is to avoid empty strings
            // (because of duplicate spaces or carriage returns)
            str = readWordOrEmpty();
        } while (str.isEmpty() && !fileAccess.isEndOfStream());

        if (!"format".equals(str) || fileAccess.isEndOfStream()) {
            validStream = false;
            throw new GeometryDataException();
        }

        // next to format word comes storage mode
        do {
            // loop to avoid empty strings
            str = readWordOrEmpty();
        } while (str.isEmpty() && !fileAccess.isEndOfStream());

        if (fileAccess.isEndOfStream()) {
            validStream = false;
            throw new GeometryDataException();
        }

        final var storageMode = switch (str) {
            case "ascii" ->
                // ASCII storage mode
                    PLYStorageMode.PLY_ASCII;
            case "binary_big_endian" ->
                // Binary big endian storage mode
                    PLYStorageMode.PLY_BIG_ENDIAN;
            case "binary_little_endian" ->
                // Binary little endian storage mode
                    PLYStorageMode.PLY_LITTLE_ENDIAN;
            default -> {
                // non supported storage mode
                validStream = false;
                throw new GeometryDataException();
            }
        };

        // next comes version (always must be 1.0)
        do {
            // loop to avoid empty strings
            str = readWordOrEmpty();
        } while (str.isEmpty() && !fileAccess.isEndOfStream());

        if (!"1.0".equals(str) || fileAccess.isEndOfStream()) {
            validStream = false;
            throw new GeometryDataException();
        }

        // instantiate header member
        header = new PLYHeader();
        // set storage mode
        header.setStorageMode(storageMode);

        // read until we find the line end_header
        var endOfHeader = false;
        PLYElement lastElement = null;
        PLYProperty property;
        do {
            do {
                // loop to avoid empty strings
                str = readWordOrEmpty();
            } while (str.isEmpty() && !fileAccess.isEndOfStream());

            if ("comment".equals(str)) {
                // if word is "comment", read until end of line
                str = fileAccess.readLine();
                // add comment to list of comments in header
                header.getComments().add(str);
            } else if ("obj_info".equals(str)) {
                // if word is "obj_info", read until end of line
                str = fileAccess.readLine();
                // add obj_info to list of obj_infos in header
                header.getObjInfos().add(str);
            } else if (str.endsWith("element")) {
                // and element has been found. We read its information and
                // add it to the list of elements

                // next word contains element name
                do {
                    // loop to avoid empty strings
                    str = readWordOrEmpty();
                } while (str.isEmpty() && !fileAccess.isEndOfStream());

                if (fileAccess.isEndOfStream()) {
                    validStream = false;
                    throw new GeometryDataException();
                }

                final var elementName = str;

                // next word contains number of instances of this element
                do {
                    str = readWordOrEmpty();
                } while (str.isEmpty() && !fileAccess.isEndOfStream());

                if (fileAccess.isEndOfStream()) {
                    validStream = false;
                    throw new GeometryDataException();
                }

                final long elementInstances;
                try {
                    elementInstances = Long.parseLong(str);
                } catch (NumberFormatException e) {
                    throw new IOException(e);
                }

                if (elementInstances < 0) {
                    // number of instances cannot be negative
                    validStream = false;
                    throw new GeometryDataException();
                }

                // instantiate element
                lastElement = new PLYElement(elementName, elementInstances);

                // add element to header
                header.getElements().add(lastElement);
            } else if ("property".equals(str)) {
                // a property for last element that has been found. We read its
                // information and add it to the element

                if (lastElement == null) {
                    // no previous element was defined
                    validStream = false;
                    throw new GeometryDataException();
                }

                // read next word
                do {
                    // loop to avoid empty strings
                    str = readWordOrEmpty();
                } while (str.isEmpty() && !fileAccess.isEndOfStream());

                if (fileAccess.isEndOfStream()) {
                    validStream = false;
                    throw new GeometryDataException();
                }

                if ("list".equals(str)) {
                    // property is a list
                    final PLYDataType lengthDataType;
                    final PLYDataType valueDataType;
                    try {
                        // read length data type
                        do {
                            // loop to avoid empty strings
                            str = readWordOrEmpty();
                        } while (str.isEmpty() && !fileAccess.isEndOfStream());

                        if (fileAccess.isEndOfStream()) {
                            validStream = false;
                            throw new GeometryDataException();
                        }

                        lengthDataType = wordToDataType(str);

                        // read value data type
                        do {
                            str = readWordOrEmpty();
                        } while (str.isEmpty() && !fileAccess.isEndOfStream());

                        if (fileAccess.isEndOfStream()) {
                            validStream = false;
                            throw new GeometryDataException();
                        }

                        valueDataType = wordToDataType(str);
                    } catch (final GeometryDataException ex) {
                        // some error was found
                        validStream = false;
                        throw ex;
                    }

                    // read property name
                    do {
                        str = readWordOrEmpty();
                    } while (str.isEmpty() && !fileAccess.isEndOfStream());

                    if (fileAccess.isEndOfStream()) {
                        validStream = false;
                        throw new GeometryDataException();
                    }

                    final var propertyName = str;

                    property = new PLYProperty(propertyName, lengthDataType, valueDataType);
                } else {
                    // property is scalar
                    // word that we have already read should contain value data
                    // type

                    final PLYDataType valueDataType;
                    try {
                        valueDataType = wordToDataType(str);
                    } catch (final GeometryDataException ex) {
                        // invalid data type was found
                        validStream = false;
                        throw ex;
                    }
                    // read property name
                    do {
                        str = readWordOrEmpty();
                    } while (str.isEmpty() && !fileAccess.isEndOfStream());

                    if (fileAccess.isEndOfStream()) {
                        validStream = false;
                        throw new GeometryDataException();
                    }

                    final var propertyName = str;

                    property = new PLYProperty(propertyName, valueDataType);
                }
                try {
                    // add property to last element
                    lastElement.getProperties().add(property);
                } catch (final NotAvailableException ex) {
                    validStream = false;
                    throw new GeometryDataException(ex);
                }
            } else if ("end_header".equals(str)) {
                // end of header has been found
                skipLineFeedAfterCarriageReturn();
                endOfHeader = true;
            } else {
                // something else that cannot be understood
                validStream = false;
                throw new GeometryDataException();
            }
        } while (!endOfHeader);

        validStream = true;
    }

    /**
     * Reading a word consumes a single separator. When the last one was a carriage return, this method also consumes
     * the line feed following it (if any), so that data starts right after the header in files using CRLF.
     *
     * @throws IOException if an I/O error occurs.
     */
    private void skipLineFeedAfterCarriageReturn() throws IOException {
        final var position = fileAccess.getPosition();
        fileAccess.seek(position - 1);
        if (fileAccess.read() == '\r' && fileAccess.read() != '\n') {
            // next byte is already data
            fileAccess.seek(position);
        }
    }

    /**
     * Reads next word of the file. At the end of the stream an empty word is
     * returned instead of null.
     *
     * @return next word or an empty string if end of stream has been reached.
     * @throws IOException if an I/O error occurs.
     */
    private String readWordOrEmpty() throws IOException {
        final var word = fileAccess.readWord();
        return word != null ? word : "";
    }

    /**
     * Converts a word into a data type. If an unsupported word is found then a
     * GeometryDataException is raised.
     *
     * @param word word to be converted.
     * @return DataType obtained from word.
     * @throws GeometryDataException Raised if file is not a valid PLY or is
     *                         corrupted (i.e. an unsupported word is found).
     */
    private PLYDataType wordToDataType(final String word) throws GeometryDataException {
        final var dataType = PLYDataType.forValue(word);
        if (dataType == null) {
            throw new GeometryDataException();
        }
        return dataType;
    }

    /**
     * Decodes the value stored in the temporal buffer as any PLY data type. Each type is read the way the stream
     * listeners store it: unsigned types are held by the next wider signed type.
     *
     * @param type   data type of the value stored in the buffer.
     * @param buffer temporal buffer where the stream listener stored the value.
     * @return decoded value.
     */
    private static double toDouble(final PLYDataType type, final ByteBuffer buffer) {
        return switch (type) {
            case PLY_INT8, PLY_CHAR -> buffer.get(0);
            case PLY_UINT8, PLY_UCHAR, PLY_INT16, PLY_SHORT -> buffer.getShort(0);
            case PLY_UINT16, PLY_USHORT, PLY_INT32, PLY_INT -> buffer.getInt(0);
            case PLY_UINT32, PLY_UINT -> buffer.getLong(0);
            case PLY_FLOAT32, PLY_FLOAT -> buffer.getFloat(0);
            case PLY_FLOAT64, PLY_DOUBLE -> buffer.getDouble(0);
        };
    }

    /**
     * Raised when a value stored as text in an ASCII PLY file cannot be
     * parsed (e.g. because file is truncated or corrupted). It extends
     * {@link IOException} because of the signature of
     * {@link PLYReadValueFromStreamListener}, and it is converted into a
     * {@link GeometryDataException} while iterating the file.
     */
    private static class CorruptValueException extends IOException {

        /**
         * Constructor.
         *
         * @param cause cause of this exception.
         */
        CorruptValueException(final Throwable cause) {
            super(cause);
        }
    }

    /**
     * Internal listener to be notified when loading process finishes.
     * This listener is used to free resources when loading process finishes.
     */
    private class DataChunkIteratorListenerImpl implements DataChunkIteratorListener {

        /**
         * Reference to GeometryReader loading PLY file.
         */
        private final PLYReader reader;

        /**
         * Constructor.
         *
         * @param reader reference to GeometryReader.
         */
        DataChunkIteratorListenerImpl(final PLYReader reader) {
            this.reader = reader;
        }

        /**
         * Called when a loader iterator has no more data to be read.
         *
         * @param iterator Iterator loading a file.
         */
        @Override
        public void onIteratorFinished(final DataChunkIterator iterator) {
            // because iterator is finished, we should allow subsequent calls to
            // load method
            try {
                // attempt restart stream to current position
                fileAccess.seek(0);
            } catch (final Exception ignored) {
                // operation is attempted, if it fails it is ignored
            }

            // on subsequent calls
            // reset in case we want to read more data
            validityChecked = false;
            if (listener != null) {
                listener.onReadEnd(reader);
            }
            setLocked(false);
        }
    }

    /**
     * Internal implementation of a loader iterator for PLY files.
     */
    private class PLYReaderIterator implements DataChunkIterator {

        /**
         * Reference to a PLYReader.
         */
        private final PLYReader reader;

        /**
         * Triangulator of faces having more than 3 vertices. It is null when
         * triangulation is disabled.
         */
        private final FaceTriangulator faceTriangulator;

        /**
         * Number of elements in a list property.
         */
        private int listElems;

        /**
         * Last x vertex coordinate that was read.
         */
        private float coordX;

        /**
         * Last y vertex coordinate that was read.
         */
        private float coordY;

        /**
         * Last z vertex coordinate that was read.
         */
        private float coordZ;

        /**
         * Last red color component that was read.
         */
        private short red;

        /**
         * Last green color component that was read.
         */
        private short green;

        /**
         * Last blue color component that was read.
         */
        private short blue;

        /**
         * Last alpha color component that was read.
         */
        private short alpha;

        /**
         * Last normal x component that was red.
         */
        private float nX;

        /**
         * Last normal y component that was read.
         */
        private float nY;

        /**
         * Last normal z component that was read.
         */
        private float nZ;

        /**
         * Last vertex index that was read.
         */
        private long index;

        /**
         * Last horizontal texture coordinate that was read.
         */
        private float texU;

        /**
         * Last vertical texture coordinate that was read.
         */
        private float texV;

        // coordinates for bounding box in a chunk

        /**
         * Minimum x coordinate of all vertices that have been read so far in
         * current chunk of data.
         */
        private float minX;

        /**
         * Minimum y coordinate of all vertices that have been read so far in
         * current chunk of data.
         */
        private float minY;

        /**
         * Minimum z coordinate of all vertices that have been read so far in
         * current chunk of data.
         */
        private float minZ;

        /**
         * Maximum x coordinate of all vertices that have been read so far in
         * current chunk of data.
         */
        private float maxX;

        /**
         * Maximum y coordinate of all vertices that have been read so far in
         * current chunk of data.
         */
        private float maxY;

        /**
         * Maximum z coordinate of all vertices that have been read so far in
         * current chunk of data.
         */
        private float maxZ;

        /**
         * Indicates whether file contains vertices.
         */
        private boolean verticesAvailable;

        /**
         * Indicates whether file contains colors.
         */
        private boolean colorsAvailable;

        /**
         * Indicates whether file contains vertex indices.
         */
        private boolean indicesAvailable;

        /**
         * Indicates whether file contains normals.
         */
        private boolean normalsAvailable;

        /**
         * Indicates whether chunks have texture coordinates, either because vertices have them or because faces
         * have a list of texture coordinates.
         */
        private boolean textureCoordinatesAvailable;

        /**
         * Face list property containing the texture coordinates of each corner ({@code texcoord}). It is null when
         * the file has no such list or no faces.
         */
        private PLYProperty texcoordProperty;

        /**
         * Face scalar property containing the number of the texture of the face ({@code texnumber}). It is null when
         * the file has no such property.
         */
        private PLYProperty texnumberProperty;

        /**
         * Scalar face property containing the red component of the color of the face. It is null when colors of faces
         * are disabled or not available.
         */
        private PLYProperty faceRedProperty;

        /**
         * Scalar face property containing the green component of the color of the face. It is null when colors of
         * faces are disabled or not available.
         */
        private PLYProperty faceGreenProperty;

        /**
         * Scalar face property containing the blue component of the color of the face. It is null when colors of
         * faces are disabled or not available.
         */
        private PLYProperty faceBlueProperty;

        /**
         * Scalar face property containing the alpha component of the color of the face. It is null when colors of
         * faces are disabled or faces have no alpha.
         */
        private PLYProperty faceAlphaProperty;

        /**
         * Indicates whether faces are read with a color that is applied to their vertices.
         */
        private boolean faceColorsActive;

        /**
         * Red component of the face being added to the chunk.
         */
        private short faceRed;

        /**
         * Green component of the face being added to the chunk.
         */
        private short faceGreen;

        /**
         * Blue component of the face being added to the chunk.
         */
        private short faceBlue;

        /**
         * Alpha component of the face being added to the chunk.
         */
        private short faceAlpha;

        /**
         * Materials created from the {@code TextureFile} comments of the header, in file order.
         */
        private final List<Material> materials = new ArrayList<>();

        /**
         * Index in {@link #materials} of the material of the chunk being read, or -1 when it has none.
         */
        private int chunkMaterialIndex;

        /**
         * Indicates number of color components of vertices.
         */
        private int colorComponents;

        /**
         * Number of vertices contained in the file.
         */
        private long numberOfVertices;

        /**
         * Number of faces (triangles or polygons) contained in the file.
         */
        private long numberOfFaces;

        /**
         * Stores position where first vertex is located.
         */
        private long firstVertexStreamPosition;

        /**
         * Indicates whether first vertex position has already been read and is
         * available.
         */
        private boolean firstVertexStreamPositionAvailable;

        /**
         * Indicates size of vertex data.
         */
        private long vertexDataSize;

        /**
         * Stores position where first vertex index containing a triangle or
         * polygon is located.
         */
        private long firstFaceStreamPosition;

        /**
         * Indicates whether first vertex index position has already been read
         * and is available.
         */
        private boolean firstFaceStreamPositionAvailable;

        /**
         * Stores current position in file stream.
         */
        private long currentStreamPosition;

        /**
         * Number of instances of a given element in the header of the file
         * (i.e. number of vertices or faces).
         */
        private long totalInstances;

        /**
         * A header element that contains vertex properties.
         */
        private PLYElement vertexElement;

        /**
         * A header element that contains face (triangles/polygons) properties.
         */
        private PLYElement faceElement;

        /**
         * Current triangle/polygon being read from all faces available in the
         * file.
         */
        private long currentFace;

        /**
         * Current vertex being read when the file is a point cloud (it has no
         * faces).
         */
        private long currentVertex;

        /**
         * Header element containing the edges. It is null when edges are disabled or the file has none.
         */
        private PLYElement edgeElement;

        /**
         * Edge property containing the index of the first vertex. It is null when there are no edges.
         */
        private PLYProperty edgeVertex1Property;

        /**
         * Edge property containing the index of the second vertex. It is null when there are no edges.
         */
        private PLYProperty edgeVertex2Property;

        /**
         * Number of edges to read, which is zero when edges are disabled.
         */
        private long numberOfEdges;

        /**
         * Current edge being read.
         */
        private long currentEdge;

        /**
         * Stores position where the first edge is located.
         */
        private long firstEdgeStreamPosition;

        /**
         * Indicates whether the position of the first edge has been found.
         */
        private boolean firstEdgeStreamPositionAvailable;

        /**
         * Indicates whether the chunk being read contains edges, which happens once all faces (or points) have been
         * read.
         */
        private boolean readingEdges;

        /**
         * Face property containing the list of vertex indices, which is the
         * list named {@code vertex_indices} or {@code vertex_index}. It is null
         * when the file has no faces.
         */
        private PLYProperty indexProperty;

        /**
         * Listener to fetch a vertex position in the stream of data based on
         * its vertex index.
         * There are implementations for binary and text (ascii) fetchers.
         */
        private VertexFetcherListener fetchVertexListener;

        /**
         * Listener of this iterator that notifies the loader when the iterator
         * has finished loading the file, so that the loader becomes unlocked
         * again.
         */
        private DataChunkIteratorListener listener;

        /**
         * Array containing vertex coordinates in current chunk of data.
         * Data is stored sequentially as x1, y1, z1, x2, y2, z2, etc.
         */
        private float[] coordsInChunkArray;

        /**
         * Array containing vertex colors in current chunk of data.
         * Data is stored sequentially depending on the number of color
         * components. For instance, for RGB this would be: r1, g1, b1, r2, g2,
         * b2, etc.
         */
        private short[] colorsInChunkArray;

        /**
         * Indices of vertices in current chunk.
         * Indices are stored sequentially in sets of 3 forming triangles like
         * this: t1a, t1b, t1c, t2a, t2b, t2c, etc.
         */
        private int[] indicesInChunkArray;

        /**
         * Indices of vertices in file. Original indices might differ of indices
         * numeration in current chunk because for each chunk indices start
         * again at zero. Indices are stored sequentially in sets of 3
         * forming triangles like: t1a, t1b, t1c, t2a, t2b, t2c, etc.
         */
        private long[] originalIndicesInChunkArray;

        /**
         * Normals of vertices in current chunk.
         * Normals are stored sequentially for each vertex like this: n1x, n1y,
         * n1z, n2x, n2y, n2z, etc.
         */
        private float[] normalsInChunkArray;

        /**
         * Texture coordinates of vertices in current chunk.
         * They are stored sequentially for each vertex like this: u1, v1, u2, v2, etc.
         */
        private float[] textureCoordsInChunkArray;

        /**
         * Readers of the extra vertex properties, in file order. It is empty when there are none or when extra
         * attributes are disabled. Each one keeps the last value read and the values of the current chunk.
         */
        private final List<ExtraAttributeReader> extraReaders = new ArrayList<>();

        /**
         * Chunk vertex indices of the vertices of the chunk when faces have texture coordinates. A vertex of the
         * file is repeated in the chunk for each different pair of texture coordinates.
         */
        private final Map<TexturedVertexKey, Integer> texturedVerticesMap = new HashMap<>();

        /**
         * Number of vertices currently stored in chunk.
         * This is used to determine when no more vertices can be stored in
         * a chunk and an additional chunk needs to be loaded.
         */
        private int verticesInChunk;

        /**
         * Number of indices currently stored in chunk.
         */
        private int indicesInChunk;

        /**
         * Number of indices used as a default to initialize arrays.
         * When the number of indices exceeds this value arrays will be resized.
         */
        private int indicesInChunkSize;

        /**
         * Number of vertices that the vertex arrays of the chunk can currently
         * hold. Arrays start small and grow up to the effective maximum number
         * of vertices in a chunk, so that a high limit costs nothing when
         * loading a small mesh.
         */
        private int verticesCapacity;

        /**
         * Stores current stream position so that vertices positions can be
         * cached.
         */
        private long vertexStreamPosition;

        /**
         * Map containing relations between original indices of the stream (key)
         * and their corresponding index in the chunk (value).
         */
        private final TreeMap<Long, Integer> indicesMap;

        /**
         * Known stream positions of vertices. Only used for ASCII files.
         */
        private final StreamPositionIndex verticesStreamPositions;

        /**
         * Constructor.
         *
         * @param reader Reference to the loader controlling this iterator.
         * @throws GeometryDataException Raised if file is corrupted and cannot be
         *                               loaded.
         * @throws IOException           if an I/O error occurs.
         */
        PLYReaderIterator(final PLYReader reader) throws GeometryDataException, IOException {
            this.reader = reader;
            faceTriangulator = reader.triangulationEnabled ? new FaceTriangulator(reader.triangulatorMethod) : null;
            listElems = 1;
            nX = nY = nZ = 1.0f;
            alpha = OPAQUE_ALPHA;
            index = 0;
            colorComponents = 0;
            verticesAvailable = colorsAvailable = indicesAvailable = normalsAvailable = false;
            numberOfVertices = numberOfFaces = 0;
            firstVertexStreamPosition = 0;
            firstVertexStreamPositionAvailable = false;
            vertexDataSize = 0;
            firstFaceStreamPositionAvailable = false;
            currentStreamPosition = 0;
            totalInstances = 0;
            vertexElement = faceElement = null;
            currentFace = 0;
            currentVertex = 0;
            indexProperty = null;
            fetchVertexListener = null;
            listener = null;
            coordsInChunkArray = null;
            colorsInChunkArray = null;
            indicesInChunkArray = null;
            originalIndicesInChunkArray = null;
            normalsInChunkArray = null;
            textureCoordsInChunkArray = null;
            texcoordProperty = texnumberProperty = null;
            faceRedProperty = faceGreenProperty = faceBlueProperty = faceAlphaProperty = null;
            faceColorsActive = false;
            textureCoordinatesAvailable = false;
            chunkMaterialIndex = -1;
            verticesInChunk = indicesInChunk = 0;
            indicesInChunkSize = 0;
            vertexStreamPosition = 0;
            indicesMap = new TreeMap<>();
            verticesStreamPositions = new StreamPositionIndex(reader.maxStreamPositions);

            minX = minY = minZ = Float.MAX_VALUE;
            maxX = maxY = maxZ = -Float.MAX_VALUE;

            setUp();
        }

        /**
         * Sets listener to notify when this iterator has finished loading the
         * PLY file.
         *
         * @param listener listener to notify when this iterator has finished
         *                 loading the PLY file.
         */
        public void setListener(final DataChunkIteratorListener listener) {
            this.listener = listener;
        }

        /**
         * Indicates if there are still more chunks of data to be read on this
         * PLY file.
         *
         * @return True if there are more chunks of data, false otherwise.
         */
        @Override
        public boolean hasNext() {
            return !isPrimitivesDone() || currentEdge < numberOfEdges;
        }

        /**
         * Reads next chunk of data from PLY file.
         *
         * @return A chunk of data containing vertex coordinates, colors, vertex
         * normals, textures, etc.
         * @throws NotAvailableException Raised if no more chunks are available.
         * @throws GeometryDataException Raised if file is corrupted and cannot be
         *                               loaded.
         * @throws IOException           Raised if an I/O error occurs.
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
            return readChunkReleasingLockOnFailure(() -> {
                try {
                    return readNextChunk();
                } catch (final CorruptValueException e) {
                    // a value could not be parsed, hence file is corrupted
                    throw new GeometryDataException(e);
                }
            });
        }

        /**
         * Reads next chunk of data.
         * Files containing faces are read face by face, while point clouds
         * (files without faces) are read vertex by vertex.
         *
         * @return next chunk of data.
         * @throws NotAvailableException if no more data is available.
         * @throws GeometryDataException if file data is corrupt or cannot be
         *                               understood.
         * @throws IOException           if an I/O error occurs.
         */
        private DataChunk readNextChunk() throws NotAvailableException, GeometryDataException, IOException {
            if (!readingEdges && isPrimitivesDone()) {
                // faces are over: texture coordinates of faces do not apply to edges
                readingEdges = true;
                texcoordProperty = null;
                texU = 0.0f;
                texV = 0.0f;
                if (faceColorsActive) {
                    // colors of faces do not apply to edges, whose vertices keep their own color
                    faceColorsActive = false;
                    red = green = blue = 0;
                    alpha = OPAQUE_ALPHA;
                }
            }
            initChunkArrays();

            // reset chunk bounding box values
            minX = minY = minZ = Float.MAX_VALUE;
            maxX = maxY = maxZ = -Float.MAX_VALUE;

            final var buffer = ByteBuffer.allocate(BUFFER_SIZE);

            if (isPrimitivesDone()) {
                readEdgesIntoChunk(buffer);
            } else if (isPointCloud()) {
                readVerticesIntoChunk(buffer);
            } else {
                readFacesIntoChunk(buffer);
            }

            return buildDataChunk();
        }

        /**
         * Indicates whether all faces (or all points of a point cloud) have already been read, so that only edges
         * can remain.
         *
         * @return true if no more faces or points remain.
         */
        private boolean isPrimitivesDone() {
            return isPointCloud() ? currentVertex >= numberOfVertices : currentFace >= numberOfFaces;
        }

        /**
         * Indicates whether the file is a point cloud, this is, it does not
         * contain any face.
         *
         * @return true if the file has no faces, false otherwise.
         */
        private boolean isPointCloud() {
            return numberOfFaces == 0;
        }

        /**
         * Indicates whether the header declares triangle strips.
         *
         * @return true if there is any triangle strip, false otherwise.
         * @throws NotAvailableException if the elements of the header are not available.
         */
        private boolean hasTriangleStrips() throws NotAvailableException {
            for (final var element : reader.header.getElements()) {
                if (TRISTRIPS_ELEMENT.equals(element.getName()) && element.getNumberOfInstances() > 0) {
                    return true;
                }
            }
            return false;
        }

        /**
         * Reads consecutive vertices of a point cloud until the chunk is full
         * or no more vertices are available.
         *
         * @param buffer temporal buffer to read values.
         * @throws NotAvailableException if a listener is not available.
         * @throws GeometryDataException if file data is corrupt.
         * @throws IOException           if an I/O error occurs.
         */
        private void readVerticesIntoChunk(final ByteBuffer buffer)
                throws NotAvailableException, GeometryDataException, IOException {
            final var progressTotal = numberOfVertices + numberOfEdges;
            final var progressStep = Math.max((long) (PROGRESS_DELTA * progressTotal), 1);

            while ((currentVertex < numberOfVertices) && (verticesInChunk < reader.getEffectiveMaxVerticesInChunk())) {
                readVertexData(buffer);

                if (fileAccess.isEndOfStream() && (currentVertex < (numberOfVertices - 1))) {
                    throw new GeometryDataException();
                }

                storeVertexDataInChunkArrays();
                verticesInChunk++;
                currentVertex++;

                notifyProgress(currentVertex, progressTotal, progressStep);
            }
        }

        /**
         * Reads faces until the chunk is full or no more faces are available.
         *
         * @param buffer temporal buffer to read values.
         * @throws NotAvailableException if a listener is not available.
         * @throws GeometryDataException if file data is corrupt.
         * @throws IOException           if an I/O error occurs.
         */
        private void readFacesIntoChunk(final ByteBuffer buffer)
                throws NotAvailableException, GeometryDataException, IOException {
            final var nElems = faceElement.getNumberOfInstances();
            final var progressTotal = nElems + numberOfEdges;
            final var progressStep = Math.max((long) (PROGRESS_DELTA * progressTotal), 1);

            var end = false;
            while ((currentFace < nElems) && !end) {
                final var faceStreamPos = fileAccess.getPosition();

                if (readFace(buffer, faceStreamPos) == FaceReadStatus.DOES_NOT_FIT) {
                    end = true;
                } else {
                    currentFace++;
                }

                notifyProgress(currentFace, progressTotal, progressStep);
            }
        }

        /**
         * Reads edges until the chunk is full or no more edges are available. Each edge adds its two vertices to
         * the chunk, sharing the ones that are already in it.
         *
         * @param buffer temporal buffer to read values.
         * @throws NotAvailableException if a listener is not available.
         * @throws GeometryDataException if file data is corrupt.
         * @throws IOException           if an I/O error occurs.
         */
        private void readEdgesIntoChunk(final ByteBuffer buffer)
                throws NotAvailableException, GeometryDataException, IOException {
            final var primitives = isPointCloud() ? numberOfVertices : numberOfFaces;
            final var progressTotal = primitives + numberOfEdges;
            final var progressStep = Math.max((long) (PROGRESS_DELTA * progressTotal), 1);
            final var maxVertices = reader.getEffectiveMaxVerticesInChunk();

            if (currentEdge == 0) {
                fileAccess.seek(firstEdgeStreamPosition);
            }

            var end = false;
            while ((currentEdge < numberOfEdges) && !end) {
                final var edgeStreamPos = fileAccess.getPosition();
                final var edgeIndices = readEdgeIndices(buffer);

                if ((verticesInChunk + EDGE_VERTICES > maxVertices)
                        || ((long) indicesInChunk + EDGE_VERTICES > ChunkArrays.MAX_ARRAY_LENGTH)) {
                    // the edge does not fit: it starts the next chunk
                    fileAccess.seek(edgeStreamPos);
                    end = true;
                } else {
                    currentStreamPosition = fileAccess.getPosition();
                    for (final var edgeIndex : edgeIndices) {
                        addEdgeVertexToChunk(buffer, edgeIndex);
                    }
                    // reset edge stream position
                    fileAccess.seek(currentStreamPosition);
                    currentEdge++;
                }

                notifyProgress(primitives + currentEdge, progressTotal, progressStep);
            }
        }

        /**
         * Adds a vertex of an edge to the chunk, reading its data if it is not already there.
         *
         * @param buffer      temporal buffer to read values.
         * @param vertexIndex original index of the vertex in the file.
         * @throws NotAvailableException if a listener is not available.
         * @throws GeometryDataException if file data is corrupt.
         * @throws IOException           if an I/O error occurs.
         */
        private void addEdgeVertexToChunk(final ByteBuffer buffer, final long vertexIndex)
                throws NotAvailableException, GeometryDataException, IOException {
            index = vertexIndex;
            final var chunkIndex = reader.allowDuplicateVerticesInChunk ? -1 : searchIndexInChunk(index);
            if (chunkIndex >= 0) {
                addExistingVertexToChunk(chunkIndex);
            } else {
                fetchVertexListener.fetch(index);
                readVertexData(buffer);
                addNewVertexDataToChunk();
            }
        }

        /**
         * Reads all properties of an edge, keeping the indices of its two vertices and dropping the others.
         *
         * @param buffer temporal buffer to read values.
         * @return original indices of the two vertices of the edge.
         * @throws NotAvailableException if a listener is not available.
         * @throws GeometryDataException if file data is corrupt or an index is out of range.
         * @throws IOException           if an I/O error occurs.
         */
        private long[] readEdgeIndices(final ByteBuffer buffer)
                throws NotAvailableException, GeometryDataException, IOException {
            final var result = new long[EDGE_VERTICES];
            for (final var property : edgeElement.getProperties()) {
                if (property == edgeVertex1Property) {
                    result[0] = readEdgeVertexIndex(property, buffer);
                } else if (property == edgeVertex2Property) {
                    result[1] = readEdgeVertexIndex(property, buffer);
                } else {
                    skipProperty(property, buffer);
                }
            }
            return result;
        }

        /**
         * Reads the index of a vertex of an edge and checks that it exists.
         *
         * @param property scalar property containing the index.
         * @param buffer   temporal buffer to read values.
         * @return the index.
         * @throws NotAvailableException if a listener is not available.
         * @throws GeometryDataException if file data is corrupt or the index is out of range.
         * @throws IOException           if an I/O error occurs.
         */
        private long readEdgeVertexIndex(final PLYProperty property, final ByteBuffer buffer)
                throws NotAvailableException, GeometryDataException, IOException {
            property.getReadValueFromStreamListener().readFromStream(buffer);
            checkFaceNotTruncated();
            final var value = toDouble(property.getValueType(), buffer);
            if (!(value >= 0 && value < numberOfVertices) || value != Math.rint(value)) {
                throw new GeometryDataException();
            }
            return (long) value;
        }

        /**
         * Notifies the loader listener about the loading progress, if there is
         * a listener and the progress step has been reached.
         *
         * @param processed    number of elements processed so far.
         * @param total        total number of elements.
         * @param progressStep number of elements between notifications.
         */
        private void notifyProgress(final long processed, final long total, final long progressStep) {
            if ((reader.listener != null) && ((processed % progressStep) == 0)) {
                reader.listener.onReadProgressChange(reader, (float) processed / (float) total);
            }
        }

        /**
         * Reads a single face: all its properties are read (or skipped) so that
         * the stream stays aligned, and the face is added to the chunk once the
         * list of vertex indices has been read.
         *
         * @param buffer        temporal buffer to read values.
         * @param faceStreamPos position in the stream where the face starts.
         * @return status describing what happened to the face.
         * @throws NotAvailableException if a listener is not available.
         * @throws GeometryDataException if file data is corrupt.
         * @throws IOException           if an I/O error occurs.
         */
        private FaceReadStatus readFace(final ByteBuffer buffer, final long faceStreamPos)
                throws NotAvailableException, GeometryDataException, IOException {
            long[] faceIndices = null;
            float[] faceTexcoords = null;
            var faceMaterialIndex = materials.isEmpty() ? -1 : 0;
            var skipped = false;

            for (final var property : faceElement.getProperties()) {
                if (!property.isValidProperty()) {
                    throw new GeometryDataException();
                }

                if (property == texcoordProperty) {
                    faceTexcoords = readFaceTexcoords(property, buffer);
                    continue;
                }

                if (faceColorsActive && isFaceColorProperty(property)) {
                    final var component = (short) readFaceScalar(property, buffer);
                    if (property == faceRedProperty) {
                        faceRed = component;
                    } else if (property == faceGreenProperty) {
                        faceGreen = component;
                    } else if (property == faceBlueProperty) {
                        faceBlue = component;
                    } else {
                        faceAlpha = component;
                    }
                    continue;
                }

                if (property == texnumberProperty) {
                    final var textureNumber = readFaceScalar(property, buffer);
                    if (materials.size() > 1) {
                        faceMaterialIndex = (textureNumber >= 0 && textureNumber < materials.size()
                                && textureNumber == Math.rint(textureNumber)) ? (int) textureNumber : -1;
                    } else if (textureNumber < 0) {
                        // the only texture is used by every face, except by those that declare to have none
                        faceMaterialIndex = -1;
                    }
                    continue;
                }

                if (property != indexProperty) {
                    skipProperty(property, buffer);
                    continue;
                }

                // number of indices in the list
                readListLength(property, buffer);

                if ((listElems > TRIANGLE_VERTICES) && (faceTriangulator == null)) {
                    // triangulation is disabled: discard face data so the
                    // stream moves past the face, and skip it
                    skipValues(property, listElems, buffer);
                    skipped = true;
                    continue;
                }

                if (!faceFitsInChunk()) {
                    // no more vertices can be added to chunk so we reset stream
                    // to start on current face
                    fileAccess.seek(faceStreamPos);
                    return FaceReadStatus.DOES_NOT_FIT;
                }

                faceIndices = readFaceIndices(property, buffer);
            }

            // keep current face stream position
            currentStreamPosition = fileAccess.getPosition();

            if (skipped) {
                if (!reader.continueIfTriangulationError) {
                    throw new GeometryDataException();
                }
                reader.skippedFaces++;
                return FaceReadStatus.SKIPPED;
            }

            if (faceIndices == null) {
                // face without a list of indices
                throw new GeometryDataException();
            }

            if (verticesInChunk > 0 && faceMaterialIndex != chunkMaterialIndex) {
                // face uses a different texture than the chunk: it starts the next chunk
                fileAccess.seek(faceStreamPos);
                return FaceReadStatus.DOES_NOT_FIT;
            }
            if (verticesInChunk == 0) {
                chunkMaterialIndex = faceMaterialIndex;
            }

            if (addFaceToChunk(buffer, faceIndices, faceTexcoords)) {
                return FaceReadStatus.ADDED;
            }
            return FaceReadStatus.SKIPPED;
        }

        /**
         * Reads the list of texture coordinates of a face. The list is dropped (null is returned) when it is too
         * long to belong to a face that fits in a chunk.
         *
         * @param property list property containing texture coordinates.
         * @param buffer   temporal buffer to read values.
         * @return texture coordinates of the corners of the face (u1, v1, u2, v2, etc.), or null if dropped.
         * @throws NotAvailableException if a listener is not available.
         * @throws GeometryDataException if file data is corrupt.
         * @throws IOException           if an I/O error occurs.
         */
        private float[] readFaceTexcoords(final PLYProperty property, final ByteBuffer buffer)
                throws NotAvailableException, GeometryDataException, IOException {
            readListLength(property, buffer);
            if (listElems < 0
                    || listElems > TEXTURE_COORDS_PER_VERTEX * (long) reader.getEffectiveMaxVerticesInChunk()) {
                skipValues(property, listElems, buffer);
                return null;
            }

            final var streamListener = property.getReadValueFromStreamListener();
            final var valueType = property.getValueType();
            final var values = new float[listElems];
            for (var i = 0; i < values.length; i++) {
                streamListener.readFromStream(buffer);
                checkFaceNotTruncated();
                values[i] = (float) toDouble(valueType, buffer);
            }
            return values;
        }

        /**
         * Indicates whether a face property is one of the color components of the face.
         *
         * @param property face property.
         * @return true if it is a color component that is read.
         */
        private boolean isFaceColorProperty(final PLYProperty property) {
            return property == faceRedProperty || property == faceGreenProperty || property == faceBlueProperty
                    || property == faceAlphaProperty;
        }

        /**
         * Packs the color of the face being added to the chunk into a single value.
         *
         * @return packed color of the face, or 0 when colors of faces are not used.
         */
        private long packedFaceColor() {
            if (!faceColorsActive) {
                return 0L;
            }
            return ((faceRed & COLOR_MASK) << RED_SHIFT) | ((faceGreen & COLOR_MASK) << GREEN_SHIFT)
                    | ((faceBlue & COLOR_MASK) << BLUE_SHIFT) | (faceAlpha & COLOR_MASK);
        }

        /**
         * Reads a scalar property of a face (texture number or color component).
         *
         * @param property scalar property to read.
         * @param buffer   temporal buffer to read values.
         * @return value of the property.
         * @throws NotAvailableException if a listener is not available.
         * @throws GeometryDataException if file data is corrupt.
         * @throws IOException           if an I/O error occurs.
         */
        private double readFaceScalar(final PLYProperty property, final ByteBuffer buffer)
                throws NotAvailableException, GeometryDataException, IOException {
            property.getReadValueFromStreamListener().readFromStream(buffer);
            checkFaceNotTruncated();
            return toDouble(property.getValueType(), buffer);
        }

        /**
         * Checks that the list length that was just read forms a valid face and
         * that the face fits in current chunk.
         *
         * @return true if the face fits in current chunk, false if a new chunk
         * is needed.
         * @throws GeometryDataException if the list does not form a triangle or
         *                         polygon, or it will never fit in a chunk.
         */
        private boolean faceFitsInChunk() throws GeometryDataException {
            if (listElems < TRIANGLE_VERTICES) {
                // list does not form a triangle or polygon
                throw new GeometryDataException();
            }

            // number of indices that the face adds to the chunk
            final var faceIndicesCount = (listElems > TRIANGLE_VERTICES)
                    ? TRIANGLE_VERTICES * (listElems - 2L) : listElems;
            if (faceIndicesCount > ChunkArrays.MAX_ARRAY_LENGTH) {
                throw new GeometryDataException();
            }

            // number of vertices that the face might add to the chunk.
            // When duplicates are allowed, each index of the triangulated face
            // adds a vertex. It is computed as a long so that a huge declared
            // list cannot overflow it
            final var required = ((listElems > TRIANGLE_VERTICES) && reader.allowDuplicateVerticesInChunk)
                    ? TRIANGLE_VERTICES * (listElems - 2L) : listElems;

            if (required > reader.getEffectiveMaxVerticesInChunk()) {
                // this list will never fit in a chunk with current
                // maxVerticesInChunk setting
                throw new GeometryDataException();
            }

            // the chunk is also closed when its indices would not fit in a Java array
            return (verticesInChunk + required) <= reader.getEffectiveMaxVerticesInChunk()
                    && ((long) indicesInChunk + faceIndicesCount) <= ChunkArrays.MAX_ARRAY_LENGTH;
        }

        /**
         * Reads the vertex indices of the list property.
         * The number of elements of the list must have already been read.
         *
         * @param property list property containing vertex indices.
         * @param buffer   temporal buffer to read values.
         * @return array containing the original vertex indices of the face.
         * @throws NotAvailableException if a listener is not available.
         * @throws GeometryDataException if file data is corrupt.
         * @throws IOException           if an I/O error occurs.
         */
        private long[] readFaceIndices(final PLYProperty property, final ByteBuffer buffer)
                throws NotAvailableException, GeometryDataException, IOException {
            final var streamListener = property.getReadValueFromStreamListener();
            final var bufferListener = property.getReadValueFromBufferListener();

            final var faceIndices = new long[listElems];
            for (var u = 0; u < faceIndices.length; u++) {
                // reads face index from stream and saves it into buffer
                streamListener.readFromStream(buffer);
                checkFaceNotTruncated();

                // copies buffer content into index member doing proper type
                // conversion
                bufferListener.readValueFromBuffer(buffer);

                faceIndices[u] = index;
            }
            return faceIndices;
        }

        /**
         * Reads and discards a face property, which can be either a scalar or
         * a list of any length.
         *
         * @param property property to be discarded.
         * @param buffer   temporal buffer to read values.
         * @throws NotAvailableException if a listener is not available.
         * @throws GeometryDataException if file data is corrupt.
         * @throws IOException           if an I/O error occurs.
         */
        private void skipProperty(final PLYProperty property, final ByteBuffer buffer)
                throws NotAvailableException, GeometryDataException, IOException {
            if (property.getPropertyType() == PLYPropertyType.PROPERTY_PLY_LIST) {
                readListLength(property, buffer);
                skipValues(property, listElems, buffer);
            } else {
                skipValues(property, 1, buffer);
            }
        }

        /**
         * Reads the number of elements of a list property and stores it in
         * {@link #listElems}.
         *
         * @param property list property.
         * @param buffer   temporal buffer to read values.
         * @throws NotAvailableException if a listener is not available.
         * @throws GeometryDataException if file data is corrupt.
         * @throws IOException           if an I/O error occurs.
         */
        private void readListLength(final PLYProperty property, final ByteBuffer buffer)
                throws NotAvailableException, GeometryDataException, IOException {
            property.getReadLengthValueFromStreamListener().readFromStream(buffer);
            checkFaceNotTruncated();
            property.getReadLengthValueFromBufferListener().readValueFromBuffer(buffer);
        }

        /**
         * Reads and discards a number of values of a property.
         * A face declaring more values than the file holds fails here: past the
         * end of the file the ASCII reader cannot parse the empty word it gets
         * and the binary reader throws.
         *
         * @param property property whose values are discarded.
         * @param count    number of values to discard.
         * @param buffer   temporal buffer to read values.
         * @throws NotAvailableException if a listener is not available.
         * @throws GeometryDataException if file data is corrupt.
         * @throws IOException           if an I/O error occurs.
         */
        private void skipValues(final PLYProperty property, final int count, final ByteBuffer buffer)
                throws NotAvailableException, GeometryDataException, IOException {
            final var streamListener = property.getReadValueFromStreamListener();
            for (var u = 0; u < count; u++) {
                streamListener.readFromStream(buffer);
                checkFaceNotTruncated();
            }
        }

        /**
         * Checks that the end of the stream has not been reached before the
         * last face.
         *
         * @throws GeometryDataException if file is truncated.
         * @throws IOException           if an I/O error occurs.
         */
        private void checkFaceNotTruncated() throws GeometryDataException, IOException {
            final var truncated = readingEdges ? currentEdge < (numberOfEdges - 1)
                    : currentFace < (faceElement.getNumberOfInstances() - 1);
            if (fileAccess.isEndOfStream() && truncated) {
                throw new GeometryDataException();
            }
        }

        /**
         * Adds a face to the chunk, triangulating it when it has more than 3
         * vertices.
         * Current stream position is restored afterwards.
         *
         * @param buffer        temporal buffer to read values.
         * @param faceIndices   original indices of the face vertices.
         * @param faceTexcoords texture coordinates of the corners of the face (u1, v1, u2, v2, etc.), or null if
         *                      the face has none. They are ignored unless there are 2 values per corner.
         * @return true if the face was added, false if it was skipped because
         * it could not be triangulated.
         * @throws NotAvailableException if a listener is not available.
         * @throws GeometryDataException if file data is corrupt or triangulation
         *                               fails and errors must not be ignored.
         * @throws IOException           if an I/O error occurs.
         */
        private boolean addFaceToChunk(final ByteBuffer buffer, final long[] faceIndices,
                                       final float[] faceTexcoords)
                throws NotAvailableException, GeometryDataException, IOException {
            // positions in the face of the vertices of each triangle (or of the only face when it is a triangle)
            int[] corners;
            if (faceIndices.length > TRIANGLE_VERTICES) {
                final var polygonVertices = new ArrayList<Point3D>(faceIndices.length);
                for (final var polygonIndex : faceIndices) {
                    index = polygonIndex;
                    fetchVertexListener.fetch(index);
                    readVertexData(buffer);
                    polygonVertices.add(new InhomogeneousPoint3D(coordX, coordY, coordZ));
                }

                try {
                    corners = buildTriangulatedIndices(polygonVertices);
                } catch (final TriangulatorException e) {
                    // reset face stream position
                    fileAccess.seek(currentStreamPosition);
                    if (!reader.continueIfTriangulationError) {
                        throw new GeometryDataException(e);
                    }
                    reader.skippedFaces++;
                    return false;
                }
            } else {
                corners = new int[faceIndices.length];
                for (var i = 0; i < corners.length; i++) {
                    corners[i] = i;
                }
            }

            // texture coordinates of faces are only used when there is one pair per corner
            final var validTexcoords = faceTexcoords != null
                    && faceTexcoords.length == TEXTURE_COORDS_PER_VERTEX * faceIndices.length;

            for (final var corner : corners) {
                // index contains original face index in PLY file
                index = faceIndices[corner];
                if (texcoordProperty != null) {
                    texU = validTexcoords ? faceTexcoords[TEXTURE_COORDS_PER_VERTEX * corner] : 0.0f;
                    texV = validTexcoords ? faceTexcoords[TEXTURE_COORDS_PER_VERTEX * corner + 1] : 0.0f;
                }
                final var chunkIndex = reader.allowDuplicateVerticesInChunk ? -1 : searchIndexInChunk(index);
                if (chunkIndex >= 0) {
                    // vertex is already stored in chunk with chunkIndex
                    addExistingVertexToChunk(chunkIndex);
                } else {
                    // vertex needs to be added into chunk, so we need to read
                    // vertex data
                    final var cornerU = texU;
                    final var cornerV = texV;
                    fetchVertexListener.fetch(index);
                    readVertexData(buffer);
                    if (faceColorsActive) {
                        // the color of the face wins over the color of the vertex
                        red = faceRed;
                        green = faceGreen;
                        blue = faceBlue;
                        if (faceAlphaProperty != null) {
                            alpha = faceAlpha;
                        }
                    }
                    if (texcoordProperty != null) {
                        // texture coordinates of the face win over those of the vertex
                        texU = cornerU;
                        texV = cornerV;
                    }
                    addNewVertexDataToChunk();
                }
            }

            // reset face stream position
            fileAccess.seek(currentStreamPosition);
            return true;
        }

        /**
         * Reads all properties of a vertex from current stream position.
         * Unrecognized properties are read and discarded.
         *
         * @param buffer temporal buffer to read values.
         * @throws NotAvailableException if a listener is not available.
         * @throws IOException           if an I/O error occurs.
         */
        private void readVertexData(final ByteBuffer buffer) throws NotAvailableException, IOException {
            for (final var vertexProperty : vertexElement.getProperties()) {
                // read property from stream to buffer
                vertexProperty.getReadValueFromStreamListener().readFromStream(buffer);

                if (vertexProperty.isReadValueFromBufferListenerAvailable()) {
                    // only read from buffer if property is recognized by this
                    // class, moving the value to the appropriate member
                    vertexProperty.getReadValueFromBufferListener().readValueFromBuffer(buffer);
                }
            }
        }

        /**
         * Builds the data chunk from current chunk arrays, notifying the
         * listener and closing the file access when no more data is available.
         *
         * @return data chunk.
         * @throws IOException if an I/O error occurs.
         */
        private DataChunk buildDataChunk() throws IOException {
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

            if (colorsAvailable) {
                dataChunk.setColorData(colorsInChunkArray);
                dataChunk.setColorComponents(colorComponents);
            } else {
                // so it can be garbage collected
                colorsInChunkArray = null;
            }

            if (indicesAvailable || readingEdges) {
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

            if (textureCoordinatesAvailable) {
                dataChunk.setTextureCoordinatesData(textureCoordsInChunkArray);
            } else {
                // so it can be garbage collected
                textureCoordsInChunkArray = null;
            }

            for (var i = 0; i < extraReaders.size(); i++) {
                final var extraReader = extraReaders.get(i);
                if (extraReader.values != null) {
                    dataChunk.addVertexAttribute(new VertexAttribute(extraReader.name, 1, extraReader.values));
                    // so it can be garbage collected
                    extraReader.values = null;
                }
            }

            if (readingEdges) {
                dataChunk.setPrimitiveType(PrimitiveType.LINES);
            } else if (isPointCloud()) {
                dataChunk.setPrimitiveType(PrimitiveType.POINTS);
            }

            if (chunkMaterialIndex >= 0 && chunkMaterialIndex < materials.size()) {
                dataChunk.setMaterial(materials.get(chunkMaterialIndex));
            }

            if (!hasNext()) {
                // notify iterator finished
                if (listener != null) {
                    listener.onIteratorFinished(this);
                }

                // no more chunks are available, then close input file access
                fileAccess.close();
            }

            return dataChunk;
        }

        /**
         * Triangulates provided polygon and returns the positions of the corners
         * of the polygon that form each triangle. Positions are returned instead
         * of PLY indices so that each corner keeps its own texture coordinates.
         *
         * @param polygonVertices vertices forming a polygon to be triangulated.
         * @return positions in the polygon of the corners of the triangles
         * forming the polygon, 3 for each triangle.
         * @throws TriangulatorException if triangulation fails because polygon
         *                               is degenerate or vertices contains invalid values such as NaN or
         *                               infinity.
         */
        private int[] buildTriangulatedIndices(final List<Point3D> polygonVertices) throws TriangulatorException {

            final var indices = faceTriangulator.triangulate(polygonVertices);

            final var result = new int[indices.size() * TRIANGLE_VERTICES];
            var pos = 0;
            for (final var triangleIndices : indices) {
                for (final var triangleIndex : triangleIndices) {
                    result[pos] = triangleIndex;
                    pos++;
                }
            }

            return result;
        }


        /**
         * Initializes arrays where chunk data will be stored.
         */
        private void initChunkArrays() {
            final var capacity = ChunkArrays.initialCapacity(reader.getEffectiveMaxVerticesInChunk());
            coordsInChunkArray = new float[capacity * COORDS_PER_VERTEX];
            colorsInChunkArray = new short[capacity * colorComponents];
            // point clouds have no indices
            final var hasIndices = readingEdges || !isPointCloud();
            indicesInChunkArray = hasIndices ? new int[capacity] : null;
            originalIndicesInChunkArray = hasIndices ? new long[capacity] : null;
            normalsInChunkArray = new float[capacity * COORDS_PER_VERTEX];
            textureCoordsInChunkArray = textureCoordinatesAvailable
                    ? new float[capacity * TEXTURE_COORDS_PER_VERTEX] : null;
            for (var i = 0; i < extraReaders.size(); i++) {
                extraReaders.get(i).values = new float[capacity];
            }
            verticesInChunk = 0;
            indicesInChunk = 0;
            verticesCapacity = capacity;
            indicesInChunkSize = capacity;
            indicesMap.clear();
            texturedVerticesMap.clear();
            chunkMaterialIndex = (materials.isEmpty() || readingEdges) ? -1 : 0;
        }

        /**
         * Searches corresponding index in chunk for provided stream vertex
         * index.
         *
         * @param originalIndex Index in original stream of data.
         * @return Vertex index in current chunk of data.
         */
        private int searchIndexInChunk(final long originalIndex) {
            if (texcoordProperty != null || faceColorsActive) {
                // vertices are only shared when they also have the same texture coordinates and face color
                final var texturedIndex = texturedVerticesMap.get(
                        new TexturedVertexKey(originalIndex, texU, texV, packedFaceColor()));
                return texturedIndex != null ? texturedIndex : -1;
            }

            final var chunkIndex = indicesMap.get(originalIndex);

            if (chunkIndex == null) {
                return -1;
            }

            return indicesInChunkArray[chunkIndex];
        }

        /**
         * Caches provided vertex index to relate it to given stream position
         * where vertex data can be found.
         * This method only has effect for ASCII PLY files.
         *
         * @param originalIndex  Vertex index in original stream of data.
         * @param streamPosition Stream position where vertex is found.
         */
        private void addVertexPosition(final long originalIndex, final long streamPosition) {
            if (reader.header.getStorageMode() == PLYStorageMode.PLY_ASCII) {
                verticesStreamPositions.add(originalIndex, streamPosition);
            }
        }

        /**
         * Adds data of last vertex that has been read to the arrays of current
         * chunk of data.
         *
         * @throws GeometryDataException if the chunk cannot hold more vertices or indices.
         */
        private void addNewVertexDataToChunk() throws GeometryDataException {
            storeVertexDataInChunkArrays();

            // if arrays of indices become full, we need to resize them
            if (indicesInChunk >= indicesInChunkSize) {
                increaseIndicesArraySize();
            }
            indicesInChunkArray[indicesInChunk] = verticesInChunk;
            originalIndicesInChunkArray[indicesInChunk] = index;
            // store original index in map, so we can search chunk index by
            // original index
            indicesMap.put(index, indicesInChunk);
            if (texcoordProperty != null || faceColorsActive) {
                texturedVerticesMap.put(new TexturedVertexKey(index, texU, texV, packedFaceColor()), verticesInChunk);
            }

            // store vertex stream position in ascii mode
            addVertexPosition(index, vertexStreamPosition);

            verticesInChunk++;
            indicesInChunk++;
        }

        /**
         * Stores coordinates, colors and normals of last vertex that has been
         * read in the arrays of current chunk of data, and updates the bounding
         * box of the chunk.
         *
         * @throws GeometryDataException if the chunk cannot hold more vertices.
         */
        private void storeVertexDataInChunkArrays() throws GeometryDataException {
            if (verticesInChunk >= verticesCapacity) {
                increaseVertexArraysSize();
            }
            var pos = COORDS_PER_VERTEX * verticesInChunk;
            var colorPos = colorComponents * verticesInChunk;
            coordsInChunkArray[pos] = coordX;
            normalsInChunkArray[pos] = nX;
            if (colorComponents >= 1) {
                colorsInChunkArray[colorPos] = red;
            }

            pos++;
            colorPos++;

            coordsInChunkArray[pos] = coordY;
            normalsInChunkArray[pos] = nY;
            if (colorComponents >= 2) {
                colorsInChunkArray[colorPos] = green;
            }

            pos++;
            colorPos++;

            coordsInChunkArray[pos] = coordZ;
            normalsInChunkArray[pos] = nZ;
            if (textureCoordinatesAvailable) {
                final var texturePos = TEXTURE_COORDS_PER_VERTEX * verticesInChunk;
                textureCoordsInChunkArray[texturePos] = texU;
                textureCoordsInChunkArray[texturePos + 1] = texV;
            }
            if (colorComponents >= RGB_COMPONENTS) {
                colorsInChunkArray[colorPos] = blue;
            }

            if (colorComponents >= RGBA_COMPONENTS) {
                colorPos++;
                colorsInChunkArray[colorPos] = alpha;
            }

            for (var i = 0; i < extraReaders.size(); i++) {
                final var extraReader = extraReaders.get(i);
                extraReader.values[verticesInChunk] = extraReader.value;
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
        }

        /**
         * Adds provided vertex index into chunk of data.
         * This method is only called when duplicate vertices are allowed in
         * chunks of data.
         *
         * @param existingIndex Index to be added into chunk.
         * @throws GeometryDataException if the chunk cannot hold more indices.
         */
        private void addExistingVertexToChunk(final int existingIndex) throws GeometryDataException {
            // if arrays of indices become full, we need to resize them
            if (indicesInChunk >= indicesInChunkSize) {
                increaseIndicesArraySize();
            }
            indicesInChunkArray[indicesInChunk] = existingIndex;
            originalIndicesInChunkArray[indicesInChunk] = index;

            indicesInChunk++;
        }

        /**
         * This method increases the size of arrays containing data of current
         * chunk. This method is called when arrays get full and need to be
         * enlarged.
         *
         * @throws GeometryDataException if the chunk cannot hold more indices.
         */
        private void increaseIndicesArraySize() throws GeometryDataException {
            final var newIndicesInChunkSize = ChunkArrays.grow(indicesInChunkSize, indicesInChunk + 1L,
                    ChunkArrays.MAX_ARRAY_LENGTH);

            // copy contents of old arrays and set new arrays and new size
            indicesInChunkArray = Arrays.copyOf(indicesInChunkArray, newIndicesInChunkSize);
            originalIndicesInChunkArray = Arrays.copyOf(originalIndicesInChunkArray, newIndicesInChunkSize);
            indicesInChunkSize = newIndicesInChunkSize;
        }

        /**
         * Increases the capacity of the vertex arrays (coordinates, colors,
         * normals and texture coordinates) of current chunk. This method is
         * called when the arrays get full and need to be enlarged, and the
         * capacity never exceeds the effective maximum number of vertices in
         * a chunk.
         *
         * @throws GeometryDataException if the chunk cannot hold more vertices.
         */
        private void increaseVertexArraysSize() throws GeometryDataException {
            final var newCapacity = ChunkArrays.grow(verticesCapacity, verticesInChunk + 1L,
                    reader.getEffectiveMaxVerticesInChunk());

            coordsInChunkArray = Arrays.copyOf(coordsInChunkArray, newCapacity * COORDS_PER_VERTEX);
            colorsInChunkArray = Arrays.copyOf(colorsInChunkArray, newCapacity * colorComponents);
            normalsInChunkArray = Arrays.copyOf(normalsInChunkArray, newCapacity * COORDS_PER_VERTEX);
            if (textureCoordinatesAvailable) {
                textureCoordsInChunkArray = Arrays.copyOf(textureCoordsInChunkArray,
                        newCapacity * TEXTURE_COORDS_PER_VERTEX);
            }
            for (var i = 0; i < extraReaders.size(); i++) {
                final var extraReader = extraReaders.get(i);
                extraReader.values = Arrays.copyOf(extraReader.values, newCapacity);
            }
            verticesCapacity = newCapacity;
        }

        /**
         * This method removes unnecessary data of arrays.
         * This method is called when finishing the processing of current chunk
         * of data.
         */
        private void trimArrays() {
            if (verticesInChunk > 0) {
                final var elems = verticesInChunk * 3;
                final var colorElems = verticesInChunk * colorComponents;

                final var newCoordsInChunkArray = new float[elems];
                final var newColorsInChunkArray = new short[colorElems];
                final var newNormalsInChunkArray = new float[elems];
                if (textureCoordinatesAvailable) {
                    final var textureElems = verticesInChunk * TEXTURE_COORDS_PER_VERTEX;
                    final var newTextureCoordsInChunkArray = new float[textureElems];
                    System.arraycopy(textureCoordsInChunkArray, 0, newTextureCoordsInChunkArray, 0, textureElems);
                    textureCoordsInChunkArray = newTextureCoordsInChunkArray;
                }

                for (var i = 0; i < extraReaders.size(); i++) {
                    final var extraReader = extraReaders.get(i);
                    extraReader.values = Arrays.copyOf(extraReader.values, verticesInChunk);
                }

                // copy contents of old arrays
                System.arraycopy(coordsInChunkArray, 0, newCoordsInChunkArray, 0, elems);
                System.arraycopy(colorsInChunkArray, 0, newColorsInChunkArray, 0, colorElems);
                System.arraycopy(normalsInChunkArray, 0, newNormalsInChunkArray, 0, elems);

                // set new arrays
                coordsInChunkArray = newCoordsInChunkArray;
                colorsInChunkArray = newColorsInChunkArray;
                normalsInChunkArray = newNormalsInChunkArray;
            } else {
                // allow garbage collection
                coordsInChunkArray = null;
                colorsInChunkArray = null;
                normalsInChunkArray = null;
                textureCoordsInChunkArray = null;
                for (var i = 0; i < extraReaders.size(); i++) {
                    extraReaders.get(i).values = null;
                }
            }

            if (indicesInChunk > 0) {
                final var newIndicesInChunkArray = new int[indicesInChunk];
                System.arraycopy(indicesInChunkArray, 0, newIndicesInChunkArray, 0, indicesInChunk);

                // set new array
                indicesInChunkArray = newIndicesInChunkArray;
            } else {
                // allow garbage collection
                indicesInChunkArray = null;
                originalIndicesInChunkArray = null;
            }
        }

        /**
         * Reads header data to set up listeners capable of reading stream data
         * according to data types contained in header.
         *
         * @throws GeometryDataException Raised if file is corrupted (header is
         *                               invalid).
         * @throws IOException           if an I/O error occurs.
         */
        private void setUp() throws GeometryDataException, IOException {
            // read header to set up listeners
            try {
                totalInstances = 0;
                colorComponents = 0;
                readTextureMaterials();
                for (final var element : reader.header.getElements()) {
                    if (!element.isValidElement()) {
                        throw new GeometryDataException();
                    }
                    totalInstances += element.getNumberOfInstances();

                    if (VERTEX_ELEMENT.equals(element.getName())) {
                        vertexElement = element;

                        // obtain position of first vertex

                        // obtain number of vertices
                        numberOfVertices = element.getNumberOfInstances();

                        vertexDataSize = 0;
                        final var vertexPropertyNames = new HashSet<String>();
                        for (final var property : element.getProperties()) {
                            if (property.isNameAvailable()) {
                                vertexPropertyNames.add(property.getName());
                            }
                        }
                        final var textureNames = findTextureCoordinateNames(vertexPropertyNames);
                        textureCoordinatesAvailable |= textureNames != null;
                        for (final var property : element.getProperties()) {

                            // set listener to read data from stream
                            setReadValueFromStreamListener(property, reader.header.getStorageMode());

                            // set listener to read data stored in buffer
                            switch (property.getName()) {
                                case "x" -> {
                                    verticesAvailable = true;
                                    final var bufferListener = switch (property.getValueType()) {
                                        case PLY_INT8 -> new Xint8ReadValueFromBufferListener();
                                        case PLY_UINT8 -> new Xuint8ReadValueFromBufferListener();
                                        case PLY_INT16 -> new Xint16ReadValueFromBufferListener();
                                        case PLY_UINT16 -> new Xuint16ReadValueFromBufferListener();
                                        case PLY_INT32 -> new Xint32ReadValueFromBufferListener();
                                        case PLY_UINT32 -> new Xuint32ReadValueFromBufferListener();
                                        case PLY_FLOAT32 -> new Xfloat32ReadValueFromBufferListener();
                                        case PLY_FLOAT64 -> new Xfloat64ReadValueFromBufferListener();
                                        case PLY_CHAR -> new XcharReadValueFromBufferListener();
                                        case PLY_UCHAR -> new XucharReadValueFromBufferListener();
                                        case PLY_SHORT -> new XshortReadValueFromBufferListener();
                                        case PLY_USHORT -> new XushortReadValueFromBufferListener();
                                        case PLY_INT -> new XintReadValueFromBufferListener();
                                        case PLY_UINT -> new XuintReadValueFromBufferListener();
                                        case PLY_FLOAT -> new XfloatReadValueFromBufferListener();
                                        case PLY_DOUBLE -> new XdoubleReadValueFromBufferListener();
                                        default -> throw new GeometryDataException();
                                    };
                                    property.setReadValueFromBufferListener(bufferListener);
                                }
                                case "y" -> {
                                    verticesAvailable = true;
                                    final var bufferListener = switch (property.getValueType()) {
                                        case PLY_INT8 -> new Yint8ReadValueFromBufferListener();
                                        case PLY_UINT8 -> new Yuint8ReadValueFromBufferListener();
                                        case PLY_INT16 -> new Yint16ReadValueFromBufferListener();
                                        case PLY_UINT16 -> new Yuint16ReadValueFromBufferListener();
                                        case PLY_INT32 -> new Yint32ReadValueFromBufferListener();
                                        case PLY_UINT32 -> new Yuint32ReadValueFromBufferListener();
                                        case PLY_FLOAT32 -> new Yfloat32ReadValueFromBufferListener();
                                        case PLY_FLOAT64 -> new Yfloat64ReadValueFromBufferListener();
                                        case PLY_CHAR -> new YcharReadValueFromBufferListener();
                                        case PLY_UCHAR -> new YucharReadValueFromBufferListener();
                                        case PLY_SHORT -> new YshortReadValueFromBufferListener();
                                        case PLY_USHORT -> new YushortReadValueFromBufferListener();
                                        case PLY_INT -> new YintReadValueFromBufferListener();
                                        case PLY_UINT -> new YuintReadValueFromBufferListener();
                                        case PLY_FLOAT -> new YfloatReadValueFromBufferListener();
                                        case PLY_DOUBLE -> new YdoubleReadValueFromBufferListener();
                                        default -> throw new GeometryDataException();
                                    };
                                    property.setReadValueFromBufferListener(bufferListener);
                                }
                                case "z" -> {
                                    verticesAvailable = true;
                                    final var bufferListener = switch (property.getValueType()) {
                                        case PLY_INT8 -> new Zint8ReadValueFromBufferListener();
                                        case PLY_UINT8 -> new Zuint8ReadValueFromBufferListener();
                                        case PLY_INT16 -> new Zint16ReadValueFromBufferListener();
                                        case PLY_UINT16 -> new Zuint16ReadValueFromBufferListener();
                                        case PLY_INT32 -> new Zint32ReadValueFromBufferListener();
                                        case PLY_UINT32 -> new Zuint32ReadValueFromBufferListener();
                                        case PLY_FLOAT32 -> new Zfloat32ReadValueFromBufferListener();
                                        case PLY_FLOAT64 -> new Zfloat64ReadValueFromBufferListener();
                                        case PLY_CHAR -> new ZcharReadValueFromBufferListener();
                                        case PLY_UCHAR -> new ZucharReadValueFromBufferListener();
                                        case PLY_SHORT -> new ZshortReadValueFromBufferListener();
                                        case PLY_USHORT -> new ZushortReadValueFromBufferListener();
                                        case PLY_INT -> new ZintReadValueFromBufferListener();
                                        case PLY_UINT -> new ZuintReadValueFromBufferListener();
                                        case PLY_FLOAT -> new ZfloatReadValueFromBufferListener();
                                        case PLY_DOUBLE -> new ZdoubleReadValueFromBufferListener();
                                        default -> throw new GeometryDataException();
                                    };
                                    property.setReadValueFromBufferListener(bufferListener);
                                }
                                case "nx" -> {
                                    normalsAvailable = true;
                                    final var bufferListener = switch (property.getValueType()) {
                                        case PLY_INT8 -> new NXint8ReadValueFromBufferListener();
                                        case PLY_UINT8 -> new NXuint8ReadValueFromBufferListener();
                                        case PLY_INT16 -> new NXint16ReadValueFromBufferListener();
                                        case PLY_UINT16 -> new NXuint16ReadValueFromBufferListener();
                                        case PLY_INT32 -> new NXint32ReadValueFromBufferListener();
                                        case PLY_UINT32 -> new NXuint32ReadValueFromBufferListener();
                                        case PLY_FLOAT32 -> new NXfloat32ReadValueFromBufferListener();
                                        case PLY_FLOAT64 -> new NXfloat64ReadValueFromBufferListener();
                                        case PLY_CHAR -> new NXcharReadValueFromBufferListener();
                                        case PLY_UCHAR -> new NXucharReadValueFromBufferListener();
                                        case PLY_SHORT -> new NXshortReadValueFromBufferListener();
                                        case PLY_USHORT -> new NXushortReadValueFromBufferListener();
                                        case PLY_INT -> new NXintReadValueFromBufferListener();
                                        case PLY_UINT -> new NXuintReadValueFromBufferListener();
                                        case PLY_FLOAT -> new NXfloatReadValueFromBufferListener();
                                        case PLY_DOUBLE -> new NXdoubleReadValueFromBufferListener();
                                        default -> throw new GeometryDataException();
                                    };
                                    property.setReadValueFromBufferListener(bufferListener);
                                }
                                case "ny" -> {
                                    normalsAvailable = true;
                                    final var bufferListener = switch (property.getValueType()) {
                                        case PLY_INT8 -> new NYint8ReadValueFromBufferListener();
                                        case PLY_UINT8 -> new NYuint8ReadValueFromBufferListener();
                                        case PLY_INT16 -> new NYint16ReadValueFromBufferListener();
                                        case PLY_UINT16 -> new NYuint16ReadValueFromBufferListener();
                                        case PLY_INT32 -> new NYint32ReadValueFromBufferListener();
                                        case PLY_UINT32 -> new NYuint32ReadValueFromBufferListener();
                                        case PLY_FLOAT32 -> new NYfloat32ReadValueFromBufferListener();
                                        case PLY_FLOAT64 -> new NYfloat64ReadValueFromBufferListener();
                                        case PLY_CHAR -> new NYcharReadValueFromBufferListener();
                                        case PLY_UCHAR -> new NYucharReadValueFromBufferListener();
                                        case PLY_SHORT -> new NYshortReadValueFromBufferListener();
                                        case PLY_USHORT -> new NYushortReadValueFromBufferListener();
                                        case PLY_INT -> new NYintReadValueFromBufferListener();
                                        case PLY_UINT -> new NYuintReadValueFromBufferListener();
                                        case PLY_FLOAT -> new NYfloatReadValueFromBufferListener();
                                        case PLY_DOUBLE -> new NYdoubleReadValueFromBufferListener();
                                        default -> throw new GeometryDataException();
                                    };
                                    property.setReadValueFromBufferListener(bufferListener);
                                }
                                case "nz" -> {
                                    normalsAvailable = true;
                                    final var bufferListener = switch (property.getValueType()) {
                                        case PLY_INT8 -> new NZint8ReadValueFromBufferListener();
                                        case PLY_UINT8 -> new NZuint8ReadValueFromBufferListener();
                                        case PLY_INT16 -> new NZint16ReadValueFromBufferListener();
                                        case PLY_UINT16 -> new NZuint16ReadValueFromBufferListener();
                                        case PLY_INT32 -> new NZint32ReadValueFromBufferListener();
                                        case PLY_UINT32 -> new NZuint32ReadValueFromBufferListener();
                                        case PLY_FLOAT32 -> new NZfloat32ReadValueFromBufferListener();
                                        case PLY_FLOAT64 -> new NZfloat64ReadValueFromBufferListener();
                                        case PLY_CHAR -> new NZcharReadValueFromBufferListener();
                                        case PLY_UCHAR -> new NZucharReadValueFromBufferListener();
                                        case PLY_SHORT -> new NZshortReadValueFromBufferListener();
                                        case PLY_USHORT -> new NZushortReadValueFromBufferListener();
                                        case PLY_INT -> new NZintReadValueFromBufferListener();
                                        case PLY_UINT -> new NZuintReadValueFromBufferListener();
                                        case PLY_FLOAT -> new NZfloatReadValueFromBufferListener();
                                        case PLY_DOUBLE -> new NZdoubleReadValueFromBufferListener();
                                        default -> throw new GeometryDataException();
                                    };
                                    property.setReadValueFromBufferListener(bufferListener);
                                }
                                case RED_PROPERTY -> {
                                    colorsAvailable = true;
                                    colorComponents++;
                                    final var bufferListener = switch (property.getValueType()) {
                                        case PLY_INT8 -> new RedInt8ReadValueFromBufferListener();
                                        case PLY_UINT8 -> new RedUint8ReadValueFromBufferListener();
                                        case PLY_INT16 -> new RedInt16ReadValueFromBufferListener();
                                        case PLY_UINT16 -> new RedUint16ReadValueFromBufferListener();
                                        case PLY_INT32 -> new RedInt32ReadValueFromBufferListener();
                                        case PLY_UINT32 -> new RedUint32ReadValueFromBufferListener();
                                        case PLY_FLOAT32 -> new RedFloat32ReadValueFromBufferListener();
                                        case PLY_FLOAT64 -> new RedFloat64ReadValueFromBufferListener();
                                        case PLY_CHAR -> new RedCharReadValueFromBufferListener();
                                        case PLY_UCHAR -> new RedUcharReadValueFromBufferListener();
                                        case PLY_SHORT -> new RedShortReadValueFromBufferListener();
                                        case PLY_USHORT -> new RedUshortReadValueFromBufferListener();
                                        case PLY_INT -> new RedIntReadValueFromBufferListener();
                                        case PLY_UINT -> new RedUintReadValueFromBufferListener();
                                        case PLY_FLOAT -> new RedFloatReadValueFromBufferListener();
                                        case PLY_DOUBLE -> new RedDoubleReadValueFromBufferListener();
                                        default -> throw new GeometryDataException();
                                    };
                                    property.setReadValueFromBufferListener(bufferListener);
                                }
                                case GREEN_PROPERTY -> {
                                    colorsAvailable = true;
                                    colorComponents++;
                                    final var bufferListener = switch (property.getValueType()) {
                                        case PLY_INT8 -> new GreenInt8ReadValueFromBufferListener();
                                        case PLY_UINT8 -> new GreenUint8ReadValueFromBufferListener();
                                        case PLY_INT16 -> new GreenInt16ReadValueFromBufferListener();
                                        case PLY_UINT16 -> new GreenUint16ReadValueFromBufferListener();
                                        case PLY_INT32 -> new GreenInt32ReadValueFromBufferListener();
                                        case PLY_UINT32 -> new GreenUint32ReadValueFromBufferListener();
                                        case PLY_FLOAT32 -> new GreenFloat32ReadValueFromBufferListener();
                                        case PLY_FLOAT64 -> new GreenFloat64ReadValueFromBufferListener();
                                        case PLY_CHAR -> new GreenCharReadValueFromBufferListener();
                                        case PLY_UCHAR -> new GreenUcharReadValueFromBufferListener();
                                        case PLY_SHORT -> new GreenShortReadValueFromBufferListener();
                                        case PLY_USHORT -> new GreenUshortReadValueFromBufferListener();
                                        case PLY_INT -> new GreenIntReadValueFromBufferListener();
                                        case PLY_UINT -> new GreenUintReadValueFromBufferListener();
                                        case PLY_FLOAT -> new GreenFloatReadValueFromBufferListener();
                                        case PLY_DOUBLE -> new GreenDoubleReadValueFromBufferListener();
                                        default -> throw new GeometryDataException();
                                    };
                                    property.setReadValueFromBufferListener(bufferListener);
                                }
                                case BLUE_PROPERTY -> {
                                    colorsAvailable = true;
                                    colorComponents++;
                                    final var bufferListener = switch (property.getValueType()) {
                                        case PLY_INT8 -> new BlueInt8ReadValueFromBufferListener();
                                        case PLY_UINT8 -> new BlueUint8ReadValueFromBufferListener();
                                        case PLY_INT16 -> new BlueInt16ReadValueFromBufferListener();
                                        case PLY_UINT16 -> new BlueUint16ReadValueFromBufferListener();
                                        case PLY_INT32 -> new BlueInt32ReadValueFromBufferListener();
                                        case PLY_UINT32 -> new BlueUint32ReadValueFromBufferListener();
                                        case PLY_FLOAT32 -> new BlueFloat32ReadValueFromBufferListener();
                                        case PLY_FLOAT64 -> new BlueFloat64ReadValueFromBufferListener();
                                        case PLY_CHAR -> new BlueCharReadValueFromBufferListener();
                                        case PLY_UCHAR -> new BlueUcharReadValueFromBufferListener();
                                        case PLY_SHORT -> new BlueShortReadValueFromBufferListener();
                                        case PLY_USHORT -> new BlueUshortReadValueFromBufferListener();
                                        case PLY_INT -> new BlueIntReadValueFromBufferListener();
                                        case PLY_UINT -> new BlueUintReadValueFromBufferListener();
                                        case PLY_FLOAT -> new BlueFloatReadValueFromBufferListener();
                                        case PLY_DOUBLE -> new BlueDoubleReadValueFromBufferListener();
                                        default -> throw new GeometryDataException();
                                    };
                                    property.setReadValueFromBufferListener(bufferListener);
                                }
                                case ALPHA_PROPERTY -> {
                                    colorsAvailable = true;
                                    colorComponents++;
                                    final var bufferListener = switch (property.getValueType()) {
                                        case PLY_INT8 -> new AlphaInt8ReadValueFromBufferListener();
                                        case PLY_UINT8 -> new AlphaUint8ReadValueFromBufferListener();
                                        case PLY_INT16 -> new AlphaInt16ReadValueFromBufferListener();
                                        case PLY_UINT16 -> new AlphaUint16ReadValueFromBufferListener();
                                        case PLY_INT32 -> new AlphaInt32ReadValueFromBufferListener();
                                        case PLY_UINT32 -> new AlphaUint32ReadValueFromBufferListener();
                                        case PLY_FLOAT32 -> new AlphaFloat32ReadValueFromBufferListener();
                                        case PLY_FLOAT64 -> new AlphaFloat64ReadValueFromBufferListener();
                                        case PLY_CHAR -> new AlphaCharReadValueFromBufferListener();
                                        case PLY_UCHAR -> new AlphaUcharReadValueFromBufferListener();
                                        case PLY_SHORT -> new AlphaShortReadValueFromBufferListener();
                                        case PLY_USHORT -> new AlphaUshortReadValueFromBufferListener();
                                        case PLY_INT -> new AlphaIntReadValueFromBufferListener();
                                        case PLY_UINT -> new AlphaUintReadValueFromBufferListener();
                                        case PLY_FLOAT -> new AlphaFloatReadValueFromBufferListener();
                                        case PLY_DOUBLE -> new AlphaDoubleReadValueFromBufferListener();
                                        default -> throw new GeometryDataException();
                                    };
                                    property.setReadValueFromBufferListener(bufferListener);
                                }
                                default -> setUpTextureOrDiffuseProperty(property, vertexPropertyNames, textureNames);
                            }

                            // update vertex data size
                            if (reader.header.getStorageMode() != PLYStorageMode.PLY_ASCII) {
                                vertexDataSize += sizeForDataType(property.getValueType());
                            }
                        }

                    } else if (FACE_ELEMENT.equals(element.getName())) {
                        faceElement = element;

                        // obtain number of faces
                        numberOfFaces = element.getNumberOfInstances();

                        for (final var property : element.getProperties()) {

                            // set listener to read data from stream
                            setReadValueFromStreamListener(property, reader.header.getStorageMode());

                            if (property.getPropertyType() == PLYPropertyType.PROPERTY_PLY_LIST) {
                                // set listeners to get number of elements in a
                                // list
                                setReadLengthValueFromBufferListener(property);
                                setReadLengthValueFromStreamListener(property, reader.header.getStorageMode());
                            }

                            if (numberOfFaces > 0 && property.getPropertyType() == PLYPropertyType.PROPERTY_PLY_LIST
                                    && TEXCOORD_PROPERTY.equals(property.getName())) {
                                texcoordProperty = property;
                                textureCoordinatesAvailable = true;
                                continue;
                            }

                            if (numberOfFaces > 0 && property.getPropertyType() == PLYPropertyType.PROPERTY_PLY_SCALAR
                                    && TEXNUMBER_PROPERTY.equals(property.getName())) {
                                texnumberProperty = property;
                                continue;
                            }

                            if (reader.faceColorsEnabled && numberOfFaces > 0
                                    && property.getPropertyType() == PLYPropertyType.PROPERTY_PLY_SCALAR) {
                                switch (property.getName()) {
                                    case RED_PROPERTY -> faceRedProperty = property;
                                    case GREEN_PROPERTY -> faceGreenProperty = property;
                                    case BLUE_PROPERTY -> faceBlueProperty = property;
                                    case ALPHA_PROPERTY -> faceAlphaProperty = property;
                                    default -> {
                                        // not a color component
                                    }
                                }
                            }

                            if (!isIndexList(property)) {
                                // other face properties are read and discarded
                                continue;
                            }

                            indexProperty = property;
                            final var bufferListener = switch (property.getValueType()) {
                                case PLY_INT8 -> new FaceInt8ReadValueFromBufferListener();
                                case PLY_UINT8 -> new FaceUint8ReadValueFromBufferListener();
                                case PLY_INT16 -> new FaceInt16ReadValueFromBufferListener();
                                case PLY_UINT16 -> new FaceUint16ReadValueFromBufferListener();
                                case PLY_INT32 -> new FaceInt32ReadValueFromBufferListener();
                                case PLY_UINT32 -> new FaceUint32ReadValueFromBufferListener();
                                case PLY_FLOAT32 -> new FaceFloat32ReadValueFromBufferListener();
                                case PLY_FLOAT64 -> new FaceFloat64ReadValueFromBufferListener();
                                case PLY_CHAR -> new FaceCharReadValueFromBufferListener();
                                case PLY_UCHAR -> new FaceUcharReadValueFromBufferListener();
                                case PLY_SHORT -> new FaceShortReadValueFromBufferListener();
                                case PLY_USHORT -> new FaceUshortReadValueFromBufferListener();
                                case PLY_INT -> new FaceIntReadValueFromBufferListener();
                                case PLY_UINT -> new FaceUintReadValueFromBufferListener();
                                case PLY_FLOAT -> new FaceFloatReadValueFromBufferListener();
                                case PLY_DOUBLE -> new FaceDoubleReadValueFromBufferListener();
                                default -> throw new GeometryDataException();
                            };
                            property.setReadValueFromBufferListener(bufferListener);
                        }

                        if (numberOfFaces > 0 && indexProperty == null) {
                            // faces need a list of vertex indices
                            throw new GeometryDataException();
                        }
                        indicesAvailable = numberOfFaces > 0 && indexProperty != null;
                    } else {
                        // other elements are skipped, so their values must be
                        // read when they are located before vertices or faces
                        setUpSkippedElement(element);
                        if (reader.edgesEnabled && edgeElement == null && EDGE_ELEMENT.equals(element.getName())
                                && element.getNumberOfInstances() > 0) {
                            setUpEdgeElement(element);
                        }
                    }
                }

                setUpFaceColors();

                if (reader.header.getStorageMode() != PLYStorageMode.PLY_ASCII) {
                    // Binary storage mode (either Little endian or Big
                    // endian)
                    fetchVertexListener = new BinaryVertexFetcherListener();
                } else {
                    // ASCII storage mode
                    fetchVertexListener = new AsciiVertexFetcherListener();
                }

                // find first vertex and face positions in stream
                findFirstVertexAndFaceStreamPosition();

                if (vertexElement == null || !firstVertexStreamPositionAvailable) {
                    throw new GeometryDataException();
                }

                currentFace = 0;
                currentVertex = 0;
                if (isPointCloud()) {
                    if (hasTriangleStrips()) {
                        // do not silently drop the surface of the mesh
                        throw new GeometryDataException("Triangle strips are not supported");
                    }
                    // point clouds have no faces, so vertices are read
                    // consecutively
                    if (numberOfVertices == 0) {
                        throw new GeometryDataException();
                    }
                    fileAccess.seek(firstVertexStreamPosition);
                } else {
                    // set stream into 1st face position
                    if (!firstFaceStreamPositionAvailable) {
                        throw new GeometryDataException();
                    }
                    fileAccess.seek(firstFaceStreamPosition);
                }

            } catch (final NotAvailableException e) {
                throw new GeometryDataException(e);
            }
        }

        /**
         * Activates the colors of faces when faces have red, green and blue components, making chunks have at least
         * as many color components as faces. Otherwise, the candidate properties are dropped, so they are skipped.
         */
        private void setUpFaceColors() {
            if (faceRedProperty == null || faceGreenProperty == null || faceBlueProperty == null) {
                faceRedProperty = faceGreenProperty = faceBlueProperty = faceAlphaProperty = null;
                return;
            }

            faceColorsActive = true;
            colorsAvailable = true;
            final var faceComponents = faceAlphaProperty != null ? RGBA_COMPONENTS : RGB_COMPONENTS;
            if (colorComponents < faceComponents) {
                colorComponents = faceComponents;
            }
        }

        /**
         * Creates one material for each {@code TextureFile} comment of the header, having the texture file as its
         * diffuse texture map. Materials and textures are identified by the order in the file.
         */
        private void readTextureMaterials() {
            for (final var comment : reader.header.getComments()) {
                final var fileName = TextLines.argumentsOf(comment, TEXTURE_FILE_COMMENT);
                if (fileName != null) {
                    final var id = materials.size();
                    final var material = new Material();
                    material.setId(id);
                    material.setDiffuseTextureMap(new Texture(fileName, id));
                    materials.add(material);
                }
            }
        }

        /**
         * Finds the first pair of names of vertex properties holding texture coordinates that are both present.
         *
         * @param vertexPropertyNames names of all vertex properties.
         * @return names of the horizontal and vertical coordinates, or null if there is no complete pair.
         */
        private String[] findTextureCoordinateNames(final Set<String> vertexPropertyNames) {
            for (final var names : TEXTURE_COORDINATE_NAMES) {
                if (vertexPropertyNames.contains(names[0]) && vertexPropertyNames.contains(names[1])) {
                    return names;
                }
            }
            return null;
        }

        /**
         * Sets the listener of a vertex property that is a texture coordinate or a diffuse color component. Diffuse
         * components are only used when the vertex has no component of the same color named {@code red},
         * {@code green} or {@code blue}. Other scalar properties become extra attributes when they are enabled
         * (the first property of each name only), and the remaining ones are left without listener, so they are
         * ignored.
         *
         * @param property            vertex property.
         * @param vertexPropertyNames names of all vertex properties.
         * @param textureNames        names of the texture coordinates of vertices, or null if there are none.
         * @throws NotAvailableException if the property is not valid.
         */
        private void setUpTextureOrDiffuseProperty(final PLYProperty property, final Set<String> vertexPropertyNames,
                                                   final String[] textureNames) throws NotAvailableException {
            final var name = property.getName();
            final var type = property.getValueType();
            final var diffuseComponent = switch (name) {
                case DIFFUSE_RED_PROPERTY -> !vertexPropertyNames.contains(RED_PROPERTY) ? 0 : -1;
                case DIFFUSE_GREEN_PROPERTY -> !vertexPropertyNames.contains(GREEN_PROPERTY) ? 1 : -1;
                case DIFFUSE_BLUE_PROPERTY -> !vertexPropertyNames.contains(BLUE_PROPERTY) ? 2 : -1;
                default -> -1;
            };

            if (diffuseComponent >= 0) {
                colorsAvailable = true;
                colorComponents++;
                property.setReadValueFromBufferListener(new DiffuseColorReadValueFromBufferListener(type,
                        diffuseComponent));
            } else if (textureNames != null && name.equals(textureNames[0])) {
                property.setReadValueFromBufferListener(new TextureCoordinateReadValueFromBufferListener(type, true));
            } else if (textureNames != null && name.equals(textureNames[1])) {
                property.setReadValueFromBufferListener(new TextureCoordinateReadValueFromBufferListener(type,
                        false));
            } else if (reader.extraAttributesEnabled
                    && property.getPropertyType() == PLYPropertyType.PROPERTY_PLY_SCALAR
                    && extraReaders.stream().noneMatch(r -> r.name.equals(name))) {
                final var extraReader = new ExtraAttributeReader(name, type);
                extraReaders.add(extraReader);
                property.setReadValueFromBufferListener(extraReader);
            }
        }

        /**
         * Indicates whether a face property is the list of vertex indices,
         * which is named {@code vertex_indices} or {@code vertex_index}.
         *
         * @param property a face property.
         * @return true if the property is the list of vertex indices.
         * @throws NotAvailableException if the property is not valid.
         */
        private boolean isIndexList(final PLYProperty property) throws NotAvailableException {
            return property.getPropertyType() == PLYPropertyType.PROPERTY_PLY_LIST
                    && (VERTEX_INDICES_PROPERTY.equals(property.getName())
                    || VERTEX_INDEX_PROPERTY.equals(property.getName()));
        }

        /**
         * Returns size in bytes for a given data type.
         *
         * @param type A data type.
         * @return Size in bytes for a given data type.
         */
        private long sizeForDataType(final PLYDataType type) {
            return switch (type) {
                case PLY_INT8, PLY_UINT8, PLY_CHAR, PLY_UCHAR -> Byte.BYTES;
                case PLY_INT16, PLY_UINT16, PLY_SHORT, PLY_USHORT -> Short.BYTES;
                case PLY_INT32, PLY_UINT32, PLY_FLOAT32, PLY_INT, PLY_UINT, PLY_FLOAT -> Integer.BYTES;
                case PLY_FLOAT64, PLY_DOUBLE -> Double.BYTES;
            };
        }

        /**
         * Sets the listeners needed to read and discard the values of an element that is neither the vertices nor the
         * faces.
         *
         * @param element element of the header.
         * @throws NotAvailableException if a property of the element is not valid.
         */
        private void setUpSkippedElement(final PLYElement element) throws NotAvailableException {
            for (final var property : element.getProperties()) {
                setReadValueFromStreamListener(property, reader.header.getStorageMode());
                if (property.getPropertyType() == PLYPropertyType.PROPERTY_PLY_LIST) {
                    setReadLengthValueFromBufferListener(property);
                    setReadLengthValueFromStreamListener(property, reader.header.getStorageMode());
                }
            }
        }

        /**
         * Finds the properties of the edge element holding the vertices of each edge, and checks that edges can be
         * read.
         *
         * @param element element containing the edges.
         * @throws GeometryDataException if a vertex property is missing or is a list, or the limit of vertices in a
         *                               chunk is below 2.
         * @throws NotAvailableException if a property of the element is not valid.
         */
        private void setUpEdgeElement(final PLYElement element) throws GeometryDataException, NotAvailableException {
            for (final var property : element.getProperties()) {
                if (property.getPropertyType() != PLYPropertyType.PROPERTY_PLY_SCALAR) {
                    continue;
                }
                if (EDGE_VERTEX1_PROPERTY.equals(property.getName()) && edgeVertex1Property == null) {
                    edgeVertex1Property = property;
                } else if (EDGE_VERTEX2_PROPERTY.equals(property.getName()) && edgeVertex2Property == null) {
                    edgeVertex2Property = property;
                }
            }

            if (edgeVertex1Property == null || edgeVertex2Property == null
                    || reader.getEffectiveMaxVerticesInChunk() < EDGE_VERTICES) {
                throw new GeometryDataException();
            }

            edgeElement = element;
            numberOfEdges = element.getNumberOfInstances();
        }

        /**
         * Gets the size in bytes of each instance of an element of a binary file.
         *
         * @param element element of the header.
         * @return size in bytes, or -1 if it is not constant because the file is ASCII or the element has lists.
         * @throws NotAvailableException if a property of the element is not valid.
         */
        private long fixedElementSize(final PLYElement element) throws NotAvailableException {
            if (reader.header.getStorageMode() == PLYStorageMode.PLY_ASCII) {
                return -1L;
            }
            if (element == vertexElement) {
                return vertexDataSize;
            }
            var size = 0L;
            for (final var property : element.getProperties()) {
                if (property.getPropertyType() == PLYPropertyType.PROPERTY_PLY_LIST) {
                    return -1L;
                }
                size += sizeForDataType(property.getValueType());
            }
            return size;
        }

        /**
         * Finds in file stream the location of the first vertex and face.
         * Elements are traversed in the order of the header. The ones located before vertices and faces are skipped,
         * without reading them when their size is constant. When edges are enabled and the file has them, the first
         * edge is also located, so the elements located before it are skipped too.
         *
         * @throws GeometryDataException Raised if file is corrupted and location of
         *                               first vertex, face or edge cannot be found.
         * @throws NotAvailableException Raised if header does not contain a
         *                               given element.
         * @throws IOException           if an I/O error occurs.
         */
        private void findFirstVertexAndFaceStreamPosition()
                throws GeometryDataException, NotAvailableException, IOException {

            final var buffer = ByteBuffer.allocate(BUFFER_SIZE);

            long nElems;
            var counter = 0L;

            // iterate over elements in header
            for (final var element : reader.header.getElements()) {
                if (!element.isValidElement()) {
                    throw new GeometryDataException();
                }

                if (VERTEX_ELEMENT.equals(element.getName())) {
                    // FIRST VERTEX FOUND!
                    firstVertexStreamPosition = fileAccess.getPosition();
                    firstVertexStreamPositionAvailable = true;

                    vertexElement = element;

                } else if (FACE_ELEMENT.equals(element.getName())) {
                    // FIRST FACE FOUND!
                    firstFaceStreamPosition = fileAccess.getPosition();
                    firstFaceStreamPositionAvailable = true;

                    faceElement = element;
                } else if (element == edgeElement) {
                    // FIRST EDGE FOUND!
                    firstEdgeStreamPosition = fileAccess.getPosition();
                    firstEdgeStreamPositionAvailable = true;
                }

                nElems = element.getNumberOfInstances();
                final var elementSize = fixedElementSize(element);
                // vertices of point clouds are read consecutively, so their end
                // is checked when reading them
                if (elementSize > 0 && !(isPointCloud() && element == vertexElement)
                        && nElems > (file.length() - fileAccess.getPosition()) / elementSize) {
                    // file does not contain all the declared data
                    throw new GeometryDataException();
                }

                // stop once the first vertex, the first face (point clouds do not need it) and, when edges are
                // read, the first edge are known
                final var stop = firstVertexStreamPositionAvailable
                        && (firstFaceStreamPositionAvailable || isPointCloud())
                        && (edgeElement == null || firstEdgeStreamPositionAvailable);
                if (stop) {
                    break;
                }

                if (elementSize >= 0) {
                    fileAccess.seek(fileAccess.getPosition() + nElems * elementSize);
                    counter += nElems;
                    continue;
                }

                // repeat properties iteration for each element
                for (var i = 0L; i < nElems; i++) {
                    if (element == vertexElement) {
                        // vertices are read here to find the faces, so their positions are kept
                        addVertexPosition(i, fileAccess.getPosition());
                    }

                    PLYReadValueFromStreamListener readLengthValueFromStreamListener;
                    PLYReadValueFromBufferListener readLengthValueFromBufferListener;
                    PLYReadValueFromStreamListener readValueFromStreamListener;

                    // iterate on properties of element
                    for (final var property : element.getProperties()) {
                        if (!property.isValidProperty()) {
                            throw new GeometryDataException();
                        }

                        // number of elements in list (initially assume that is
                        // scalar, hence 1
                        listElems = 1;

                        if (property.getPropertyType() == PLYPropertyType.PROPERTY_PLY_LIST) {
                            // read number of list elements
                            readLengthValueFromStreamListener = property.getReadLengthValueFromStreamListener();
                            readLengthValueFromStreamListener.readFromStream(buffer);

                            if (fileAccess.isEndOfStream() && (counter < (totalInstances - 1))) {
                                throw new GeometryDataException();
                            }

                            readLengthValueFromBufferListener = property.getReadLengthValueFromBufferListener();
                            readLengthValueFromBufferListener.readValueFromBuffer(buffer);
                        }

                        // set delegate to read from stream
                        readValueFromStreamListener = property.getReadValueFromStreamListener();

                        // read property data
                        for (var u = 0L; u < listElems; u++) {
                            readValueFromStreamListener.readFromStream(buffer);

                            if (fileAccess.isEndOfStream() && (counter < (totalInstances - 1))) {
                                throw new GeometryDataException();
                            }
                        }
                    }

                    counter++;
                }
            }
        }

        /**
         * Sets the listener to read data from the file stream for a given
         * PLY header property and using provided storage mode.
         *
         * @param property    A PLY header property.
         * @param storageMode Storage mode of file.
         * @throws NotAvailableException Raised if the listener cannot be set
         *                               for provided property and storage mode.
         */
        private void setReadValueFromStreamListener(final PLYProperty property, final PLYStorageMode storageMode)
                throws NotAvailableException {
            property.setReadValueFromStreamListener(getReadFromStreamListener(property.getValueType(), storageMode));
        }

        /**
         * Sets the listener to read length value of a property from the file
         * stream for a given PLY header property and using provided storage
         * mode.
         *
         * @param property    A PLY header property.
         * @param storageMode Storage mode of file.
         * @throws NotAvailableException Raised if the listener cannot be set
         *                               for provided property and storage mode.
         */
        private void setReadLengthValueFromStreamListener(
                final PLYProperty property, final PLYStorageMode storageMode) throws NotAvailableException {
            property.setReadLengthValueFromStreamListener(
                    getReadFromStreamListener(property.getLengthType(), storageMode));
        }

        /**
         * Returns a listener to read data from the file stream using provided
         * data type (int8, uint8, int16, uint16, etc.) and storage mode (ascii,
         * little endian or big endian).
         *
         * @param dataType    Data type to read.
         * @param storageMode Storage mode of file.
         * @return A listener.
         */
        private PLYReadValueFromStreamListener getReadFromStreamListener(
                final PLYDataType dataType, final PLYStorageMode storageMode) {
            return switch (dataType) {
                case PLY_INT8 -> switch (storageMode) {
                    case PLY_ASCII -> new AsciiInt8ReadValueFromStreamListener();
                    case PLY_LITTLE_ENDIAN, PLY_BIG_ENDIAN -> new BinaryInt8ReadValueFromStreamListener();
                };
                case PLY_UINT8 -> switch (storageMode) {
                    case PLY_ASCII -> new AsciiUint8ReadValueFromStreamListener();
                    case PLY_LITTLE_ENDIAN, PLY_BIG_ENDIAN -> new BinaryUint8ReadValueFromStreamListener();
                };
                case PLY_INT16 -> switch (storageMode) {
                    case PLY_ASCII -> new AsciiInt16ReadValueFromStreamListener();
                    case PLY_LITTLE_ENDIAN -> new BinaryLittleEndianInt16ReadValueFromStreamListener();
                    case PLY_BIG_ENDIAN -> new BinaryBigEndianInt16ReadValueFromStreamListener();
                };
                case PLY_UINT16 -> switch (storageMode) {
                    case PLY_ASCII -> new AsciiUint16ReadValueFromStreamListener();
                    case PLY_LITTLE_ENDIAN -> new BinaryLittleEndianUint16ReadValueFromStreamListener();
                    case PLY_BIG_ENDIAN -> new BinaryBigEndianUint16ReadValueFromStreamListener();
                };
                case PLY_INT32 -> switch (storageMode) {
                    case PLY_ASCII -> new AsciiInt32ReadValueFromStreamListener();
                    case PLY_LITTLE_ENDIAN -> new BinaryLittleEndianInt32ReadValueFromStreamListener();
                    case PLY_BIG_ENDIAN -> new BinaryBigEndianInt32ReadValueFromStreamListener();
                };
                case PLY_UINT32 -> switch (storageMode) {
                    case PLY_ASCII -> new AsciiUint32ReadValueFromStreamListener();
                    case PLY_LITTLE_ENDIAN -> new BinaryLittleEndianUint32ReadValueFromStreamListener();
                    case PLY_BIG_ENDIAN -> new BinaryBigEndianUint32ReadValueFromStreamListener();
                };
                case PLY_FLOAT32 -> switch (storageMode) {
                    case PLY_ASCII -> new AsciiFloat32ReadValueFromStreamListener();
                    case PLY_LITTLE_ENDIAN -> new BinaryLittleEndianFloat32ReadValueFromStreamListener();
                    case PLY_BIG_ENDIAN -> new BinaryBigEndianFloat32ReadValueFromStreamListener();
                };
                case PLY_FLOAT64 -> switch (storageMode) {
                    case PLY_ASCII -> new AsciiFloat64ReadValueFromStreamListener();
                    case PLY_LITTLE_ENDIAN -> new BinaryLittleEndianFloat64ReadValueFromStreamListener();
                    case PLY_BIG_ENDIAN -> new BinaryBigEndianFloat64ReadValueFromStreamListener();
                };
                case PLY_CHAR -> switch (storageMode) {
                    case PLY_ASCII -> new AsciiCharReadValueFromStreamListener();
                    case PLY_LITTLE_ENDIAN, PLY_BIG_ENDIAN -> new BinaryCharReadValueFromStreamListener();
                };
                case PLY_UCHAR -> switch (storageMode) {
                    case PLY_ASCII -> new AsciiUcharReadValueFromStreamListener();
                    case PLY_LITTLE_ENDIAN, PLY_BIG_ENDIAN -> new BinaryUcharReadValueFromStreamListener();
                };
                case PLY_SHORT -> switch (storageMode) {
                    case PLY_ASCII -> new AsciiShortReadValueFromStreamListener();
                    case PLY_LITTLE_ENDIAN -> new BinaryLittleEndianShortReadValueFromStreamListener();
                    case PLY_BIG_ENDIAN -> new BinaryBigEndianShortReadValueFromStreamListener();
                };
                case PLY_USHORT -> switch (storageMode) {
                    case PLY_ASCII -> new AsciiUshortReadValueFromStreamListener();
                    case PLY_LITTLE_ENDIAN -> new BinaryLittleEndianUshortReadValueFromStreamListener();
                    case PLY_BIG_ENDIAN -> new BinaryBigEndianUshortReadValueFromStreamListener();
                };
                case PLY_INT -> switch (storageMode) {
                    case PLY_ASCII -> new AsciiIntReadValueFromStreamListener();
                    case PLY_LITTLE_ENDIAN -> new BinaryLittleEndianIntReadValueFromStreamListener();
                    case PLY_BIG_ENDIAN -> new BinaryBigEndianIntReadValueFromStreamListener();
                };
                case PLY_UINT -> switch (storageMode) {
                    case PLY_ASCII -> new AsciiUintReadValueFromStreamListener();
                    case PLY_LITTLE_ENDIAN -> new BinaryLittleEndianUintReadValueFromStreamListener();
                    case PLY_BIG_ENDIAN -> new BinaryBigEndianUintReadValueFromStreamListener();
                };
                case PLY_FLOAT -> switch (storageMode) {
                    case PLY_ASCII -> new AsciiFloatReadValueFromStreamListener();
                    case PLY_LITTLE_ENDIAN -> new BinaryLittleEndianFloatReadValueFromStreamListener();
                    case PLY_BIG_ENDIAN -> new BinaryBigEndianFloatReadValueFromStreamListener();
                };
                case PLY_DOUBLE -> switch (storageMode) {
                    case PLY_ASCII -> new AsciiDoubleReadValueFromStreamListener();
                    case PLY_LITTLE_ENDIAN -> new BinaryLittleEndianDoubleReadValueFromStreamListener();
                    case PLY_BIG_ENDIAN -> new BinaryBigEndianDoubleReadValueFromStreamListener();
                };
            };
        }

        /**
         * Sets the listener to read length value from temporal buffer to
         * provided property.
         *
         * @param property A PLY header property.
         * @throws NotAvailableException Raised if a listener cannot be set
         *                               for given property because its data type is not supported.
         */
        private void setReadLengthValueFromBufferListener(final PLYProperty property) throws NotAvailableException {
            final var lengthListener = switch (property.getLengthType()) {
                case PLY_INT8 -> new FaceInt8ReadLengthValueFromBufferListener();
                case PLY_UINT8 -> new FaceUint8ReadLengthValueFromBufferListener();
                case PLY_INT16 -> new FaceInt16ReadLengthValueFromBufferListener();
                case PLY_UINT16 -> new FaceUint16ReadLengthValueFromBufferListener();
                case PLY_INT32 -> new FaceInt32ReadLengthValueFromBufferListener();
                case PLY_UINT32 -> new FaceUint32ReadLengthValueFromBufferListener();
                case PLY_FLOAT32 -> new FaceFloat32ReadLengthValueFromBufferListener();
                case PLY_FLOAT64 -> new FaceFloat64ReadLengthValueFromBufferListener();
                case PLY_CHAR -> new FaceCharReadLengthValueFromBufferListener();
                case PLY_UCHAR -> new FaceUcharReadLengthValueFromBufferListener();
                case PLY_SHORT -> new FaceShortReadLengthValueFromBufferListener();
                case PLY_USHORT -> new FaceUshortReadLengthValueFromBufferListener();
                case PLY_INT -> new FaceIntReadLengthValueFromBufferListener();
                case PLY_UINT -> new FaceUintReadLengthValueFromBufferListener();
                case PLY_FLOAT -> new FaceFloatReadLengthValueFromBufferListener();
                case PLY_DOUBLE -> new FaceDoubleReadLengthValueFromBufferListener();
                default -> throw new NotAvailableException();
            };
            property.setReadLengthValueFromBufferListener(lengthListener);
        }

        /**
         * Result of reading a single face.
         */
        private enum FaceReadStatus {
            /**
             * Face was added to current chunk.
             */
            ADDED,

            /**
             * Face was discarded, either because triangulation is disabled or
             * because it could not be triangulated.
             */
            SKIPPED,

            /**
             * Face does not fit in current chunk and must be read again in the
             * next one.
             */
            DOES_NOT_FIT
        }

        /**
         * Key of a vertex of the chunk when faces have texture coordinates or colors: the vertex of the file, the
         * texture coordinates of the corner and the packed color of the face.
         *
         * @param index original index of the vertex in the file.
         * @param u     horizontal texture coordinate.
         * @param v     vertical texture coordinate.
         * @param color packed color of the face, or 0 when colors of faces are not used.
         */
        private record TexturedVertexKey(long index, float u, float v, long color) {
        }

        /**
         * Reads a texture coordinate of a vertex from the temporal buffer, whatever its data type is.
         */
        private class TextureCoordinateReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Data type of the value stored in the buffer.
             */
            private final PLYDataType type;

            /**
             * True for the horizontal coordinate, false for the vertical one.
             */
            private final boolean horizontal;

            /**
             * Constructor.
             *
             * @param type       data type of the value stored in the buffer.
             * @param horizontal true for the horizontal coordinate, false for the vertical one.
             */
            TextureCoordinateReadValueFromBufferListener(final PLYDataType type, final boolean horizontal) {
                this.type = type;
                this.horizontal = horizontal;
            }

            /**
             * Reads the texture coordinate from temporal buffer and sets its value on the iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                final var value = (float) toDouble(type, buffer);
                if (horizontal) {
                    texU = value;
                } else {
                    texV = value;
                }
            }
        }

        /**
         * Reads an extra scalar property of a vertex from the temporal buffer, whatever its data type is, and
         * keeps the values of the current chunk. A local class is used because values are converted to
         * {@code float} directly into the arrays of the chunk, without boxing.
         */
        private static final class ExtraAttributeReader implements PLYReadValueFromBufferListener {

            /**
             * Name of the property.
             */
            private final String name;

            /**
             * Data type of the value stored in the buffer.
             */
            private final PLYDataType type;

            /**
             * Last value that was read.
             */
            private float value;

            /**
             * Values of the vertices of the current chunk, or null when there is no chunk being read.
             */
            private float[] values;

            /**
             * Constructor.
             *
             * @param name name of the property.
             * @param type data type of the value stored in the buffer.
             */
            ExtraAttributeReader(final String name, final PLYDataType type) {
                this.name = name;
                this.type = type;
            }

            /**
             * Reads the value from temporal buffer and keeps it.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                value = (float) toDouble(type, buffer);
            }
        }

        /**
         * Reads a diffuse color component of a vertex from the temporal buffer, whatever its data type is.
         */
        private class DiffuseColorReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Data type of the value stored in the buffer.
             */
            private final PLYDataType type;

            /**
             * Color component: 0 for red, 1 for green and 2 for blue.
             */
            private final int component;

            /**
             * Constructor.
             *
             * @param type      data type of the value stored in the buffer.
             * @param component color component: 0 for red, 1 for green and 2 for blue.
             */
            DiffuseColorReadValueFromBufferListener(final PLYDataType type, final int component) {
                this.type = type;
                this.component = component;
            }

            /**
             * Reads the color component from temporal buffer and sets its value on the iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                final var value = (short) toDouble(type, buffer);
                switch (component) {
                    case 0 -> red = value;
                    case 1 -> green = value;
                    default -> blue = value;
                }
            }
        }

        /**
         * Class to fetch vertex position within the file stream for a binary.
         * file.
         */
        private class BinaryVertexFetcherListener implements VertexFetcherListener {

            /**
             * Fetches vertex position and sets current stream position to
             * desired vertex.
             *
             * @param vertexIndex vertexIndex of vertex to be searched.
             * @throws GeometryDataException if file is corrupted.
             * @throws IOException           if an I/O error occurs.
             */
            @Override
            public void fetch(final long vertexIndex) throws GeometryDataException, IOException {

                final var nElems = vertexElement.getNumberOfInstances();
                if (vertexIndex < 0 || vertexIndex >= nElems) {
                    throw new GeometryDataException();
                }

                final var pos = firstVertexStreamPosition + (vertexIndex * vertexDataSize);
                if (fileAccess.getPosition() != pos) {
                    fileAccess.seek(pos);
                }
            }
        }

        /**
         * Class to fetch vertex position within the file stream for an ascii
         * file.
         */
        private class AsciiVertexFetcherListener implements VertexFetcherListener {

            /**
             * Fetches vertex position and sets current stream position to
             * desired vertex.
             *
             * @param vertexIndex vertexIndex of vertex to be searched.
             * @throws GeometryDataException if file is corrupted.
             * @throws IOException           if an I/O error occurs.
             * @throws NotAvailableException if a given element in the header
             *                               is not available.
             */
            @Override
            public void fetch(final long vertexIndex) throws GeometryDataException, IOException, NotAvailableException {

                final var nElems = vertexElement.getNumberOfInstances();
                if (vertexIndex < 0 || vertexIndex >= nElems) {
                    throw new GeometryDataException();
                }

                final var fetchBuffer = ByteBuffer.allocate(BUFFER_SIZE);

                var startStreamPos = firstVertexStreamPosition;
                var startIndex = 0L;

                if (verticesStreamPositions.find(vertexIndex)) {
                    // closest known vertex before or equal to vertexIndex
                    startIndex = verticesStreamPositions.getFoundItem();
                    startStreamPos = verticesStreamPositions.getFoundPosition();
                }

                // if we need to read next vertex, don't do anything, otherwise
                // move to next vertex location if reading some vertex located
                // further on the stream. For previous vertex indices, start from
                // beginning
                if (fileAccess.getPosition() != startStreamPos) {
                    fileAccess.seek(startStreamPos);
                }

                // read from stream until start of data of desired vertex
                for (var i = startIndex; i < vertexIndex; i++) {

                    // when traversing stream of data until reaching desired
                    // vertexIndex, we add all vertex positions into map
                    final var streamPosition = fileAccess.getPosition();
                    addVertexPosition(i, streamPosition);

                    PLYReadValueFromStreamListener readValueFromStreamListener;

                    // iterate on vertex element properties
                    for (final var property : vertexElement.getProperties()) {
                        if (!property.isValidProperty()) {
                            throw new GeometryDataException();
                        }

                        // set delegates to read property value
                        readValueFromStreamListener = property.getReadValueFromStreamListener();
                        // and read value
                        readValueFromStreamListener.readFromStream(fetchBuffer);

                        if (fileAccess.isEndOfStream() && (i < (vertexIndex - 1))) {
                            throw new GeometryDataException();
                        }
                    }
                }

                vertexStreamPosition = fileAccess.getPosition();
            }
        }

        /**
         * Reads x vertex coordinate from temporal buffer using int8 data type.
         */
        private class Xint8ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads x vertex coordinate from temporal buffer and sets its value
             * on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                readerIterator.coordX = buffer.get(0);
            }
        }

        /**
         * Reads y vertex coordinate from temporal buffer using int8 data type.
         */
        private class Yint8ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads y vertex coordinate from temporal buffer and sets its value
             * on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                readerIterator.coordY = buffer.get(0);
            }
        }

        /**
         * Reads z vertex coordinate from temporal buffer using int8 data type.
         */
        private class Zint8ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads z vertex coordinate from temporal buffer and sets its value
             * on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                readerIterator.coordZ = buffer.get(0);
            }
        }

        /**
         * Reads x vertex coordinate from temporal buffer using uint8 data type.
         */
        private class Xuint8ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads x vertex coordinate from temporal buffer and sets its value
             * on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                // because java doesn't support unsigned types we use the next
                // type that can hold all desired values
                readerIterator.coordX = buffer.getShort(0);
            }
        }

        /**
         * Reads y vertex coordinate from temporal buffer using uint8 data type.
         */
        private class Yuint8ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads y vertex coordinate from temporal buffer and sets its value
             * on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                // because java doesn't support unsigned types we use the next
                // type that can hold all desired values
                readerIterator.coordY = buffer.getShort(0);
            }
        }

        /**
         * Reads z vertex coordinate from temporal buffer using uint8 data type.
         */
        private class Zuint8ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads z vertex coordinate from temporal buffer and sets its value
             * on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                // because java doesn't support unsigned types we use the next
                // type that can hold all desired values
                readerIterator.coordZ = buffer.getShort(0);
            }
        }

        /**
         * Reads x vertex coordinate from temporal buffer using int16 data type.
         */
        private class Xint16ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads x vertex coordinate from temporal buffer and sets its value
             * on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                readerIterator.coordX = buffer.getShort(0);
            }
        }

        /**
         * Reads y vertex coordinate from temporal buffer using int16 data type.
         */
        private class Yint16ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads y vertex coordinate from temporal buffer and sets its value
             * on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                readerIterator.coordY = buffer.getShort(0);
            }
        }

        /**
         * Reads z vertex coordinate from temporal buffer using int16 data type.
         */
        private class Zint16ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads z vertex coordinate from temporal buffer and sets its value
             * on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                readerIterator.coordZ = buffer.getShort(0);
            }
        }

        /**
         * Reads x vertex coordinate from temporal buffer using uint16 data
         * type.
         */
        private class Xuint16ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads x vertex coordinate from temporal buffer and sets its value
             * on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                // because java doesn't support unsigned types we use the next
                // type that can hold all desired values
                readerIterator.coordX = buffer.getInt(0);
            }
        }

        /**
         * Reads y vertex coordinate from temporal buffer using uint16 data
         * type.
         */
        private class Yuint16ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads y vertex coordinate from temporal buffer and sets its value
             * on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                // because java doesn't support unsigned types we use the next
                // type that can hold all desired values
                readerIterator.coordY = buffer.getInt(0);
            }
        }

        /**
         * Reads z vertex coordinate from temporal buffer using uint16 data
         * type.
         */
        private class Zuint16ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads z vertex coordinate from temporal buffer and sets its value
             * on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                // because java doesn't support unsigned types we use the next
                // type that can hold all desired values
                readerIterator.coordZ = buffer.getInt(0);
            }
        }

        /**
         * Reads x vertex coordinate from temporal buffer using int32 data type.
         */
        private class Xint32ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads x vertex coordinate from temporal buffer and sets its value
             * on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                readerIterator.coordX = buffer.getInt(0);
            }
        }

        /**
         * Reads y vertex coordinate from temporal buffer using int32 data type.
         */
        private class Yint32ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads y vertex coordinate from temporal buffer and sets its value
             * on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                readerIterator.coordY = buffer.getInt(0);
            }
        }

        /**
         * Reads z vertex coordinate from temporal buffer using int32 data type.
         */
        private class Zint32ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads z vertex coordinate from temporal buffer and sets its value
             * on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                readerIterator.coordZ = buffer.getInt(0);
            }
        }

        /**
         * Reads x vertex coordinate from temporal buffer using uint32 data
         * type.
         */
        private class Xuint32ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads x vertex coordinate from temporal buffer and sets its value
             * on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                // because java doesn't support unsigned types we use the next
                // type that can hold all desired values
                readerIterator.coordX = buffer.getLong(0);
            }
        }

        /**
         * Reads y vertex coordinate from temporal buffer using uint32 data
         * type.
         */
        private class Yuint32ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads y vertex coordinate from temporal buffer and sets its value
             * on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                // because java doesn't support unsigned types we use the next
                // type that can hold all desired values
                readerIterator.coordY = buffer.getLong(0);
            }
        }

        /**
         * Reads z vertex coordinate from temporal buffer using uint32 data
         * type.
         */
        private class Zuint32ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads z vertex coordinate from temporal buffer and sets its value
             * on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                // because java doesn't support unsigned types we use the next
                // type that can hold all desired values
                readerIterator.coordZ = buffer.getLong(0);
            }
        }

        /**
         * Reads x vertex coordinate from temporal buffer using float32 data
         * type.
         */
        private class Xfloat32ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads x vertex coordinate from temporal buffer and sets its value
             * on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                readerIterator.coordX = buffer.getFloat(0);
            }
        }

        /**
         * Reads y vertex coordinate from temporal buffer using float32 data
         * type.
         */
        private class Yfloat32ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads y vertex coordinate from temporal buffer and sets its value
             * on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                readerIterator.coordY = buffer.getFloat(0);
            }
        }

        /**
         * Reads z vertex coordinate from temporal buffer using float32 data
         * type.
         */
        private class Zfloat32ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads z vertex coordinate from temporal buffer and sets its value
             * on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                readerIterator.coordZ = buffer.getFloat(0);
            }
        }

        /**
         * Reads x vertex coordinate from temporal buffer using float64 data
         * type.
         */
        private class Xfloat64ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads x vertex coordinate from temporal buffer and sets its value
             * on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                final var value = buffer.getDouble(0);

                readerIterator.coordX = (float) value;
            }
        }

        /**
         * Reads y vertex coordinate from temporal buffer using float64 data
         * type.
         */
        private class Yfloat64ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads y vertex coordinate from temporal buffer and sets its value
             * on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                final var value = buffer.getDouble(0);

                readerIterator.coordY = (float) value;
            }
        }

        /**
         * Reads z vertex coordinate from temporal buffer using float64 data
         * type.
         */
        private class Zfloat64ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads z vertex coordinate from temporal buffer and sets its value
             * on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                final var value = buffer.getDouble(0);

                readerIterator.coordZ = (float) value;
            }
        }

        /**
         * Reads x vertex coordinate from temporal buffer using char data type.
         */
        private class XcharReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads x vertex coordinate from temporal buffer and sets its value
             * on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                readerIterator.coordX = buffer.get(0);
            }
        }

        /**
         * Reads y vertex coordinate from temporal buffer using char data type.
         */
        private class YcharReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads y vertex coordinate from temporal buffer and sets its value
             * on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                readerIterator.coordY = buffer.get(0);
            }
        }

        /**
         * Reads z vertex coordinate from temporal buffer using char data type.
         */
        private class ZcharReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads z vertex coordinate from temporal buffer and sets its value
             * on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                readerIterator.coordZ = buffer.get(0);
            }
        }

        /**
         * Reads x vertex coordinate from temporal buffer using uchar data type.
         */
        private class XucharReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads x vertex coordinate from temporal buffer and sets its value
             * on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                // because java doesn't support unsigned types we use the next
                // type that can hold all desired values
                readerIterator.coordX = buffer.getShort(0);
            }
        }

        /**
         * Reads y vertex coordinate from temporal buffer using uchar data type.
         */
        private class YucharReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads y vertex coordinate from temporal buffer and sets its value
             * on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                // because java doesn't support unsigned types we use the next
                // type that can hold all desired values
                readerIterator.coordY = buffer.getShort(0);
            }
        }

        /**
         * Reads z vertex coordinate from temporal buffer using uchar data type.
         */
        private class ZucharReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads z vertex coordinate from temporal buffer and sets its value
             * on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                // because java doesn't support unsigned types we use the next
                // type that can hold all desired values
                readerIterator.coordZ = buffer.getShort(0);
            }
        }

        /**
         * Reads x vertex coordinate from temporal buffer using short data type.
         */
        private class XshortReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads x vertex coordinate from temporal buffer and sets its value
             * on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                readerIterator.coordX = buffer.getShort(0);
            }
        }

        /**
         * Reads y vertex coordinate from temporal buffer using short data type.
         */
        private class YshortReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads y vertex coordinate from temporal buffer and sets its value
             * on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                readerIterator.coordY = buffer.getShort(0);
            }
        }

        /**
         * Reads z vertex coordinate from temporal buffer using short data type.
         */
        private class ZshortReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads z vertex coordinate from temporal buffer and sets its value
             * on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                readerIterator.coordZ = buffer.getShort(0);
            }
        }

        /**
         * Reads x vertex coordinate from temporal buffer using ushort data
         * type.
         */
        private class XushortReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads x vertex coordinate from temporal buffer and sets its value
             * on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                // because java doesn't support unsigned types we use the next
                // type that can hold all desired values
                readerIterator.coordX = buffer.getInt(0);
            }
        }

        /**
         * Reads y vertex coordinate from temporal buffer using ushort data
         * type.
         */
        private class YushortReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads y vertex coordinate from temporal buffer and sets its value
             * on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                // because java doesn't support unsigned types we use the next
                // type that can hold all desired values
                readerIterator.coordY = buffer.getInt(0);
            }
        }

        /**
         * Reads z vertex coordinate from temporal buffer using ushort data
         * type.
         */
        private class ZushortReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads z vertex coordinate from temporal buffer and sets its value
             * on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                // because java doesn't support unsigned types we use the next
                // type that can hold all desired values
                readerIterator.coordZ = buffer.getInt(0);
            }
        }

        /**
         * Reads x vertex coordinate from temporal buffer using int data type.
         */
        private class XintReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads x vertex coordinate from temporal buffer and sets its value
             * on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                readerIterator.coordX = buffer.getInt(0);
            }
        }

        /**
         * Reads y vertex coordinate from temporal buffer using int data type.
         */
        private class YintReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads y vertex coordinate from temporal buffer and sets its value
             * on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                readerIterator.coordY = buffer.getInt(0);
            }
        }

        /**
         * Reads z vertex coordinate from temporal buffer using int data type.
         */
        private class ZintReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads z vertex coordinate from temporal buffer and sets its value
             * on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                readerIterator.coordZ = buffer.getInt(0);
            }
        }

        /**
         * Reads x vertex coordinate from temporal buffer using uint data type.
         */
        private class XuintReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads x vertex coordinate from temporal buffer and sets its value
             * on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                // because java doesn't support unsigned types we use the next
                // type that can hold all desired values
                readerIterator.coordX = buffer.getLong(0);
            }
        }

        /**
         * Reads y vertex coordinate from temporal buffer using uint data type.
         */
        private class YuintReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads y vertex coordinate from temporal buffer and sets its value
             * on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                // because java doesn't support unsigned types we use the next
                // type that can hold all desired values
                readerIterator.coordY = buffer.getLong(0);
            }
        }

        /**
         * Reads z vertex coordinate from temporal buffer using uint data type.
         */
        private class ZuintReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads z vertex coordinate from temporal buffer and sets its value
             * on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                // because java doesn't support unsigned types we use the next
                // type that can hold all desired values
                readerIterator.coordZ = buffer.getLong(0);
            }
        }

        /**
         * Reads x vertex coordinate from temporal buffer using float data type.
         */
        private class XfloatReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads x vertex coordinate from temporal buffer and sets its value
             * on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                readerIterator.coordX = buffer.getFloat(0);
            }
        }

        /**
         * Reads y vertex coordinate from temporal buffer using float data type.
         */
        private class YfloatReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads y vertex coordinate from temporal buffer and sets its value
             * on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                readerIterator.coordY = buffer.getFloat(0);
            }
        }

        /**
         * Reads z vertex coordinate from temporal buffer using float data type.
         */
        private class ZfloatReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads z vertex coordinate from temporal buffer and sets its value
             * on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                readerIterator.coordZ = buffer.getFloat(0);
            }
        }

        /**
         * Reads x vertex coordinate from temporal buffer using double data
         * type.
         */
        private class XdoubleReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads x vertex coordinate from temporal buffer and sets its value
             * on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                final var value = buffer.getDouble(0);

                readerIterator.coordX = (float) value;
            }
        }

        /**
         * Reads y vertex coordinate from temporal buffer using double data
         * type.
         */
        private class YdoubleReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads y vertex coordinate from temporal buffer and sets its value
             * on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                final var value = buffer.getDouble(0);

                readerIterator.coordY = (float) value;
            }
        }

        /**
         * Reads z vertex coordinate from temporal buffer using double data
         * type.
         */
        private class ZdoubleReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads z vertex coordinate from temporal buffer and sets its value
             * on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                final var value = buffer.getDouble(0);

                readerIterator.coordZ = (float) value;
            }
        }

        /**
         * Reads red color component from temporal buffer using int8 data type.
         */
        private class RedInt8ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads red color component from temporal buffer and sets its value
             * on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                readerIterator.red = buffer.get(0);
            }
        }

        /**
         * Reads green color component from temporal buffer using int8 data
         * type.
         */
        private class GreenInt8ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads green color component from temporal buffer and sets its
             * value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                readerIterator.green = buffer.get(0);
            }
        }

        /**
         * Reads blue color component from temporal buffer using int8 data type.
         */
        private class BlueInt8ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads blue color component from temporal buffer and sets its
             * value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                readerIterator.blue = buffer.get(0);
            }
        }

        /**
         * Reads alpha color component from temporal buffer using int8 data
         * type.
         */
        private class AlphaInt8ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads alpha color component from temporal buffer and sets its
             * value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                readerIterator.alpha = buffer.get(0);
            }
        }

        /**
         * Reads red color component from temporal buffer using uint8 data type.
         */
        private class RedUint8ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads red color component from temporal buffer and sets its value
             * on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                // because java doesn't support unsigned types we use the next
                // type that can hold all desired values
                readerIterator.red = buffer.getShort(0);
            }
        }

        /**
         * Read green color component from temporal buffer using uint8 data
         * type.
         */
        private class GreenUint8ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads green color component from temporal buffer and sets its
             * value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                // because java doesn't support unsigned types we use the next
                // type that can hold all desired values
                readerIterator.green = buffer.getShort(0);
            }
        }

        /**
         * Reads blue color component from temporal buffer using uint8 data
         * type.
         */
        private class BlueUint8ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads blue color component from temporal buffer and sets its
             * value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                // because java doesn't support unsigned types we use the next
                // type that can hold all desired values
                readerIterator.blue = buffer.getShort(0);
            }
        }

        /**
         * Reads alpha color component from temporal buffer using uint8 data
         * type.
         */
        private class AlphaUint8ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads alpha color component from temporal buffer and sets its
             * value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                // because java doesn't support unsigned types we use the next
                // type that can hold all desired values
                readerIterator.alpha = buffer.getShort(0);
            }
        }

        /**
         * Reads red color component from temporal buffer using int16 data type.
         */
        private class RedInt16ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads red color component from temporal buffer and sets its value
             * on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                readerIterator.red = buffer.getShort(0);
            }
        }

        /**
         * Reads green color component from temporal buffer using int16 data
         * type.
         */
        private class GreenInt16ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads green color component from temporal buffer and sets its
             * value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                readerIterator.green = buffer.getShort(0);
            }
        }

        /**
         * Reads blue color component from temporal buffer using int16 data
         * type.
         */
        private class BlueInt16ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads blue color component from temporal buffer and sets its
             * value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                readerIterator.blue = buffer.getShort(0);
            }
        }

        /**
         * Reads alpha color component from temporal buffer using int16 data
         * type.
         */
        private class AlphaInt16ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads alpha color component from temporal buffer and sets its
             * value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                readerIterator.alpha = buffer.getShort(0);
            }
        }

        /**
         * Reads red color component from temporal buffer using uint16 data
         * type.
         */
        private class RedUint16ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads red color component from temporal buffer and sets its value
             * on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                // because java doesn't support unsigned types we use the next
                // type that can hold all desired values
                final var value = buffer.getInt(0);

                readerIterator.red = (short) value;
            }
        }

        /**
         * Reads green color component from temporal buffer using uint16 data
         * type.
         */
        private class GreenUint16ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads green color component from temporal buffer and sets its
             * value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                // because java doesn't support unsigned types we use the next
                // type that can hold all desired values
                final var value = buffer.getInt(0);

                readerIterator.green = (short) value;
            }
        }

        /**
         * Reads blue color component from temporal buffer using uint16 data
         * type.
         */
        private class BlueUint16ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads blue color component from temporal buffer and sets its
             * value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                // because java doesn't support unsigned types we use the next
                // type that can hold all desired values
                final var value = buffer.getInt(0);

                readerIterator.blue = (short) value;
            }
        }

        /**
         * Reads alpha color component from temporal buffer using uint16 data
         * type.
         */
        private class AlphaUint16ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads alpha color component from temporal buffer and sets its
             * value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                // because java doesn't support unsigned types we use the next
                // type that can hold all desired values
                final var value = buffer.getInt(0);

                readerIterator.alpha = (short) value;
            }
        }

        /**
         * Reads red color component from temporal buffer using int32 data type.
         */
        private class RedInt32ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads red color component from temporal buffer and sets its
             * value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                final var value = buffer.getInt(0);

                readerIterator.red = (short) value;
            }
        }

        /**
         * Reads green color component from temporal buffer using int32 data
         * type.
         */
        private class GreenInt32ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads green color component from temporal buffer and sets its
             * value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                final var value = buffer.getInt(0);

                readerIterator.green = (short) value;
            }
        }

        /**
         * Reads blue color component from temporal buffer using int32 data
         * type.
         */
        private class BlueInt32ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads blue color component from temporal buffer and sets its
             * value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                final var value = buffer.getInt(0);

                readerIterator.blue = (short) value;
            }
        }

        /**
         * Reads alpha color component from temporal buffer using int32 data
         * type.
         */
        private class AlphaInt32ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads alpha color component from temporal buffer and sets its
             * value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                final var value = buffer.getInt(0);

                readerIterator.alpha = (short) value;
            }
        }

        /**
         * Reads red color component from temporal buffer using uint32 data
         * type.
         */
        private class RedUint32ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads red color component from temporal buffer and sets its value
             * on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                // because java doesn't support unsigned types we use the next
                // type that can hold all desired values
                final var value = buffer.getLong(0);

                readerIterator.red = (short) value;
            }
        }

        /**
         * Reads green color component from temporal buffer using uint32 data
         * type.
         */
        private class GreenUint32ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads green color component from temporal buffer and sets its
             * value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                // because java doesn't support unsigned types we use the next
                // type that can hold all desired values
                final var value = buffer.getLong(0);

                readerIterator.green = (short) value;
            }
        }

        /**
         * Reads blue color component from temporal buffer using uint32 data
         * type.
         */
        private class BlueUint32ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads blue color component from temporal buffer and sets its
             * value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                // because java doesn't support unsigned types we use the next
                // type that can hold all desired values
                final var value = buffer.getLong(0);

                readerIterator.blue = (short) value;
            }
        }

        /**
         * Reads alpha color component from temporal buffer using uint32 data
         * type.
         */
        private class AlphaUint32ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads alpha color component from temporal buffer and sets its
             * value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                // because java doesn't support unsigned types we use the next
                // type that can hold all desired values
                final var value = buffer.getLong(0);

                readerIterator.alpha = (short) value;
            }
        }

        /**
         * Reads red color component from temporal buffer using float32 data
         * type.
         */
        private class RedFloat32ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads red color component from temporal buffer and sets its value
             * on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                final var value = buffer.getFloat(0);

                readerIterator.red = (short) value;
            }
        }

        /**
         * Reads green color component from temporal buffer using float32 data
         * type.
         */
        private class GreenFloat32ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads green color component from temporal buffer and sets its
             * value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                final var value = buffer.getFloat(0);

                readerIterator.green = (short) value;
            }
        }

        /**
         * Reads blue color component from temporal buffer using float32 data
         * type.
         */
        private class BlueFloat32ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads blue color component from temporal buffer and sets its
             * value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                final var value = buffer.getFloat(0);

                readerIterator.blue = (short) value;
            }
        }

        /**
         * Reads alpha color component from temporal buffer using float32 data
         * type.
         */
        private class AlphaFloat32ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads alpha color component from temporal buffer and sets its
             * value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                final var value = buffer.getFloat(0);

                readerIterator.alpha = (short) value;
            }
        }

        /**
         * Reads red color component from temporal buffer using float64 data
         * type.
         */
        private class RedFloat64ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads red color component from temporal buffer and sets its
             * value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                final var value = buffer.getDouble(0);

                readerIterator.red = (short) value;
            }
        }

        /**
         * Reads green color component from temporal buffer using float64 data
         * type.
         */
        private class GreenFloat64ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads green color component from temporal buffer and sets its
             * value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                final var value = buffer.getDouble(0);

                readerIterator.green = (short) value;
            }
        }

        /**
         * Reads blue color component from temporal buffer using float64 data
         * type.
         */
        private class BlueFloat64ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads blue color component from temporal buffer and sets its
             * value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                final var value = buffer.getDouble(0);

                readerIterator.blue = (short) value;
            }
        }

        /**
         * Reads alpha color component from temporal buffer using float64 data
         * type.
         */
        private class AlphaFloat64ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads alpha color component from temporal buffer and sets its
             * value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                final var value = buffer.getDouble(0);

                readerIterator.alpha = (short) value;
            }
        }

        /**
         * Reads red color component from temporal buffer using char data type.
         */
        private class RedCharReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads red color component from temporal buffer and sets its value
             * on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                readerIterator.red = buffer.get(0);
            }
        }

        /**
         * Reads green color component from temporal buffer using char data
         * type.
         */
        private class GreenCharReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads green color component from temporal buffer and sets its
             * value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                readerIterator.green = buffer.get(0);
            }
        }

        /**
         * Reads blue color component from temporal buffer using char data type.
         */
        private class BlueCharReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads blue color component from temporal buffer and sets its
             * value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                readerIterator.blue = buffer.get(0);
            }
        }

        /**
         * Reads alpha color component from temporal buffer using char data
         * type.
         */
        private class AlphaCharReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads alpha color component from temporal buffer and sets its
             * value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                readerIterator.alpha = buffer.get(0);
            }
        }

        /**
         * Reads red color component from temporal buffer using uchar data type.
         */
        private class RedUcharReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads red color component from temporal buffer and sets its value
             * on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                // because java doesn't support unsigned types we use the next
                // type that can hold all desired values
                readerIterator.red = buffer.getShort(0);
            }
        }

        /**
         * Reads green color component from temporal buffer using uchar data
         * type.
         */
        private class GreenUcharReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads green color component from temporal buffer and sets its
             * value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                // because java doesn't support unsigned types we use the next
                // type that can hold all desired values
                readerIterator.green = buffer.getShort(0);
            }
        }

        /**
         * Reads blue color component from temporal buffer using uchar data
         * type.
         */
        private class BlueUcharReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads blue color component from temporal buffer and sets its
             * value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                // because java doesn't support unsigned types we use the next
                // type that can hold all desired values
                readerIterator.blue = buffer.getShort(0);
            }
        }

        /**
         * Reads alpha color component from temporal buffer using uchar data
         * type.
         */
        private class AlphaUcharReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads alpha color component from temporal buffer and sets its
             * value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                // because java doesn't support unsigned types we use the next
                // type that can hold all desired values
                readerIterator.alpha = buffer.getShort(0);
            }
        }

        /**
         * Reads red color component from temporal buffer using short data type.
         */
        private class RedShortReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads red color component from temporal buffer and sets its value
             * on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                readerIterator.red = buffer.getShort(0);
            }
        }

        /**
         * Reads green color component from temporal buffer using short data
         * type.
         */
        private class GreenShortReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads green color component from temporal buffer and sets its
             * value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                readerIterator.green = buffer.getShort(0);
            }
        }

        /**
         * Reads blue color component from temporal buffer using short data
         * type.
         */
        private class BlueShortReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads blue color component from temporal buffer and sets its
             * value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                readerIterator.blue = buffer.getShort(0);
            }
        }

        /**
         * Reads alpha color component from temporal buffer using short data
         * type.
         */
        private class AlphaShortReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads alpha color component from temporal buffer and sets its
             * value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                readerIterator.alpha = buffer.getShort(0);
            }
        }

        /**
         * Reads red color component from temporal buffer using ushort data
         * type.
         */
        private class RedUshortReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads red color component from temporal buffer and sets its value
             * on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                // because java doesn't support unsigned types we use the next
                // type that can hold all desired values
                final var value = buffer.getInt(0);

                readerIterator.red = (short) value;
            }
        }

        /**
         * Reads green color component from temporal buffer using ushort data
         * type.
         */
        private class GreenUshortReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads green color component from temporal buffer and sets its
             * value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                // because java doesn't support unsigned types we use the next
                // type that can hold all desired values
                final var value = buffer.getInt(0);

                readerIterator.green = (short) value;
            }
        }

        /**
         * Reads blue color component from temporal buffer using ushort data
         * type.
         */
        private class BlueUshortReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads blue color component from temporal buffer and sets its
             * value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                // because java doesn't support unsigned types we use the next
                // type that can hold all desired values
                final var value = buffer.getInt(0);

                readerIterator.blue = (short) value;
            }
        }

        /**
         * Reads alpha color component from temporal buffer using ushort data
         * type.
         */
        private class AlphaUshortReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads alpha color component from temporal buffer and sets its
             * value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                // because java doesn't support unsigned types we use the next
                // type that can hold all desired values
                final var value = buffer.getInt(0);

                readerIterator.alpha = (short) value;
            }
        }

        /**
         * Reads red color component from temporal buffer using int data type.
         */
        private class RedIntReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads red color component from temporal buffer and sets its value
             * on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                final var value = buffer.getInt(0);

                readerIterator.red = (short) value;
            }
        }

        /**
         * Reads green color component from temporal buffer using int data type.
         */
        private class GreenIntReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads green color component from temporal buffer and sets its
             * value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                final var value = buffer.getInt(0);

                readerIterator.green = (short) value;
            }
        }

        /**
         * Reads blue color component from temporal buffer using int data type.
         */
        private class BlueIntReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads blue color component from temporal buffer and sets its
             * value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                final var value = buffer.getInt(0);

                readerIterator.blue = (short) value;
            }
        }

        /**
         * Reads alpha color component from temporal buffer using int data type.
         */
        private class AlphaIntReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads alpha color component from temporal buffer and sets its
             * value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                final var value = buffer.getInt(0);

                readerIterator.alpha = (short) value;
            }
        }

        /**
         * Reads red color component from temporal buffer using uint data type.
         */
        private class RedUintReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads red color component from temporal buffer and sets its value
             * on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                // because java doesn't support unsigned types we use the next
                // type that can hold all desired values
                final var value = buffer.getLong(0);

                readerIterator.red = (short) value;
            }
        }

        /**
         * Reads green color component from temporal buffer using uint data
         * type.
         */
        private class GreenUintReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads green color component from temporal buffer and sets its
             * value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                // because java doesn't support unsigned types we use the next
                // type that can hold all desired values
                final var value = buffer.getLong(0);

                readerIterator.green = (short) value;
            }
        }

        /**
         * Reads blue color component from temporal buffer using uint data type.
         */
        private class BlueUintReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads blue color component from temporal buffer and sets its
             * value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                // because java doesn't support unsigned types we use the next
                // type that can hold all desired values
                final var value = buffer.getLong(0);

                readerIterator.blue = (short) value;
            }
        }

        /**
         * Reads alpha color component from temporal buffer using uint data
         * type.
         */
        private class AlphaUintReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads alpha color component from temporal buffer and sets its
             * value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                // because java doesn't support unsigned types we use the next
                // type that can hold all desired values
                final var value = buffer.getLong(0);

                readerIterator.alpha = (short) value;
            }
        }

        /**
         * Reads red color component from temporal buffer using float data type.
         */
        private class RedFloatReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads red color component from temporal buffer and sets its value
             * on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                final var value = buffer.getFloat(0);

                readerIterator.red = (short) value;
            }
        }

        /**
         * Reads green color component from temporal buffer using float data
         * type.
         */
        private class GreenFloatReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads green color component from temporal buffer and sets its
             * value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                final var value = buffer.getFloat(0);

                readerIterator.green = (short) value;
            }
        }

        /**
         * Reads blue color component from temporal buffer using float data
         * type.
         */
        private class BlueFloatReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads blue color component from temporal buffer and sets its
             * value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                final var value = buffer.getFloat(0);

                readerIterator.blue = (short) value;
            }
        }

        /**
         * Reads alpha color component from temporal buffer using float data
         * type.
         */
        private class AlphaFloatReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads alpha color component from temporal buffer and sets its
             * value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                final var value = buffer.getFloat(0);

                readerIterator.alpha = (short) value;
            }
        }

        /**
         * Reads red color component from temporal buffer using double data
         * type.
         */
        private class RedDoubleReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads red color component from temporal buffer and sets its value
             * on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                final var value = buffer.getDouble(0);

                readerIterator.red = (short) value;
            }
        }

        /**
         * Reads green color component from temporal buffer using double data
         * type.
         */
        private class GreenDoubleReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads green color component from temporal buffer and sets its
             * value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                final var value = buffer.getDouble(0);

                readerIterator.green = (short) value;
            }
        }

        /**
         * Reads blue color component from temporal buffer using double data
         * type.
         */
        private class BlueDoubleReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads blue color component from temporal buffer and sets its
             * value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                final var value = buffer.getDouble(0);

                readerIterator.blue = (short) value;
            }
        }

        /**
         * Reads alpha color component from temporal buffer using double data
         * type.
         */
        private class AlphaDoubleReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads alpha color component from temporal buffer and sets its
             * value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                final var value = buffer.getDouble(0);

                readerIterator.alpha = (short) value;
            }
        }

        /**
         * Reads a vertex normal x coordinate component from temporal buffer
         * using int8 type.
         */
        private class NXint8ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads a vertex normal x coordinate from temporal buffer and sets
             * its value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                readerIterator.nX = buffer.get(0);
            }
        }

        /**
         * Reads a vertex normal y coordinate component from temporal buffer
         * using int8 type.
         */
        private class NYint8ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads a vertex normal y coordinate from temporal buffer and sets
             * its value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                readerIterator.nY = buffer.get(0);
            }
        }

        /**
         * Reads a vertex normal z coordinate component from temporal buffer
         * using int8 type.
         */
        private class NZint8ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads a vertex normal z coordinate from temporal buffer and sets
             * its value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                readerIterator.nZ = buffer.get(0);
            }
        }

        /**
         * Reads a vertex normal x coordinate component from temporal buffer
         * using uint8 type.
         */
        private class NXuint8ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads a vertex normal x coordinate from temporal buffer and sets
             * its value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                // because java doesn't support unsigned types we use the next
                // type that can hold all desired values
                readerIterator.nX = buffer.getShort(0);
            }
        }

        /**
         * Reads a vertex normal y coordinate component from temporal buffer
         * using uint8 type.
         */
        private class NYuint8ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads a vertex normal y coordinate from temporal buffer and sets
             * its value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                // because java doesn't support unsigned types we use the next
                // type that can hold all desired values
                readerIterator.nY = buffer.getShort(0);
            }
        }

        /**
         * Reads a vertex normal z coordinate component from temporal buffer
         * using uint8 type.
         */
        private class NZuint8ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads a vertex normal z coordinate from temporal buffer and sets
             * its value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                // because java doesn't support unsigned types we use the next
                // type that can hold all desired values
                readerIterator.nZ = buffer.getShort(0);
            }
        }

        /**
         * Reads a vertex normal x coordinate component from temporal buffer
         * using int16 type.
         */
        private class NXint16ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads a vertex normal x coordinate from temporal buffer and sets
             * its value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                readerIterator.nX = buffer.getShort(0);
            }
        }

        /**
         * Reads a vertex normal y coordinate component from temporal buffer
         * using int16 type.
         */
        private class NYint16ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads a vertex normal y coordinate from temporal buffer and sets
             * its value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                readerIterator.nY = buffer.getShort(0);
            }
        }

        /**
         * Reads a vertex normal z coordinate component from temporal buffer
         * using int16 type.
         */
        private class NZint16ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads a vertex normal z coordinate from temporal buffer and sets
             * its value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                readerIterator.nZ = buffer.getShort(0);
            }
        }

        /**
         * Reads a vertex normal x coordinate component from temporal buffer
         * using uint16 type.
         */
        private class NXuint16ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads a vertex normal x coordinate from temporal buffer and sets
             * its value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                // because java doesn't support unsigned types we use the next
                // type that can hold all desired values
                readerIterator.nX = buffer.getInt(0);
            }
        }

        /**
         * Reads a vertex normal y coordinate component from temporal buffer
         * using uint16 type.
         */
        private class NYuint16ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads a vertex normal y coordinate from temporal buffer and sets
             * its value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                // because java doesn't support unsigned types we use the next
                // type that can hold all desired values
                readerIterator.nY = buffer.getInt(0);
            }
        }

        /**
         * Reads a vertex normal z coordinate component from temporal buffer
         * using uint16 type.
         */
        private class NZuint16ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads a vertex normal z coordinate from temporal buffer and sets
             * its value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                // because java doesn't support unsigned types we use the next
                // type that can hold all desired values
                readerIterator.nZ = buffer.getInt(0);
            }
        }

        /**
         * Reads a vertex normal x coordinate component from temporal buffer
         * using int32 type.
         */
        private class NXint32ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads a vertex normal x coordinate from temporal buffer and sets
             * its value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                readerIterator.nX = buffer.getInt(0);
            }
        }

        /**
         * Reads a vertex normal y coordinate component from temporal buffer
         * using int32 type.
         */
        private class NYint32ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads a vertex normal y coordinate from temporal buffer and sets
             * its value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                readerIterator.nY = buffer.getInt(0);
            }
        }

        /**
         * Reads a vertex normal z coordinate component from temporal buffer
         * using int32 type.
         */
        private class NZint32ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads a vertex normal z coordinate from temporal buffer and sets
             * its value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                readerIterator.nZ = buffer.getInt(0);
            }
        }

        /**
         * Reads a vertex normal x coordinate component from temporal buffer
         * using int32 type.
         */
        private class NXuint32ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads a vertex normal x coordinate from temporal buffer and sets
             * its value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                // because java doesn't support unsigned types we use the next
                // type that can hold all desired values
                readerIterator.nX = buffer.getLong(0);
            }
        }

        /**
         * Reads a vertex normal y coordinate component from temporal buffer
         * using uint32 type.
         */
        private class NYuint32ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads a vertex normal y coordinate from temporal buffer and sets
             * its value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                // because java doesn't support unsigned types we use the next
                // type that can hold all desired values
                readerIterator.nY = buffer.getLong(0);
            }
        }

        /**
         * Reads a vertex normal z coordinate component from temporal buffer
         * using uint32 type.
         */
        private class NZuint32ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads a vertex normal z coordinate from temporal buffer and sets
             * its value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                // because java doesn't support unsigned types we use the next
                // type that can hold all desired values
                readerIterator.nZ = buffer.getLong(0);
            }
        }

        /**
         * Reads a vertex normal x coordinate component from temporal buffer
         * using float32 type.
         */
        private class NXfloat32ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads a vertex normal x coordinate from temporal buffer and sets
             * its value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                readerIterator.nX = buffer.getFloat(0);
            }
        }

        /**
         * Reads a vertex normal y coordinate component from temporal buffer
         * using float32 type.
         */
        private class NYfloat32ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads a vertex normal y coordinate from temporal buffer and sets
             * its value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                readerIterator.nY = buffer.getFloat(0);
            }
        }

        /**
         * Reads a vertex normal z coordinate component from temporal buffer
         * using float32 type.
         */
        private class NZfloat32ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads a vertex normal z coordinate from temporal buffer and sets
             * its value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                readerIterator.nZ = buffer.getFloat(0);
            }
        }

        /**
         * Reads a vertex normal x coordinate component from temporal buffer
         * using float64 type.
         */
        private class NXfloat64ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads a vertex normal x coordinate from temporal buffer and sets
             * its value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                final var value = buffer.getDouble(0);

                readerIterator.nX = (float) value;
            }
        }

        /**
         * Reads a vertex normal y coordinate component from temporal buffer
         * using float64 type.
         */
        private class NYfloat64ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads a vertex normal y coordinate from temporal buffer and sets
             * its value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                final var value = buffer.getDouble(0);

                readerIterator.nY = (float) value;
            }
        }

        /**
         * Reads a vertex normal z coordinate component from temporal buffer
         * using float64 type.
         */
        private class NZfloat64ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads a vertex normal z coordinate from temporal buffer and sets
             * its value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                final var value = buffer.getDouble(0);

                readerIterator.nZ = (float) value;
            }
        }

        /**
         * Reads a vertex normal x coordinate component from temporal buffer
         * using char type.
         */
        private class NXcharReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads a vertex normal x coordinate from temporal buffer and sets
             * its value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                readerIterator.nX = buffer.get(0);
            }
        }

        /**
         * Reads a vertex normal y coordinate component from temporal buffer
         * using char type.
         */
        private class NYcharReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads a vertex normal y coordinate from temporal buffer and sets
             * its value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                readerIterator.nY = buffer.get(0);
            }
        }

        /**
         * Reads a vertex normal z coordinate component from temporal buffer
         * using char type.
         */
        private class NZcharReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads a vertex normal z coordinate from temporal buffer and sets
             * its value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                readerIterator.nZ = buffer.get(0);
            }
        }

        /**
         * Reads a vertex normal x coordinate component from temporal buffer
         * using uchar type.
         */
        private class NXucharReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads a vertex normal x coordinate from temporal buffer and sets
             * its value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                // because java doesn't support unsigned types we use the next
                // type that can hold all desired values
                readerIterator.nX = buffer.getShort(0);
            }
        }

        /**
         * Reads a vertex normal y coordinate component from temporal buffer
         * using uchar type.
         */
        private class NYucharReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads a vertex normal y coordinate from temporal buffer and sets
             * its value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                // because java doesn't support unsigned types we use the next
                // type that can hold all desired values
                readerIterator.nY = buffer.getShort(0);
            }
        }

        /**
         * Reads a vertex normal z coordinate component from temporal buffer
         * using uchar type.
         */
        private class NZucharReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads a vertex normal z coordinate from temporal buffer and sets
             * its value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                // because java doesn't support unsigned types we use the next
                // type that can hold all desired values
                readerIterator.nZ = buffer.getShort(0);
            }
        }

        /**
         * Reads a vertex normal x coordinate component from temporal buffer
         * using short type.
         */
        private class NXshortReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads a vertex normal x coordinate from temporal buffer and sets
             * its value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                readerIterator.nX = buffer.getShort(0);
            }
        }

        /**
         * Reads a vertex normal y coordinate component from temporal buffer
         * using short type.
         */
        private class NYshortReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads a vertex normal y coordinate from temporal buffer and sets
             * its value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                readerIterator.nY = buffer.getShort(0);
            }
        }

        /**
         * Reads a vertex normal z coordinate component from temporal buffer
         * using short type.
         */
        private class NZshortReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads a vertex normal z coordinate from temporal buffer and sets
             * its value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                readerIterator.nZ = buffer.getShort(0);
            }
        }

        /**
         * Reads a vertex normal x coordinate component from temporal buffer
         * using ushort type.
         */
        private class NXushortReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads a vertex normal x coordinate from temporal buffer and sets
             * its value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                // because java doesn't support unsigned types we use the next
                // type that can hold all desired values
                readerIterator.nX = buffer.getInt(0);
            }
        }

        /**
         * Reads a vertex normal y coordinate component from temporal buffer
         * using ushort type.
         */
        private class NYushortReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads a vertex normal y coordinate from temporal buffer and sets
             * its value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                // because java doesn't support unsigned types we use the next
                // type that can hold all desired values
                readerIterator.nY = buffer.getInt(0);
            }
        }

        /**
         * Reads a vertex normal z coordinate component from temporal buffer
         * using ushort type.
         */
        private class NZushortReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads a vertex normal z coordinate from temporal buffer and sets
             * its value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                // because java doesn't support unsigned types we use the next
                // type that can hold all desired values
                readerIterator.nZ = buffer.getInt(0);
            }
        }

        /**
         * Reads a vertex normal x coordinate component from temporal buffer
         * using int type.
         */
        private class NXintReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads a vertex normal x coordinate from temporal buffer and sets
             * its value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                readerIterator.nX = buffer.getInt(0);
            }
        }

        /**
         * Reads a vertex normal y coordinate component from temporal buffer
         * using int type.
         */
        private class NYintReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads a vertex normal y coordinate from temporal buffer and sets
             * its value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                readerIterator.nY = buffer.getInt(0);
            }
        }

        /**
         * Reads a vertex normal z coordinate component from temporal buffer
         * using int type.
         */
        private class NZintReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads a vertex normal z coordinate from temporal buffer and sets
             * its value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                readerIterator.nZ = buffer.getInt(0);
            }
        }

        /**
         * Reads a vertex normal x coordinate component from temporal buffer
         * using uint type.
         */
        private class NXuintReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads a vertex normal x coordinate from temporal buffer and sets
             * its value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                // because java doesn't support unsigned types we use the next
                // type that can hold all desired values
                readerIterator.nX = buffer.getLong(0);
            }
        }

        /**
         * Reads a vertex normal y coordinate component from temporal buffer
         * using uint type.
         */
        private class NYuintReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads a vertex normal y coordinate from temporal buffer and sets
             * its value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                // because java doesn't support unsigned types we use the next
                // type that can hold all desired values
                readerIterator.nY = buffer.getLong(0);
            }
        }

        /**
         * Reads a vertex normal z coordinate component from temporal buffer
         * using uint type.
         */
        private class NZuintReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads a vertex normal z coordinate from temporal buffer and sets
             * its value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                // because java doesn't support unsigned types we use the next
                // type that can hold all desired values
                readerIterator.nZ = buffer.getLong(0);
            }
        }

        /**
         * Reads a vertex normal x coordinate component form temporal buffer
         * using float type.
         */
        private class NXfloatReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads a vertex normal x coordinate from temporal buffer and sets
             * its value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                readerIterator.nX = buffer.getFloat(0);
            }
        }

        /**
         * Reads a vertex normal y coordinate component from temporal buffer
         * using float type.
         */
        private class NYfloatReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads a vertex normal y coordinate from temporal buffer and sets
             * its value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                readerIterator.nY = buffer.getFloat(0);
            }
        }

        /**
         * Reads a vertex normal z coordinate component from temporal buffer
         * using float type.
         */
        private class NZfloatReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads a vertex normal z coordinate from temporal buffer and sets
             * its value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                readerIterator.nZ = buffer.getFloat(0);
            }
        }

        /**
         * Reads a vertex normal x coordinate component from temporal buffer
         * using double type.
         */
        private class NXdoubleReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads a vertex normal x coordinate from temporal buffer and sets
             * its value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                final var value = buffer.getDouble(0);

                readerIterator.nX = (float) value;
            }
        }

        /**
         * Reads a vertex normal y coordinate component from temporal buffer
         * using double type.
         */
        private class NYdoubleReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads a vertex normal y coordinate from temporal buffer and sets
             * its value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                final var value = buffer.getDouble(0);

                readerIterator.nY = (float) value;
            }
        }

        /**
         * Reads a vertex normal z coordinate component from temporal buffer
         * using double type.
         */
        private class NZdoubleReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads a vertex normal z coordinate from temporal buffer and sets
             * its value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                final var value = buffer.getDouble(0);

                readerIterator.nZ = (float) value;
            }
        }

        /**
         * Reads the index of a face/polygon vertex from temporal buffer using
         * int8 type.
         */
        private class FaceInt8ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads the index of a face/polygon vertex from temporal buffer and
             * sets its value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                readerIterator.index = buffer.get(0);
            }
        }

        /**
         * Reads the index of a face/polygon vertex from temporal buffer using
         * uint8 type.
         */
        private class FaceUint8ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads the index of a face/polygon vertex from temporal buffer and
             * sets its value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                // because java doesn't support unsigned types we use the next
                // type that can hold all desired values
                readerIterator.index = buffer.getShort(0);
            }
        }

        /**
         * Reads the index of a face/polygon vertex from temporal buffer using
         * int16 type.
         */
        private class FaceInt16ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads the index of a face/polygon vertex from temporal buffer and
             * sets its value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                readerIterator.index = buffer.getShort(0);
            }
        }

        /**
         * Reads the index of a face/polygon vertex from temporal buffer using
         * uint16 type.
         */
        private class FaceUint16ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads the index of a face/polygon vertex from temporal buffer and
             * sets its value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                // because java doesn't support unsigned types we use the next
                // type that can hold all desired values
                readerIterator.index = buffer.getInt(0);
            }
        }

        /**
         * Reads the index of a face/polygon vertex from temporal buffer using
         * int32 type.
         */
        private class FaceInt32ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads the index of a face/polygon vertex from temporal buffer and
             * sets its value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                readerIterator.index = buffer.getInt(0);
            }
        }

        /**
         * Reads the index of a face/polygon vertex from temporal buffer using
         * uint32 type.
         */
        private class FaceUint32ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads the index of a face/polygon vertex from temporal buffer and
             * sets its value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                // because java doesn't support unsigned types we use the next
                // type that can hold all desired values
                readerIterator.index = buffer.getLong(0);
            }
        }

        /**
         * Reads the index of a face/polygon vertex from temporal buffer using
         * float32 type.
         */
        private class FaceFloat32ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads the index of a face/polygon vertex from temporal buffer and
             * sets its value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                final var value = buffer.getFloat(0);

                readerIterator.index = (long) value;
            }
        }

        /**
         * Reads the index of a face/polygon vertex from temporal buffer using
         * float64 type.
         */
        private class FaceFloat64ReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads the index of a face/polygon vertex from temporal buffer and
             * sets its value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                final var value = buffer.getDouble(0);

                readerIterator.index = (long) value;
            }
        }

        /**
         * Reads the index of a face/polygon vertex from temporal buffer using
         * char type.
         */
        private class FaceCharReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads the index of a face/polygon vertex from temporal buffer and
             * sets its value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                readerIterator.index = buffer.get(0);
            }
        }

        /**
         * Reads the index of a face/polygon vertex from temporal buffer using
         * uchar type.
         */
        private class FaceUcharReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads the index of a face/polygon vertex from temporal buffer and
             * sets its value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                // because java doesn't support unsigned types we use the next
                // type that can hold all desired values
                readerIterator.index = buffer.getShort(0);
            }
        }

        /**
         * Reads the index of a face/polygon vertex from temporal buffer using
         * short type.
         */
        private class FaceShortReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads the index of a face/polygon vertex from temporal buffer and
             * sets its value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                readerIterator.index = buffer.getShort(0);
            }
        }

        /**
         * Reads the index of a face/polygon vertex from temporal buffer using
         * ushort type.
         */
        private class FaceUshortReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads the index of a face/polygon vertex from temporal buffer and
             * sets its value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                // because java doesn't support unsigned types we use the next
                // type that can hold all desired values
                readerIterator.index = buffer.getInt(0);
            }
        }

        /**
         * Reads the index of a face/polygon vertex from temporal buffer using
         * int type.
         */
        private class FaceIntReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads the index of a face/polygon vertex from temporal buffer and
             * sets its value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                readerIterator.index = buffer.getInt(0);
            }
        }

        /**
         * Reads the index of a face/polygon vertex from temporal buffer using
         * uint type.
         */
        private class FaceUintReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads the index of a face/polygon vertex from temporal buffer and
             * sets its value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                // because java doesn't support unsigned types we use the next
                // type that can hold all desired values
                readerIterator.index = buffer.getLong(0);
            }
        }

        /**
         * Reads the index of a face/polygon vertex from temporal buffer using
         * float type.
         */
        private class FaceFloatReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads the index of a face/polygon vertex from temporal buffer and
             * sets its value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                final var value = buffer.getFloat(0);

                readerIterator.index = (long) value;
            }
        }

        /**
         * Reads the index of a face/polygon vertex from temporal buffer using
         * double type.
         */
        private class FaceDoubleReadValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads the index of a face/polygon vertex from temporal buffer and
             * sets its value on current loader iterator.
             *
             * @param buffer Temporal buffer.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                final var value = buffer.getDouble(0);

                readerIterator.index = (long) value;
            }
        }

        /**
         * Reads an int8 from the file stream of data assuming that file is in
         * ascii text format.
         */
        private class AsciiInt8ReadValueFromStreamListener implements PLYReadValueFromStreamListener {

            /**
             * Reads next word of text within file at current position and
             * attempts to parse it into an int8 value.
             *
             * @param buffer Buffer where data will be stored.
             * @throws IOException if an I/O error occurs or data cannot be
             *                     parsed into an int8.
             */
            @Override
            public void readFromStream(final ByteBuffer buffer) throws IOException {
                String str;

                // read word
                do {
                    str = readWordOrEmpty();
                    // loop to avoid empty strings
                } while (str.isEmpty() && !fileAccess.isEndOfStream());

                // retrieve word value
                try {
                    final var value = Byte.parseByte(str);

                    // save to buffer
                    buffer.put(0, value);
                } catch (final NumberFormatException e) {
                    throw new CorruptValueException(e);
                }
            }
        }

        /**
         * Reads a uint8 from the file stream of data assuming that file is in
         * ascii text format.
         */
        private class AsciiUint8ReadValueFromStreamListener implements PLYReadValueFromStreamListener {

            /**
             * Reads next word of text within file at current position and
             * attempts to parse it into an uint8 value.
             *
             * @param buffer Buffer where data will be stored.
             * @throws IOException if an I/O error occurs or data cannot be
             *                     parsed into an uint8.
             */
            @Override
            public void readFromStream(final ByteBuffer buffer) throws IOException {
                String str;

                // read word
                do {
                    str = readWordOrEmpty();
                    // loop to avoid empty strings
                } while (str.isEmpty() && !fileAccess.isEndOfStream());

                // Because Java doesn't support unsigned types we use the next type
                // capable of holding all values
                try {
                    final var value = Short.parseShort(str);

                    // save to buffer
                    buffer.putShort(0, value);
                } catch (final NumberFormatException e) {
                    throw new CorruptValueException(e);
                }
            }
        }

        /**
         * Reads an int16 from the file stream of data assuming that file is in
         * ascii text format.
         */
        private class AsciiInt16ReadValueFromStreamListener implements PLYReadValueFromStreamListener {

            /**
             * Reads next word of text within file at current position and
             * attempts to parse it into an int16 value.
             *
             * @param buffer Buffer where data will be stored.
             * @throws IOException if an I/O error occurs or data cannot be
             *                     parsed into an int16.
             */
            @Override
            public void readFromStream(final ByteBuffer buffer) throws IOException {
                String str;

                // read word
                do {
                    str = readWordOrEmpty();
                    // loop to avoid empty strings
                } while (str.isEmpty() && !fileAccess.isEndOfStream());

                // retrieve word value
                try {
                    final var value = Short.parseShort(str);

                    // save to buffer
                    buffer.putShort(0, value);
                } catch (final NumberFormatException e) {
                    throw new CorruptValueException(e);
                }
            }
        }

        /**
         * Reads a uint16 from the file stream of data assuming that file is in
         * ascii text format.
         */
        private class AsciiUint16ReadValueFromStreamListener implements PLYReadValueFromStreamListener {

            /**
             * Reads next word of text within file at current position and
             * attempts to parse it into an uint16 value.
             *
             * @param buffer Buffer where data will be stored.
             * @throws IOException if an I/O error occurs or data cannot be
             *                     parsed into an uint16.
             */
            @Override
            public void readFromStream(final ByteBuffer buffer) throws IOException {
                String str;

                // read word
                do {
                    str = readWordOrEmpty();
                    // loop to avoid empty strings
                } while (str.isEmpty() && !fileAccess.isEndOfStream());

                // Because Java doesn't support unsigned types we use the next type
                // capable of holding all values
                try {
                    final var value = Integer.parseInt(str);

                    // save to buffer
                    buffer.putInt(0, value);
                } catch (final NumberFormatException e) {
                    throw new CorruptValueException(e);
                }
            }
        }

        /**
         * Reads an int32 from the file stream of data assuming that file is in
         * ascii text format.
         */
        private class AsciiInt32ReadValueFromStreamListener implements PLYReadValueFromStreamListener {

            /**
             * Reads next word of text within file at current position and
             * attempts to parse it into an int32 value.
             *
             * @param buffer Buffer where data will be stored.
             * @throws IOException if an I/O error occurs or data cannot be
             *                     parsed into an int32.
             */
            @Override
            public void readFromStream(final ByteBuffer buffer) throws IOException {
                String str;

                // read word
                do {
                    str = readWordOrEmpty();
                    // loop to avoid empty strings
                } while (str.isEmpty() && !fileAccess.isEndOfStream());

                // retrieve word value
                try {
                    final var value = Integer.parseInt(str);

                    // save to buffer
                    buffer.putInt(0, value);
                } catch (final NumberFormatException e) {
                    throw new CorruptValueException(e);
                }
            }
        }

        /**
         * Reads a uint32 from the file stream of data assuming that file is in
         * ascii text format.
         */
        private class AsciiUint32ReadValueFromStreamListener implements PLYReadValueFromStreamListener {

            /**
             * Reads next word of text within file at current position and
             * attempts to parse it into an uint32 value.
             *
             * @param buffer Buffer where data will be stored.
             * @throws IOException if an I/O error occurs or data cannot be
             *                     parsed into an uint32.
             */
            @Override
            public void readFromStream(final ByteBuffer buffer) throws IOException {
                String str;

                // read word
                do {
                    str = readWordOrEmpty();
                    // loop to avoid empty strings
                } while (str.isEmpty() && !fileAccess.isEndOfStream());

                // Because Java doesn't support unsigned types we use the next type
                // capable of holding all values
                try {
                    final var value = Long.parseLong(str);

                    // save to buffer
                    buffer.putLong(0, value);
                } catch (final NumberFormatException e) {
                    throw new CorruptValueException(e);
                }
            }
        }

        /**
         * Reads a float32 from the file stream of data assuming that file is in
         * ascii text format.
         */
        private class AsciiFloat32ReadValueFromStreamListener implements PLYReadValueFromStreamListener {

            /**
             * Reads next word of text within file at current position and
             * attempts to parse it into a float32 value.
             *
             * @param buffer Buffer where data will be stored.
             * @throws IOException if an I/O error occurs or data cannot be
             *                     parsed into an float32.
             */
            @Override
            public void readFromStream(final ByteBuffer buffer) throws IOException {
                String str;

                // read word
                do {
                    str = readWordOrEmpty();
                    // loop to avoid empty strings
                } while (str.isEmpty() && !fileAccess.isEndOfStream());

                // retrieve word value
                try {
                    final var value = Float.parseFloat(str);

                    // save to buffer
                    buffer.putFloat(0, value);
                } catch (final NumberFormatException e) {
                    throw new CorruptValueException(e);
                }
            }
        }

        /**
         * Reads a float64 from the file stream of data assuming that file is in
         * ascii text format.
         */
        private class AsciiFloat64ReadValueFromStreamListener implements PLYReadValueFromStreamListener {

            /**
             * Reads next word of text within file at current position and
             * attempts to parse it into a float64 value.
             *
             * @param buffer Buffer where data will be stored.
             * @throws IOException if an I/O error occurs or data cannot be
             *                     parsed into an float64.
             */
            @Override
            public void readFromStream(final ByteBuffer buffer) throws IOException {
                String str;

                // read word
                do {
                    str = readWordOrEmpty();
                    // loop to avoid empty strings
                } while (str.isEmpty() && !fileAccess.isEndOfStream());

                // retrieve word value
                try {
                    final var value = Double.parseDouble(str);

                    // save to buffer
                    buffer.putDouble(0, value);
                } catch (final NumberFormatException e) {
                    throw new CorruptValueException(e);
                }
            }
        }

        /**
         * Reads a char from the file stream of data assuming that file is in
         * ascii text format.
         */
        private class AsciiCharReadValueFromStreamListener implements PLYReadValueFromStreamListener {

            /**
             * Reads next word of text within file at current position and
             * attempts to parse it into a char value.
             *
             * @param buffer Buffer where data will be stored.
             * @throws IOException if an I/O error occurs or data cannot be
             *                     parsed into a char.
             */
            @Override
            public void readFromStream(final ByteBuffer buffer) throws IOException {
                String str;

                // read word
                do {
                    str = readWordOrEmpty();
                    // loop to avoid empty strings
                } while (str.isEmpty() && !fileAccess.isEndOfStream());

                // retrieve word value
                try {
                    final var value = Byte.parseByte(str);

                    // save to buffer
                    buffer.put(0, value);
                } catch (final NumberFormatException e) {
                    throw new CorruptValueException(e);
                }
            }
        }

        /**
         * Reads a uchar from the file stream of data assuming that file is in
         * ascii text format.
         */
        private class AsciiUcharReadValueFromStreamListener implements PLYReadValueFromStreamListener {

            /**
             * Reads next word of text within file at current position and
             * attempts to parse it into a uchar value.
             *
             * @param buffer Buffer where data will be stored.
             * @throws IOException if an I/O error occurs or data cannot be
             *                     parsed into a uchar.
             */
            @Override
            public void readFromStream(final ByteBuffer buffer) throws IOException {
                String str;

                // read word
                do {
                    str = readWordOrEmpty();
                    // loop to avoid empty strings
                } while (str.isEmpty() && !fileAccess.isEndOfStream());

                // Because Java doesn't support unsigned types we use the next type
                // capable of holding all values
                try {
                    final var value = Short.parseShort(str);

                    // save to buffer
                    buffer.putShort(0, value);
                } catch (final NumberFormatException e) {
                    throw new CorruptValueException(e);
                }
            }
        }

        /**
         * Reads a short from the file stream of data assuming that file is in
         * ascii text format.
         */
        private class AsciiShortReadValueFromStreamListener implements PLYReadValueFromStreamListener {

            /**
             * Reads next word of text within file at current position and
             * attempts to parse it into a short value.
             *
             * @param buffer Buffer where data will be stored.
             * @throws IOException if an I/O error occurs or data cannot be
             *                     parsed into a short.
             */
            @Override
            public void readFromStream(final ByteBuffer buffer) throws IOException {
                String str;

                // read word
                do {
                    str = readWordOrEmpty();
                    // loop to avoid empty strings
                } while (str.isEmpty() && !fileAccess.isEndOfStream());

                // retrieve word value
                try {
                    final var value = Short.parseShort(str);

                    // save to buffer
                    buffer.putShort(0, value);
                } catch (final NumberFormatException e) {
                    throw new CorruptValueException(e);
                }
            }
        }

        /**
         * Reads a ushort from the file stream of data assuming that file is in
         * ascii text format.
         */
        private class AsciiUshortReadValueFromStreamListener implements PLYReadValueFromStreamListener {

            /**
             * Reads next word of text within file at current position and
             * attempts to parse it into a ushort value.
             *
             * @param buffer Buffer where data will be stored.
             * @throws IOException if an I/O error occurs or data cannot be
             *                     parsed into a ushort.
             */
            @Override
            public void readFromStream(final ByteBuffer buffer) throws IOException {
                String str;

                // read word
                do {
                    str = readWordOrEmpty();
                    // loop to avoid empty strings
                } while (str.isEmpty() && !fileAccess.isEndOfStream());

                // Because Java doesn't support unsigned types we use the next type
                // capable of holding all values
                try {
                    final var value = Integer.parseInt(str);

                    // save to buffer
                    buffer.putInt(0, value);
                } catch (final NumberFormatException e) {
                    throw new CorruptValueException(e);
                }
            }
        }

        /**
         * Reads an int from the file stream of data assuming that file is in
         * ascii text format.
         */
        private class AsciiIntReadValueFromStreamListener implements PLYReadValueFromStreamListener {

            /**
             * Reads next word of text within file at current position and
             * attempts to parse it into an int value.
             *
             * @param buffer Buffer where data will be stored.
             * @throws IOException if an I/O error occurs or data cannot be
             *                     parsed into an int.
             */
            @Override
            public void readFromStream(final ByteBuffer buffer) throws IOException {
                String str;

                // read word
                do {
                    str = readWordOrEmpty();
                    // loop to avoid empty strings
                } while (str.isEmpty() && !fileAccess.isEndOfStream());

                // retrieve word value
                try {
                    final var value = Integer.parseInt(str);

                    // save to buffer
                    buffer.putInt(0, value);
                } catch (final NumberFormatException e) {
                    throw new CorruptValueException(e);
                }
            }
        }

        /**
         * Reads a uint from the file stream of data assuming that file is in
         * ascii text format.
         */
        private class AsciiUintReadValueFromStreamListener implements PLYReadValueFromStreamListener {

            /**
             * Reads next word of text within file at current position and
             * attempts to parse it into a uint value.
             *
             * @param buffer Buffer where data will be stored.
             * @throws IOException if an I/O error occurs or data cannot be
             *                     parsed into a uint.
             */
            @Override
            public void readFromStream(final ByteBuffer buffer) throws IOException {
                String str;

                // read word
                do {
                    str = readWordOrEmpty();
                    // loop to avoid empty strings
                } while (str.isEmpty() && !fileAccess.isEndOfStream());

                // Because Java doesn't support unsigned types we use the next type
                // capable of holding all values
                try {
                    final var value = Long.parseLong(str);

                    // save to buffer
                    buffer.putLong(0, value);
                } catch (final NumberFormatException e) {
                    throw new CorruptValueException(e);
                }
            }
        }

        /**
         * Reads a float from the file stream of data assuming that file is in
         * ascii text format.
         */
        private class AsciiFloatReadValueFromStreamListener implements PLYReadValueFromStreamListener {

            /**
             * Reads next word of text within file at current position and
             * attempts to parse it into a float value.
             *
             * @param buffer Buffer where data will be stored.
             * @throws IOException if an I/O error occurs or data cannot be
             *                     parsed into a float.
             */
            @Override
            public void readFromStream(final ByteBuffer buffer) throws IOException {
                String str;

                // read word
                do {
                    str = readWordOrEmpty();
                    // loop to avoid empty strings
                } while (str.isEmpty() && !fileAccess.isEndOfStream());

                // retrieve word value
                try {
                    final var value = Float.parseFloat(str);

                    // save to buffer
                    buffer.putFloat(0, value);
                } catch (final NumberFormatException e) {
                    throw new CorruptValueException(e);
                }
            }
        }

        /**
         * Reads a double from the file stream of data assuming that file is in
         * ascii text format.
         */
        private class AsciiDoubleReadValueFromStreamListener implements PLYReadValueFromStreamListener {

            /**
             * Reads next word of text within file at current position and
             * attempts to parse it into a double value.
             *
             * @param buffer Buffer where data will be stored.
             * @throws IOException if an I/O error occurs or data cannot be
             *                     parsed into a double.
             */
            @Override
            public void readFromStream(final ByteBuffer buffer) throws IOException {
                String str;

                // read word
                do {
                    str = readWordOrEmpty();
                    // loop to avoid empty strings
                } while (str.isEmpty() && !fileAccess.isEndOfStream());

                // retrieve word value
                try {
                    final var value = Double.parseDouble(str);

                    // save to buffer
                    buffer.putDouble(0, value);
                } catch (final NumberFormatException e) {
                    throw new CorruptValueException(e);
                }
            }
        }

        /**
         * Reads an int8 from the file stream of data assuming that file is in
         * binary format.
         */
        private class BinaryInt8ReadValueFromStreamListener implements PLYReadValueFromStreamListener {

            /**
             * Reads an int8 from the stream of data at current file position
             * and stores the result into provided byte buffer.
             *
             * @param buffer Buffer where data will be stored.
             * @throws IOException if an I/O error occurs.
             */
            @Override
            public void readFromStream(final ByteBuffer buffer) throws IOException {
                final var value = fileAccess.readByte();

                // save to buffer
                buffer.put(0, value);
            }
        }

        /**
         * Reads a uint8 from the file stream of data assuming that file is in
         * binary format.
         */
        private class BinaryUint8ReadValueFromStreamListener implements PLYReadValueFromStreamListener {

            /**
             * Reads a uint8 from the stream of data at current file position
             * and stores the result into provided byte buffer.
             *
             * @param buffer Buffer where data will be stored.
             * @throws IOException if an I/O error occurs.
             */
            @Override
            public void readFromStream(final ByteBuffer buffer) throws IOException {
                // Because Java doesn't support unsigned types, we use the next
                // type that can hold all values
                final var value = fileAccess.readUnsignedByte();

                // save to buffer
                buffer.putShort(0, value);
            }
        }

        /**
         * Reads a char from the file stream of data assuming that file is in
         * binary format.
         */
        private class BinaryCharReadValueFromStreamListener implements PLYReadValueFromStreamListener {

            /**
             * Reads a char from the stream of data at current file position
             * and stores the result into provided byte buffer.
             *
             * @param buffer Buffer where data will be stored.
             * @throws IOException if an I/O error occurs.
             */
            @Override
            public void readFromStream(final ByteBuffer buffer) throws IOException {
                final var value = fileAccess.readByte();

                // save to buffer
                buffer.put(0, value);
            }
        }

        /**
         * Reads a uchar from the file stream of data assuming that file is in
         * binary format.
         */
        private class BinaryUcharReadValueFromStreamListener implements PLYReadValueFromStreamListener {

            /**
             * Reads a uchar from the stream of data at current file position
             * and stores the result into provided byte buffer.
             *
             * @param buffer Buffer where data will be stored.
             * @throws IOException if an I/O error occurs.
             */
            @Override
            public void readFromStream(final ByteBuffer buffer) throws IOException {
                // Because Java doesn't support unsigned types, we use the next
                // type that can hold all values
                final var value = fileAccess.readUnsignedByte();

                // save to buffer
                buffer.putShort(0, value);
            }
        }

        /**
         * Reads an int16 from the file stream of data assuming that file is in
         * little endian binary format.
         */
        private class BinaryLittleEndianInt16ReadValueFromStreamListener implements PLYReadValueFromStreamListener {

            /**
             * Reads an int16 from the stream of data at current file position
             * and stores the result into provided byte buffer. Stream data is
             * assumed to be in little endian format.
             *
             * @param buffer Buffer where data will be stored.
             * @throws IOException if an I/O error occurs.
             */
            @Override
            public void readFromStream(final ByteBuffer buffer) throws IOException {
                final var value = fileAccess.readShort(EndianType.LITTLE_ENDIAN_TYPE);

                // save to buffer
                buffer.putShort(0, value);
            }
        }

        /**
         * Reads a uint16 from the file stream of data assuming that file is in
         * little endian binary format.
         */
        private class BinaryLittleEndianUint16ReadValueFromStreamListener implements PLYReadValueFromStreamListener {

            /**
             * Reads a uint16 from the stream of data at current file position
             * and stores the result into provided byte buffer. Stream data is
             * assumed to be in little endian format.
             *
             * @param buffer Buffer where data will be stored.
             * @throws IOException if an I/O error occurs.
             */
            @Override
            public void readFromStream(final ByteBuffer buffer) throws IOException {
                // Because Java doesn't support unsigned types, we use the next
                // type that can hold all values
                final var value = fileAccess.readUnsignedShort(EndianType.LITTLE_ENDIAN_TYPE);

                // save to buffer
                buffer.putInt(0, value);
            }
        }

        /**
         * Reads an int32 from the file stream of data assuming that file is in
         * little endian binary format.
         */
        private class BinaryLittleEndianInt32ReadValueFromStreamListener implements PLYReadValueFromStreamListener {

            /**
             * Reads an int32 from the stream of data at current file position
             * and stores the result into provided byte buffer. Stream data is
             * assumed to be in little endian format.
             *
             * @param buffer Buffer where data will be stored.
             * @throws IOException if an I/O error occurs.
             */
            @Override
            public void readFromStream(final ByteBuffer buffer) throws IOException {
                final var value = fileAccess.readInt(EndianType.LITTLE_ENDIAN_TYPE);

                // save to buffer
                buffer.putInt(0, value);
            }
        }

        /**
         * Reads a uint32 from the file stream of data assuming that file is in
         * little endian binary format.
         */
        private class BinaryLittleEndianUint32ReadValueFromStreamListener implements PLYReadValueFromStreamListener {

            /**
             * Reads a uint32 from the stream of data at current file position
             * and stores the result into provided byte buffer. Stream data is
             * assumed to be in little endian format.
             *
             * @param buffer Buffer where data will be stored.
             * @throws IOException if an I/O error occurs.
             */
            @Override
            public void readFromStream(final ByteBuffer buffer) throws IOException {
                // Because Java doesn't support unsigned types, we use the next
                // type that can hold all values
                final var value = fileAccess.readUnsignedInt(EndianType.LITTLE_ENDIAN_TYPE);

                // save to buffer
                buffer.putLong(0, value);
            }
        }

        /**
         * Reads a float32 from the file stream of data assuming that file is in
         * little endian binary format.
         */
        private class BinaryLittleEndianFloat32ReadValueFromStreamListener implements PLYReadValueFromStreamListener {

            /**
             * Reads a float32 from the stream of data at current file position
             * and stores the result into provided byte buffer. Stream data is
             * assumed to be in little endian format.
             *
             * @param buffer Buffer where data will be stored.
             * @throws IOException if an I/O error occurs.
             */
            @Override
            public void readFromStream(final ByteBuffer buffer) throws IOException {
                final var value = fileAccess.readFloat(EndianType.LITTLE_ENDIAN_TYPE);

                // save to buffer
                buffer.putFloat(0, value);
            }
        }

        /**
         * Reads a float64 from the file stream of data assuming that file is in
         * little endian binary format.
         */
        private class BinaryLittleEndianFloat64ReadValueFromStreamListener implements PLYReadValueFromStreamListener {

            /**
             * Reads a float64 from the stream of data at current file position
             * and stores the result into provided byte buffer. Stream data is
             * assumed to be in little endian format.
             *
             * @param buffer Buffer where data will be stored.
             * @throws IOException if an I/O error occurs.
             */
            @Override
            public void readFromStream(final ByteBuffer buffer) throws IOException {
                final var value = fileAccess.readDouble(EndianType.LITTLE_ENDIAN_TYPE);

                // save to buffer
                buffer.putDouble(0, value);
            }
        }

        /**
         * Reads a short from the file stream of data assuming that file is in
         * little endian binary format.
         */
        private class BinaryLittleEndianShortReadValueFromStreamListener implements PLYReadValueFromStreamListener {

            /**
             * Reads a short from the stream of data at current file position
             * and stores the result into provided byte buffer. Stream data is
             * assumed to be in little endian format.
             *
             * @param buffer Buffer where data will be stored.
             * @throws IOException if an I/O error occurs.
             */
            @Override
            public void readFromStream(final ByteBuffer buffer) throws IOException {
                final var value = fileAccess.readShort(EndianType.LITTLE_ENDIAN_TYPE);

                // save to buffer
                buffer.putShort(0, value);
            }
        }

        /**
         * Reads a ushort from the file stream of data assuming that file is in
         * little endian binary format.
         */
        private class BinaryLittleEndianUshortReadValueFromStreamListener implements PLYReadValueFromStreamListener {

            /**
             * Reads a ushort from the stream of data at current file position
             * and stores the result into provided byte buffer. Stream data is
             * assumed to be in little endian format.
             *
             * @param buffer Buffer where data will be stored.
             * @throws IOException if an I/O error occurs.
             */
            @Override
            public void readFromStream(final ByteBuffer buffer) throws IOException {
                // Because Java doesn't support unsigned types, we use the next
                // type that can hold all values
                final var value = fileAccess.readUnsignedShort(EndianType.LITTLE_ENDIAN_TYPE);

                // save to buffer
                buffer.putInt(0, value);
            }
        }

        /**
         * Reads an int from the file stream of data assuming that file is in
         * little endian binary format.
         */
        private class BinaryLittleEndianIntReadValueFromStreamListener implements PLYReadValueFromStreamListener {

            /**
             * Reads an int from the stream of data at current file position
             * and stores the result into provided byte buffer. Stream data is
             * assumed to be in little endian format.
             *
             * @param buffer Buffer where data will be stored.
             * @throws IOException if an I/O error occurs.
             */
            @Override
            public void readFromStream(final ByteBuffer buffer) throws IOException {
                final var value = fileAccess.readInt(EndianType.LITTLE_ENDIAN_TYPE);

                // save to buffer
                buffer.putInt(0, value);
            }
        }

        /**
         * Reads a uint from the file stream of data assuming that file is in
         * little endian binary format.
         */
        private class BinaryLittleEndianUintReadValueFromStreamListener implements PLYReadValueFromStreamListener {

            /**
             * Reads a uint from the stream of data at current file position
             * and stores the result into provided byte buffer. Stream data is
             * assumed to be in little endian format.
             *
             * @param buffer Buffer where data will be stored.
             * @throws IOException if an I/O error occurs.
             */
            @Override
            public void readFromStream(final ByteBuffer buffer) throws IOException {
                // Because Java doesn't support unsigned types, we use the next
                // type that can hold all values
                final var value = fileAccess.readUnsignedInt(EndianType.LITTLE_ENDIAN_TYPE);

                // save to buffer
                buffer.putLong(0, value);
            }
        }

        /**
         * Reads a float from the file stream of data assuming that file is in
         * little endian binary format.
         */
        private class BinaryLittleEndianFloatReadValueFromStreamListener implements PLYReadValueFromStreamListener {

            /**
             * Reads a float from the stream of data at current file position
             * and stores the result into provided byte buffer. Stream data is
             * assumed to be in little endian format.
             *
             * @param buffer Buffer where data will be stored.
             * @throws IOException if an I/O error occurs.
             */
            @Override
            public void readFromStream(final ByteBuffer buffer) throws IOException {
                final var value = fileAccess.readFloat(EndianType.LITTLE_ENDIAN_TYPE);

                // save to buffer
                buffer.putFloat(0, value);
            }
        }

        /**
         * Reads a double from the file stream of data assuming that file is in
         * little endian binary format.
         */
        private class BinaryLittleEndianDoubleReadValueFromStreamListener implements PLYReadValueFromStreamListener {

            /**
             * Reads a double from the stream of data at current file position
             * and stores the result into provided byte buffer. Stream data is
             * assumed to be in little endian format.
             *
             * @param buffer Buffer where data will be stored.
             * @throws IOException if an I/O error occurs.
             */
            @Override
            public void readFromStream(final ByteBuffer buffer) throws IOException {
                final var value = fileAccess.readDouble(EndianType.LITTLE_ENDIAN_TYPE);

                // save to buffer
                buffer.putDouble(0, value);
            }
        }

        /**
         * Reads an int16 from the file stream of data assuming that file is in
         * big endian binary format.
         */
        private class BinaryBigEndianInt16ReadValueFromStreamListener implements PLYReadValueFromStreamListener {

            /**
             * Reads an int16 from the stream of data at current file position
             * and stores the result into provided byte buffer. Stream data is
             * assumed to be in big endian format.
             *
             * @param buffer Buffer where data will be stored.
             * @throws IOException if an I/O error occurs.
             */
            @Override
            public void readFromStream(final ByteBuffer buffer) throws IOException {
                final var value = fileAccess.readShort(EndianType.BIG_ENDIAN_TYPE);

                // save to buffer
                buffer.putShort(0, value);
            }
        }

        /**
         * Reads a uint16 from the file stream of data assuming that file is in
         * big endian binary format.
         */
        private class BinaryBigEndianUint16ReadValueFromStreamListener implements PLYReadValueFromStreamListener {

            /**
             * Reads a uint16 from the stream of data at current file position
             * and stores the result into provided byte buffer. Stream data is
             * assumed to be in big endian format.
             *
             * @param buffer Buffer where data will be stored.
             * @throws IOException if an I/O error occurs.
             */
            @Override
            public void readFromStream(final ByteBuffer buffer) throws IOException {
                // Because Java doesn't support unsigned types, we use the next
                // type that can hold all values
                final var value = fileAccess.readUnsignedShort(EndianType.BIG_ENDIAN_TYPE);

                // save to buffer
                buffer.putInt(0, value);
            }
        }

        /**
         * Reads an int32 from the file stream of data assuming that file is in
         * big endian binary format.
         */
        private class BinaryBigEndianInt32ReadValueFromStreamListener implements PLYReadValueFromStreamListener {

            /**
             * Reads an int32 from the stream of data at current file position
             * and stores the result into provided byte buffer. Stream data is
             * assumed to be in big endian format.
             *
             * @param buffer Buffer where data will be stored.
             * @throws IOException if an I/O error occurs.
             */
            @Override
            public void readFromStream(final ByteBuffer buffer) throws IOException {
                final var value = fileAccess.readInt(EndianType.BIG_ENDIAN_TYPE);

                // save to buffer
                buffer.putInt(0, value);
            }
        }

        /**
         * Reads a uint32 from the file stream of data assuming that file is in
         * big endian binary format.
         */
        private class BinaryBigEndianUint32ReadValueFromStreamListener implements PLYReadValueFromStreamListener {

            /**
             * Reads a uint32 from the stream of data at current file position
             * and stores the result into provided byte buffer. Stream data is
             * assumed to be in big endian format.
             *
             * @param buffer Buffer where data will be stored.
             * @throws IOException if an I/O error occurs.
             */
            @Override
            public void readFromStream(final ByteBuffer buffer) throws IOException {
                // Because Java doesn't support unsigned types, we use the next
                // type that can hold all values
                final var value = fileAccess.readUnsignedInt(EndianType.BIG_ENDIAN_TYPE);

                // save to buffer
                buffer.putLong(0, value);
            }
        }

        /**
         * Reads a float32 from the file stream of data assuming that file is in
         * big endian binary format.
         */
        private class BinaryBigEndianFloat32ReadValueFromStreamListener implements PLYReadValueFromStreamListener {

            /**
             * Reads a float32 from the stream of data at current file position
             * and stores the result into provided byte buffer. Stream data is
             * assumed to be in big endian format.
             *
             * @param buffer Buffer where data will be stored.
             * @throws IOException if an I/O error occurs.
             */
            @Override
            public void readFromStream(final ByteBuffer buffer) throws IOException {
                final var value = fileAccess.readFloat(EndianType.BIG_ENDIAN_TYPE);

                // save to buffer
                buffer.putFloat(0, value);
            }
        }

        /**
         * Reads a float64 from the file stream of data assuming that file is in
         * big endian binary format.
         */
        private class BinaryBigEndianFloat64ReadValueFromStreamListener implements PLYReadValueFromStreamListener {

            /**
             * Reads a float64 from the stream of data at current file position
             * and stores the result into provided byte buffer. Stream data is
             * assumed to be in big endian format.
             *
             * @param buffer Buffer where data will be stored.
             * @throws IOException if an I/O error occurs.
             */
            @Override
            public void readFromStream(final ByteBuffer buffer) throws IOException {
                final var value = fileAccess.readDouble(EndianType.BIG_ENDIAN_TYPE);

                // save to buffer
                buffer.putDouble(0, value);
            }
        }

        /**
         * Reads a short from the file stream of data assuming that file is in
         * big endian binary format.
         */
        private class BinaryBigEndianShortReadValueFromStreamListener implements PLYReadValueFromStreamListener {

            /**
             * Reads a short from the stream of data at current file position
             * and stores the result into provided byte buffer. Stream data is
             * assumed to be in big endian format.
             *
             * @param buffer Buffer where data will be stored.
             * @throws IOException if an I/O error occurs.
             */
            @Override
            public void readFromStream(final ByteBuffer buffer) throws IOException {
                final var value = fileAccess.readShort(EndianType.BIG_ENDIAN_TYPE);

                // save to buffer
                buffer.putShort(0, value);
            }
        }

        /**
         * Reads a ushort from the file stream of data assuming that file is in
         * big endian binary format.
         */
        private class BinaryBigEndianUshortReadValueFromStreamListener implements PLYReadValueFromStreamListener {

            /**
             * Reads a ushort from the stream of data at current file position
             * and stores the result into provided byte buffer. Stream data is
             * assumed to be in big endian format.
             *
             * @param buffer Buffer where data will be stored.
             * @throws IOException if an I/O error occurs.
             */
            @Override
            public void readFromStream(final ByteBuffer buffer) throws IOException {
                // Because Java doesn't support unsigned types, we use the next
                // type that can hold all values
                final var value = fileAccess.readUnsignedShort(EndianType.BIG_ENDIAN_TYPE);

                // save to buffer
                buffer.putInt(0, value);
            }
        }

        /**
         * Reads an int from the file stream of data assuming that file is in
         * big endian binary format.
         */
        private class BinaryBigEndianIntReadValueFromStreamListener implements PLYReadValueFromStreamListener {

            /**
             * Reads an int from the stream of data at current file position
             * and stores the result into provided byte buffer. Stream data is
             * assumed to be in big endian format.
             *
             * @param buffer Buffer where data will be stored.
             * @throws IOException if an I/O error occurs.
             */
            @Override
            public void readFromStream(final ByteBuffer buffer) throws IOException {
                final var value = fileAccess.readInt(EndianType.BIG_ENDIAN_TYPE);

                // save to buffer
                buffer.putInt(0, value);
            }
        }

        /**
         * Reads a uint from the file stream of data assuming that file is in
         * big endian binary format.
         */
        private class BinaryBigEndianUintReadValueFromStreamListener implements PLYReadValueFromStreamListener {

            /**
             * Reads a uint from the stream of data at current file position
             * and stores the result into provided byte buffer. Stream data is
             * assumed to be in big endian format.
             *
             * @param buffer Buffer where data will be stored.
             * @throws IOException if an I/O error occurs.
             */
            @Override
            public void readFromStream(final ByteBuffer buffer) throws IOException {
                // Because Java doesn't support unsigned types, we use the next
                // type that can hold all values
                final var value = fileAccess.readUnsignedInt(EndianType.BIG_ENDIAN_TYPE);

                // save to buffer
                buffer.putLong(0, value);
            }
        }

        /**
         * Reads a float from the file stream of data assuming that file is in
         * big endian binary format.
         */
        private class BinaryBigEndianFloatReadValueFromStreamListener implements PLYReadValueFromStreamListener {

            /**
             * Reads a float from the stream of data at current file position
             * and stores the result into provided byte buffer. Stream data is
             * assumed to be in big endian format.
             *
             * @param buffer Buffer where data will be stored.
             * @throws IOException if an I/O error occurs.
             */
            @Override
            public void readFromStream(final ByteBuffer buffer) throws IOException {
                final var value = fileAccess.readFloat(EndianType.BIG_ENDIAN_TYPE);

                // save to buffer
                buffer.putFloat(0, value);
            }
        }

        /**
         * Reads a double from the file stream of data assuming that file is in
         * big endian binary format.
         */
        private class BinaryBigEndianDoubleReadValueFromStreamListener implements PLYReadValueFromStreamListener {

            /**
             * Reads a double from the stream of data at current file position
             * and stores the result into provided byte buffer. Stream data is
             * assumed to be in big endian format.
             *
             * @param buffer Buffer where data will be stored.
             * @throws IOException if an I/O error occurs.
             */
            @Override
            public void readFromStream(final ByteBuffer buffer) throws IOException {
                final var value = fileAccess.readDouble(EndianType.BIG_ENDIAN_TYPE);

                // save to buffer
                buffer.putDouble(0, value);
            }
        }

        /**
         * Reads length value of a list header element from temporal buffer of
         * data assuming it has int8 data type.
         */
        private class FaceInt8ReadLengthValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads length value of a list header element from temporal buffer
             * of data assuming it has int8 data type. Value read from buffer
             * will be stored into this PLY loader iterator.
             *
             * @param buffer Temporal buffer of data.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                listElems = buffer.get(0);
            }
        }

        /**
         * Reads length value of a list header element from temporal buffer of
         * data assuming it has uint8 data type.
         */
        private class FaceUint8ReadLengthValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads length value of a list header element from temporal buffer
             * of data assuming it has uint8 data type. Value read from buffer
             * will be stored into this PLY loader iterator.
             *
             * @param buffer Temporal buffer of data.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                // Because Jave doesn't support unsigned types, we use next
                // type capable of holding all values
                listElems = buffer.getShort(0);
            }
        }

        /**
         * Reads length value of a list header element from temporal buffer of
         * data assuming it has int16 data type.
         */
        private class FaceInt16ReadLengthValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads length value of a list header element from temporal buffer
             * of data assuming it has int16 data type. Value read from buffer
             * will be stored into this PLY loader iterator.
             *
             * @param buffer Temporal buffer of data.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                listElems = buffer.getShort(0);
            }
        }

        /**
         * Reads length value of a list header element from temporal buffer of
         * data assuming it has uint16 data type.
         */
        private class FaceUint16ReadLengthValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads length value of a list header element from temporal buffer
             * of data assuming it has uint16 data type. Value read from buffer
             * will be stored into this PLY loader iterator.
             *
             * @param buffer Temporal buffer of data.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                // Because Jave doesn't support unsigned types, we use next
                // type capable of holding all values
                listElems = buffer.getInt(0);
            }
        }

        /**
         * Reads length value of a list header element from temporal buffer of
         * data assuming it has int32 data type.
         */
        private class FaceInt32ReadLengthValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads length value of a list header element from temporal buffer
             * of data assuming it has int32 data type. Value read from buffer
             * will be stored into this PLY loader iterator
             *
             * @param buffer Temporal buffer of data.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                listElems = buffer.getInt(0);
            }
        }

        /**
         * Reads length value of a list header element from temporal buffer of
         * data assuming it has uint32 data type.
         */
        private class FaceUint32ReadLengthValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads length value of a list header element from temporal buffer
             * of data assuming it has uint32 data type. Value read from buffer
             * will be stored into this PLY loader iterator
             *
             * @param buffer Temporal buffer of data.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                // Because Jave doesn't support unsigned types, we use next
                // type capable of holding all values
                final var value = buffer.getLong(0);

                listElems = (int) value;
            }
        }

        /**
         * Reads length value of a list header element from temporal buffer of
         * data assuming it has float32 data type.
         */
        private class FaceFloat32ReadLengthValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads length value of a list header element from temporal buffer
             * of data assuming it has float32 data type. Value read from buffer
             * will be stored into this PLY loader iterator.
             *
             * @param buffer Temporal buffer of data.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                final var value = buffer.getFloat(0);

                listElems = (int) value;
            }
        }

        /**
         * Reads length value of a list header element from temporal buffer of
         * data assuming it has float64 data type.
         */
        private class FaceFloat64ReadLengthValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads length value of a list header element from temporal buffer
             * of data assuming it has float64 data type. Value read from buffer
             * will be stored into this PLY loader iterator.
             *
             * @param buffer Temporal buffer of data.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                final var value = buffer.getDouble(0);

                listElems = (int) value;
            }
        }

        /**
         * Reads length value of a list header element from temporal buffer of
         * data assuming it has char data type.
         */
        private class FaceCharReadLengthValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads length value of a list header element from temporal buffer
             * of data assuming it has char data type. Value read from buffer
             * will be stored into this PLY loader iterator.
             *
             * @param buffer Temporal buffer of data.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                listElems = buffer.get(0);
            }
        }

        /**
         * Reads length value of a list header element from temporal buffer of
         * data assuming it has uchar data type.
         */
        private class FaceUcharReadLengthValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads length value of a list header element from temporal buffer
             * of data assuming it has uchar data type. Value read from buffer
             * will be stored into this PLY loader iterator.
             *
             * @param buffer Temporal buffer of data.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                // Because Jave doesn't support unsigned types, we use next
                // type capable of holding all values
                listElems = buffer.getShort(0);
            }
        }

        /**
         * Reads length value of a list header element from temporal buffer of
         * data assuming it has short data type.
         */
        private class FaceShortReadLengthValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads length value of a list header element from temporal buffer
             * of data assuming it has short data type. Value read from buffer
             * will be stored into this PLY loader iterator.
             *
             * @param buffer Temporal buffer of data.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                listElems = buffer.getShort(0);
            }
        }

        /**
         * Reads length value of a list header element from temporal buffer of
         * data assuming it has ushort data type.
         */
        private class FaceUshortReadLengthValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads length value of a list header element from temporal buffer
             * of data assuming it has ushort data type. Value read from buffer
             * will be stored into this PLY loader iterator.
             *
             * @param buffer Temporal buffer of data.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                // Because Jave doesn't support unsigned types, we use next
                // type capable of holding all values
                listElems = buffer.getInt(0);
            }
        }

        /**
         * Reads length value of a list header element from temporal buffer of
         * data assuming it has int data type.
         */
        private class FaceIntReadLengthValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads length value of a list header element from temporal buffer
             * of data assuming it has int data type. Value read from buffer
             * will be stored into this PLY loader iterator.
             *
             * @param buffer Temporal buffer of data.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                listElems = buffer.getInt(0);
            }
        }

        /**
         * Reads length value of a list header element from temporal buffer of
         * data assuming it has uint data type.
         */
        private class FaceUintReadLengthValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads length value of a list header element from temporal buffer
             * of data assuming it has uint data type. Value read from buffer
             * will be stored into this PLY loader iterator.
             *
             * @param buffer Temporal buffer of data.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                // Because Jave doesn't support unsigned types, we use next
                // type capable of holding all values
                final var value = buffer.getLong(0);

                listElems = (int) value;
            }
        }

        /**
         * Reads length value of a list header element from temporal buffer of
         * data assuming it has float data type.
         */
        private class FaceFloatReadLengthValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads length value of a list header element from temporal buffer
             * of data assuming it has float data type. Value read from buffer
             * will be stored into this PLY loader iterator.
             *
             * @param buffer Temporal buffer of data.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                final var value = buffer.getFloat(0);

                listElems = (int) value;
            }
        }

        /**
         * Reads length value of a list header element from temporal buffer of
         * data assuming it has double data type.
         */
        private class FaceDoubleReadLengthValueFromBufferListener implements PLYReadValueFromBufferListener {

            /**
             * Reads length value of a list header element from temporal buffer
             * of data assuming it has double data type. Value read from buffer
             * will be stored into this PLY loader iterator.
             *
             * @param buffer Temporal buffer of data.
             */
            @Override
            public void readValueFromBuffer(final ByteBuffer buffer) {
                final var value = buffer.getDouble(0);

                listElems = (int) value;
            }
        }
    }
}
