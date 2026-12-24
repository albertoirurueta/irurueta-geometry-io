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
package com.irurueta.geometry.io.internal.x3d;

import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.internal.core.MeshStager;
import com.irurueta.geometry.io.internal.core.StagedMesh;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Arrays;

/**
 * Data of a geometry node of X3D ({@code IndexedFaceSet}, {@code IndexedLineSet}, {@code PointSet},
 * {@code TriangleSet} and {@code IndexedTriangleSet}) and the construction of its mesh. The points, normals, texture
 * coordinates and colors are those of the child nodes ({@code Coordinate}, {@code Normal}, {@code TextureCoordinate},
 * {@code Color}, {@code ColorRGBA}), which can be shared by several geometries and are not closed here; the indices
 * belong to the geometry. Everything is kept in temporary files, because the indices can come before or after the
 * points they refer to (they do in X3D XML, whose attributes have no order).
 * <p>
 * The mesh is built into a {@link MeshStager}: polygons are given with all their corners, with one integer for the
 * position and one for each array that has its own index (normals, texture coordinates and colors that are not per
 * vertex of the {@code coordIndex}); the stager triangulates them. Corners are given in the order of the file, or the
 * reverse one when {@code ccw} is false.
 * <p>
 * The reason for not using the {@code Point3D} family of irurueta-geometry is that the meshes are millions of
 * primitives long and the values stay as {@code float}. Instances are not thread safe.
 */
final class X3DGeometryData {

    /**
     * Number of bits of the maximum number of corners of a polygon.
     */
    private static final int FACE_CORNERS_SHIFT = 20;

    /**
     * Number of corners of a triangle.
     */
    private static final int TRIANGLE_CORNERS = 3;

    /**
     * Number of corners that the buffer of a polygon holds at the start.
     */
    private static final int INITIAL_CORNERS = 4;

    /**
     * Maximum number of corners of a polygon.
     */
    static final int MAX_FACE_CORNERS = 1 << FACE_CORNERS_SHIFT;

    /**
     * Number of components of a position or a normal.
     */
    private static final int VECTOR_COMPONENTS = 3;

    /**
     * Number of components of a texture coordinate.
     */
    private static final int TEXTURE_COMPONENTS = 2;

    /**
     * Number of components of a color with alpha.
     */
    private static final int RGBA_COMPONENTS = 4;

    /**
     * Maximum value of a component of a color in the stager.
     */
    private static final float COLOR_SCALE = 255f;

    /**
     * Key of the groups of primitives: a mesh has one.
     */
    private static final Integer KEY = 0;

    /**
     * Type of geometry.
     */
    private final Type type;

    /**
     * Indices of the positions of the corners ({@code coordIndex} or {@code index}).
     */
    private X3DStore coordIndex;

    /**
     * Indices of the normals.
     */
    private X3DStore normalIndex;

    /**
     * Indices of the texture coordinates.
     */
    private X3DStore texCoordIndex;

    /**
     * Indices of the colors.
     */
    private X3DStore colorIndex;

    /**
     * Positions, 3 floats each.
     */
    private X3DStore coordinates;

    /**
     * Normals, 3 floats each.
     */
    private X3DStore normals;

    /**
     * Texture coordinates, 2 floats each.
     */
    private X3DStore textureCoordinates;

    /**
     * Colors, 3 or 4 floats each.
     */
    private X3DStore colors;

    /**
     * Number of components of the colors.
     */
    private int colorComponents = VECTOR_COMPONENTS;

    /**
     * Value of {@code ccw}.
     */
    private boolean ccw = true;

    /**
     * Value of {@code colorPerVertex}.
     */
    private boolean colorPerVertex = true;

    /**
     * Value of {@code normalPerVertex}.
     */
    private boolean normalPerVertex = true;

    /**
     * Constructor.
     *
     * @param type type of geometry.
     */
    X3DGeometryData(final Type type) {
        this.type = type;
    }

    /**
     * Gets the store of the indices of a field, creating it if needed.
     *
     * @param field name of the field.
     * @return store, or {@code null} if the geometry has no such field.
     */
    X3DStore indexFor(final String field) {
        return switch (field) {
            case "coordIndex", "index" -> {
                coordIndex = coordIndex == null ? new X3DStore() : coordIndex;
                yield coordIndex;
            }
            case "normalIndex" -> {
                normalIndex = normalIndex == null ? new X3DStore() : normalIndex;
                yield normalIndex;
            }
            case "texCoordIndex" -> {
                texCoordIndex = texCoordIndex == null ? new X3DStore() : texCoordIndex;
                yield texCoordIndex;
            }
            case "colorIndex" -> {
                colorIndex = colorIndex == null ? new X3DStore() : colorIndex;
                yield colorIndex;
            }
            default -> null;
        };
    }

    /**
     * Sets a flag.
     *
     * @param field name of the field: {@code ccw}, {@code colorPerVertex} or {@code normalPerVertex}.
     * @param value value.
     */
    void setFlag(final String field, final boolean value) {
        switch (field) {
            case "ccw" -> ccw = value;
            case "colorPerVertex" -> colorPerVertex = value;
            case "normalPerVertex" -> normalPerVertex = value;
            default -> {
                // other fields do not matter
            }
        }
    }

    /**
     * Sets the positions.
     *
     * @param store store of the floats, shared and not closed here.
     */
    void setCoordinates(final X3DStore store) {
        this.coordinates = store;
    }

    /**
     * Sets the normals.
     *
     * @param store store of the floats, shared and not closed here.
     */
    void setNormals(final X3DStore store) {
        this.normals = store;
    }

    /**
     * Sets the texture coordinates.
     *
     * @param store store of the floats, shared and not closed here.
     */
    void setTextureCoordinates(final X3DStore store) {
        this.textureCoordinates = store;
    }

    /**
     * Sets the colors.
     *
     * @param store      store of the floats, shared and not closed here.
     * @param components number of components of each color: 3 or 4.
     */
    void setColors(final X3DStore store, final int components) {
        this.colors = store;
        this.colorComponents = components;
    }

    /**
     * Deletes the indices.
     */
    void close() {
        for (final var store : new X3DStore[]{coordIndex, normalIndex, texCoordIndex, colorIndex}) {
            if (store != null) {
                store.close();
            }
        }
    }

    /**
     * Builds the mesh.
     *
     * @param stager stager, which must not have a mesh in progress.
     * @return the staged mesh, which the caller must close, or {@code null} if the geometry has no primitives.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if an index is out of range.
     */
    StagedMesh<Integer> build(final MeshStager<Integer> stager) throws IOException, GeometryDataException {
        final var points = coordinates == null ? 0 : coordinates.getCount() / VECTOR_COMPONENTS;
        if (points == 0) {
            return null;
        }
        final var hasNormals = type.usesNormals && hasElements(normals, VECTOR_COMPONENTS);
        final var hasTexture = type.usesTexture && hasElements(textureCoordinates, TEXTURE_COMPONENTS);
        final var hasColors = hasElements(colors, colorComponents);
        final var faceSet = type == Type.FACE_SET;
        final var normalMode = !hasNormals ? Mode.NONE
                : modeOf(normalPerVertex, faceSet && hasIndices(normalIndex));
        final var textureMode = textureModeOf(hasTexture, faceSet);
        final var colorMode = colorModeOf(hasColors, faceSet);
        var slots = 1;
        final var normalSlot = normalMode.own ? slots++ : StagedMesh.BY_VERTEX;
        final var textureSlot = textureMode.own ? slots++ : StagedMesh.BY_VERTEX;
        final var colorSlot = colorMode.own ? slots++ : StagedMesh.BY_VERTEX;
        final var layout = new Layout(slots, normalSlot, textureSlot, colorSlot, normalMode, textureMode, colorMode);
        try {
            stager.beginMesh(null, slots);
            if (hasNormals) {
                stager.useNormals(normalSlot);
            }
            if (hasTexture) {
                stager.useTextureCoordinates(textureSlot);
            }
            if (hasColors) {
                stager.useColors(colorComponents, colorSlot);
            }
            replayArrays(stager, hasNormals, hasTexture, hasColors);
            final var primitives = switch (type) {
                case POINT_SET -> addPoints(stager, points);
                case TRIANGLE_SET, INDEXED_TRIANGLE_SET -> addTriangles(stager, layout, points);
                default -> addIndexed(stager, layout);
            };
            if (primitives == 0) {
                stager.close();
                return null;
            }
            return stager.endMesh();
        } catch (final IOException | GeometryDataException | RuntimeException e) {
            stager.close();
            throw e;
        } finally {
            closeFileAccesses();
        }
    }

    /**
     * Checks whether a store has at least an element.
     *
     * @param store      store, or {@code null}.
     * @param components number of components of an element.
     * @return true if it has.
     */
    private static boolean hasElements(final X3DStore store, final int components) {
        return store != null && store.getCount() >= components;
    }

    /**
     * Checks whether a store of indices has values.
     *
     * @param store store, or {@code null}.
     * @return true if it has.
     */
    private static boolean hasIndices(final X3DStore store) {
        return store != null && store.getCount() > 0;
    }

    /**
     * Closes the file accesses of all the stores that were read.
     */
    private void closeFileAccesses() {
        closeFileAccess(coordIndex);
        closeFileAccess(normalIndex);
        closeFileAccess(texCoordIndex);
        closeFileAccess(colorIndex);
        closeFileAccess(coordinates);
        closeFileAccess(normals);
        closeFileAccess(textureCoordinates);
        closeFileAccess(colors);
    }

    /**
     * Closes the file access to a store.
     *
     * @param store store, or {@code null}.
     */
    private static void closeFileAccess(final X3DStore store) {
        if (store != null) {
            store.closeFileAccess();
        }
    }

    /**
     * Copies positions, normals, texture coordinates and colors to the stager.
     *
     * @param stager     stager.
     * @param hasNormals true to copy the normals.
     * @param hasTexture true to copy the texture coordinates.
     * @param hasColors  true to copy the colors.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if a file is truncated.
     */
    private void replayArrays(final MeshStager<Integer> stager, final boolean hasNormals, final boolean hasTexture,
                              final boolean hasColors) throws IOException, GeometryDataException {
        forEachElement(coordinates, VECTOR_COMPONENTS,
                v -> stager.addPosition(v[0], v[1], v[2]));
        if (hasNormals) {
            forEachElement(normals, VECTOR_COMPONENTS, v -> stager.addNormal(v[0], v[1], v[2]));
        }
        if (hasTexture) {
            forEachElement(textureCoordinates, TEXTURE_COMPONENTS, v -> stager.addTextureCoordinate(v[0], v[1]));
        }
        if (hasColors) {
            final var alpha = colorComponents == RGBA_COMPONENTS;
            forEachElement(colors, colorComponents, v -> stager.addColor(toByte(v[0]), toByte(v[1]), toByte(v[2]),
                    alpha ? toByte(v[VECTOR_COMPONENTS]) : 0));
        }
    }

    /**
     * Calls a consumer for each element of a store of floats.
     *
     * @param store      store.
     * @param components number of components of an element.
     * @param consumer   consumer, which receives the components of the element in an array that is reused.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is truncated.
     */
    private static void forEachElement(final X3DStore store, final int components, final ElementConsumer consumer)
            throws IOException, GeometryDataException {
        final var elements = store.getCount() / components;
        final var perWindow = Math.max(1, X3DStore.WINDOW / components);
        final var element = new float[components];
        var done = 0L;
        while (done < elements) {
            final var n = (int) Math.min(perWindow, elements - done);
            final var values = store.readFloats(done * components, n * components);
            for (var i = 0; i < n; i++) {
                System.arraycopy(values, i * components, element, 0, components);
                consumer.accept(element);
            }
            done += n;
        }
    }

    /**
     * Converts a component of a color to a byte.
     *
     * @param value value from 0 to 1.
     * @return value from 0 to 255.
     */
    private static int toByte(final float value) {
        return Math.round(Math.min(1.0f, Math.max(0.0f, value)) * COLOR_SCALE);
    }

    /**
     * Adds the points of a {@code PointSet}.
     *
     * @param stager stager.
     * @param points number of points.
     * @return number of points added.
     * @throws IOException if an I/O error occurs.
     */
    private long addPoints(final MeshStager<Integer> stager, final long points) throws IOException {
        final var corner = new int[1];
        for (var i = 0L; i < points; i++) {
            corner[0] = (int) i;
            stager.addPoint(KEY, corner);
        }
        return points;
    }

    /**
     * Adds the triangles of a {@code TriangleSet} or an {@code IndexedTriangleSet}.
     *
     * @param stager stager.
     * @param layout layout of the corners.
     * @param points number of points.
     * @return number of triangles added.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if a file is truncated.
     */
    private long addTriangles(final MeshStager<Integer> stager, final Layout layout, final long points)
            throws IOException, GeometryDataException {
        final var indexed = type == Type.INDEXED_TRIANGLE_SET;
        final var cursor = new IntCursor(indexed ? coordIndex : null);
        final var cornerCount = indexed ? (coordIndex == null ? 0 : coordIndex.getCount()) : points;
        final var triangles = cornerCount / TRIANGLE_CORNERS;
        final var corners = new int[TRIANGLE_CORNERS * layout.cornerInts];
        for (var t = 0L; t < triangles; t++) {
            for (var c = 0; c < TRIANGLE_CORNERS; c++) {
                final var base = c * layout.cornerInts;
                corners[base] = indexed ? cursor.next() : (int) (t * TRIANGLE_CORNERS + c);
                if (layout.normalMode == Mode.FACE) {
                    corners[base + layout.normalSlot] = (int) t;
                }
                if (layout.colorMode == Mode.FACE) {
                    corners[base + layout.colorSlot] = (int) t;
                }
            }
            if (!ccw) {
                reverse(corners, TRIANGLE_CORNERS, layout.cornerInts);
            }
            stager.addPolygon(KEY, corners, TRIANGLE_CORNERS);
        }
        return triangles;
    }

    /**
     * Adds the faces of an {@code IndexedFaceSet} or the segments of an {@code IndexedLineSet}.
     *
     * @param stager stager.
     * @param layout layout of the corners.
     * @return number of primitives added.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if a file is truncated or a polygon is too big.
     */
    private long addIndexed(final MeshStager<Integer> stager, final Layout layout)
            throws IOException, GeometryDataException {
        final var lines = type == Type.LINE_SET;
        final var coordCursor = new IntCursor(coordIndex);
        final var normalCursor = new IntCursor(normalIndex);
        final var textureCursor = new IntCursor(texCoordIndex);
        final var colorCursor = new IntCursor(colorIndex);
        var corners = new int[INITIAL_CORNERS * layout.cornerInts];
        var n = 0;
        var ordinal = 0L;
        var added = 0L;
        while (true) {
            final var has = coordCursor.hasNext();
            final var v = has ? coordCursor.next() : -1;
            if (has) {
                final var nv = layout.normalMode == Mode.CORNER ? normalCursor.nextOr(v) : v;
                final var tv = layout.textureMode == Mode.CORNER ? textureCursor.nextOr(v) : v;
                final var cv = layout.colorMode == Mode.CORNER ? colorCursor.nextOr(v) : v;
                if (v >= 0) {
                    if (n >= MAX_FACE_CORNERS) {
                        throw new GeometryDataException("A polygon has more than " + MAX_FACE_CORNERS + " corners");
                    }
                    if ((n + 1) * layout.cornerInts > corners.length) {
                        corners = Arrays.copyOf(corners, corners.length * 2);
                    }
                    final var base = n * layout.cornerInts;
                    corners[base] = v;
                    if (layout.normalMode == Mode.CORNER) {
                        corners[base + layout.normalSlot] = nv;
                    }
                    if (layout.textureMode == Mode.CORNER) {
                        corners[base + layout.textureSlot] = tv;
                    }
                    if (layout.colorMode == Mode.CORNER) {
                        corners[base + layout.colorSlot] = cv;
                    }
                    n++;
                    continue;
                }
            }
            if (n > 0) {
                final var nf = layout.normalMode == Mode.FACE ? normalCursor.nextOr((int) ordinal) : 0;
                final var cf = layout.colorMode == Mode.FACE ? colorCursor.nextOr((int) ordinal) : 0;
                for (var i = 0; i < n; i++) {
                    if (layout.normalMode == Mode.FACE) {
                        corners[i * layout.cornerInts + layout.normalSlot] = nf;
                    }
                    if (layout.colorMode == Mode.FACE) {
                        corners[i * layout.cornerInts + layout.colorSlot] = cf;
                    }
                }
                added += lines ? addSegments(stager, corners, n, layout.cornerInts)
                        : addFace(stager, corners, n, layout.cornerInts);
                ordinal++;
                n = 0;
            }
            if (!has) {
                return added;
            }
        }
    }

    /**
     * Gets the mode of the texture coordinates.
     *
     * @param hasTexture true if there are texture coordinates.
     * @param faceSet    true if the geometry is an {@code IndexedFaceSet}.
     * @return mode.
     */
    private Mode textureModeOf(final boolean hasTexture, final boolean faceSet) {
        if (!hasTexture) {
            return Mode.NONE;
        }
        return faceSet && hasIndices(texCoordIndex) ? Mode.CORNER : Mode.VERTEX;
    }

    /**
     * Gets the mode of the colors.
     *
     * @param hasColors true if there are colors.
     * @param faceSet   true if the geometry is an {@code IndexedFaceSet}.
     * @return mode.
     */
    private Mode colorModeOf(final boolean hasColors, final boolean faceSet) {
        if (!hasColors) {
            return Mode.NONE;
        }
        if (type == Type.POINT_SET) {
            return Mode.VERTEX;
        }
        return modeOf(colorPerVertex, (faceSet || type == Type.LINE_SET) && hasIndices(colorIndex));
    }

    /**
     * Gets the mode of an array of normals or colors.
     *
     * @param perVertex  value of the field {@code ...PerVertex}.
     * @param hasIndices true if the array has indices of its own.
     * @return mode.
     */
    private static Mode modeOf(final boolean perVertex, final boolean hasIndices) {
        if (!perVertex) {
            return Mode.FACE;
        }
        return hasIndices ? Mode.CORNER : Mode.VERTEX;
    }

    /**
     * Adds a polygon.
     *
     * @param stager     stager.
     * @param corners    corners.
     * @param n          number of corners.
     * @param cornerInts integers of each corner.
     * @return 1 if the polygon was added, 0 if it has fewer than 3 corners.
     * @throws IOException if an I/O error occurs.
     */
    private long addFace(final MeshStager<Integer> stager, final int[] corners, final int n, final int cornerInts)
            throws IOException {
        if (n < TRIANGLE_CORNERS) {
            return 0;
        }
        if (!ccw) {
            reverse(corners, n, cornerInts);
        }
        stager.addPolygon(KEY, corners, n);
        return 1;
    }

    /**
     * Adds the segments of a polyline.
     *
     * @param stager     stager.
     * @param corners    corners.
     * @param n          number of corners.
     * @param cornerInts integers of each corner.
     * @return number of segments.
     * @throws IOException if an I/O error occurs.
     */
    private long addSegments(final MeshStager<Integer> stager, final int[] corners, final int n,
                             final int cornerInts) throws IOException {
        final var segment = new int[2 * cornerInts];
        for (var i = 0; i + 1 < n; i++) {
            System.arraycopy(corners, i * cornerInts, segment, 0, 2 * cornerInts);
            stager.addLine(KEY, segment);
        }
        return Math.max(0, n - 1);
    }

    /**
     * Reverses the order of the corners of a polygon.
     *
     * @param corners    corners.
     * @param n          number of corners.
     * @param cornerInts integers of each corner.
     */
    private static void reverse(final int[] corners, final int n, final int cornerInts) {
        for (var i = 0; i < n / 2; i++) {
            for (var k = 0; k < cornerInts; k++) {
                final var a = i * cornerInts + k;
                final var b = (n - 1 - i) * cornerInts + k;
                final var tmp = corners[a];
                corners[a] = corners[b];
                corners[b] = tmp;
            }
        }
    }

    /**
     * Type of geometry.
     */
    enum Type {
        /**
         * {@code IndexedFaceSet}.
         */
        FACE_SET(true, true),
        /**
         * {@code IndexedLineSet}.
         */
        LINE_SET(false, false),
        /**
         * {@code PointSet}.
         */
        POINT_SET(false, false),
        /**
         * {@code TriangleSet}.
         */
        TRIANGLE_SET(true, true),
        /**
         * {@code IndexedTriangleSet}.
         */
        INDEXED_TRIANGLE_SET(true, true);

        /**
         * Indicates whether the normals are used.
         */
        private final boolean usesNormals;

        /**
         * Indicates whether the texture coordinates are used.
         */
        private final boolean usesTexture;

        /**
         * Constructor.
         *
         * @param usesNormals true if the normals are used.
         * @param usesTexture true if the texture coordinates are used.
         */
        Type(final boolean usesNormals, final boolean usesTexture) {
            this.usesNormals = usesNormals;
            this.usesTexture = usesTexture;
        }
    }

    /**
     * How the elements of an array are indexed.
     */
    private enum Mode {
        /**
         * The array is not used.
         */
        NONE(false),
        /**
         * An element for each position (index of the position).
         */
        VERTEX(false),
        /**
         * An element for each corner, with an index of its own.
         */
        CORNER(true),
        /**
         * An element for each face, with an index of its own.
         */
        FACE(true);

        /**
         * Indicates whether the array has a slot of its own in the corners.
         */
        private final boolean own;

        /**
         * Constructor.
         *
         * @param own true if the array has a slot of its own.
         */
        Mode(final boolean own) {
            this.own = own;
        }
    }

    /**
     * Function of an element of floats.
     */
    @FunctionalInterface
    private interface ElementConsumer {

        /**
         * Consumes an element.
         *
         * @param values components of the element.
         * @throws IOException if an I/O error occurs.
         */
        void accept(float[] values) throws IOException;
    }

    /**
     * Layout of the integers of a corner.
     *
     * @param cornerInts  number of integers of a corner.
     * @param normalSlot  slot of the normals.
     * @param textureSlot slot of the texture coordinates.
     * @param colorSlot   slot of the colors.
     * @param normalMode  mode of the normals.
     * @param textureMode mode of the texture coordinates.
     * @param colorMode   mode of the colors.
     */
    private record Layout(int cornerInts, int normalSlot, int textureSlot, int colorSlot, Mode normalMode,
                          Mode textureMode, Mode colorMode) {
    }

    /**
     * Sequential reader of the integers of a store.
     */
    private static final class IntCursor {

        /**
         * Store, or {@code null}.
         */
        private final X3DStore store;

        /**
         * Number of values.
         */
        private final long total;

        /**
         * Values of the window.
         */
        private int[] window = new int[0];

        /**
         * Index of the next value of the window.
         */
        private int index;

        /**
         * Index in the store of the first value of the window.
         */
        private long offset;

        /**
         * Constructor.
         *
         * @param store store, or {@code null} for no values.
         */
        private IntCursor(final X3DStore store) {
            this.store = store;
            this.total = store == null ? 0 : store.getCount();
        }

        /**
         * Checks whether there are more values.
         *
         * @return true if there are.
         */
        private boolean hasNext() {
            return offset + index < total;
        }

        /**
         * Gets the next value, or a default if there are no more.
         *
         * @param other value to return when there are no more.
         * @return the value.
         */
        private int nextOr(final int other) {
            return hasNext() ? next() : other;
        }

        /**
         * Gets the next value.
         *
         * @return the value.
         * @throws UncheckedIOException  if the file cannot be read.
         * @throws IllegalStateException if the file is truncated.
         */
        private int next() {
            try {
                if (index >= window.length) {
                    offset += window.length;
                    index = 0;
                    window = store.readInts(offset, (int) Math.min(X3DStore.WINDOW, total - offset));
                }
                return window[index++];
            } catch (final IOException e) {
                throw new UncheckedIOException(e);
            } catch (final GeometryDataException e) {
                throw new IllegalStateException(e);
            }
        }
    }
}
