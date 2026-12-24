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
package com.irurueta.geometry.io.internal.core;

import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.internal.core.StagedMesh.ArrayKind;
import com.irurueta.geometry.io.internal.core.StagedMesh.PrimitiveGroup;
import com.irurueta.geometry.io.internal.core.StagedMesh.PrimitiveType;
import com.irurueta.geometry.io.internal.core.StagedMesh.StagedArray;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Fills a {@link StagedMesh} for the readers of formats whose data is not in a convenient order (the coordinates
 * may come after the polygons that use them, and the polygons may have any number of corners). Usage:
 * <ol>
 *     <li>{@link #beginMesh(String, int)}.</li>
 *     <li>Declare the optional arrays ({@link #useNormals(int)}, {@link #useTextureCoordinates(int)},
 *     {@link #useColors(int, int)}, {@link #useAttribute(String, int, int)}), then add their elements with the sink
 *     of each array, in any order and interleaved with the polygons.</li>
 *     <li>{@link #addPolygon(Object, int[], int)}, {@link #addLine(Object, int[])} and
 *     {@link #addPoint(Object, int[])} stage the primitives as they come, in a temporary file, without
 *     reading any array.</li>
 *     <li>{@link #endMesh()} checks every index against the number of elements of its array, triangulates the
 *     polygons of more than 3 corners with {@link PolygonTriangulator} and distributes the primitives by type and key
 *     in bounded blocks with {@link TriangleBlocks}. The coordinates of the corners of those polygons are read through
 *     a small cache of blocks whose size is limited, and triangles never read them.</li>
 * </ol>
 * Memory does not depend on the size of the mesh. The temporary files of the mesh being filled are deleted by
 * {@link #close()}, those of a finished mesh by {@link StagedMesh#close()}. Instances can be reused for other
 * meshes and are not thread safe.
 *
 * @param <K> type of the key of the groups of primitives, such as a material. It must implement {@code equals}
 *            and {@code hashCode}; {@code null} is allowed.
 */
public final class MeshStager<K> implements AutoCloseable {

    /**
     * Maximum number of integers that each corner can have.
     */
    static final int MAX_CORNER_INTS = 4;

    /**
     * Number of positions of a block of the cache of coordinates.
     */
    static final int CACHE_BLOCK_VERTICES = 1024;

    /**
     * Maximum number of blocks of the cache of coordinates.
     */
    static final int CACHE_MAX_BLOCKS = 16;

    /**
     * Number of integers read at once from the staged polygons.
     */
    private static final int WINDOW_INTS = 8192;

    /**
     * Number of components of colors without alpha.
     */
    private static final int RGB_COMPONENTS = 3;

    /**
     * Number of components of colors with alpha.
     */
    private static final int RGBA_COMPONENTS = 4;

    /**
     * Number of components of a position.
     */
    private static final int POSITION_COMPONENTS = 3;

    /**
     * Number of components of a normal.
     */
    private static final int NORMAL_COMPONENTS = 3;

    /**
     * Number of components of a texture coordinate.
     */
    private static final int TEXTURE_COMPONENTS = 2;

    /**
     * Number of integers of the header of a staged primitive: type and key, and number of corners.
     */
    private static final int HEADER_INTS = 2;

    /**
     * Number of bits that the type takes in the first integer of a header.
     */
    private static final int TYPE_BITS = 2;

    /**
     * Mask of the type in the first integer of a header.
     */
    private static final int TYPE_MASK = (1 << TYPE_BITS) - 1;

    /**
     * Maximum number of integers of the blocks in memory, for each type of primitive.
     */
    private final long maxBufferedInts;

    /**
     * Identifier of each key.
     */
    private final Map<K, Integer> keyIds = new HashMap<>();

    /**
     * Keys, by identifier.
     */
    private final List<K> keys = new ArrayList<>();

    /**
     * Named attributes of the mesh being filled, in order of declaration.
     */
    private final Map<String, Array> attributes = new LinkedHashMap<>();

    /**
     * Name of the mesh being filled.
     */
    private String name;

    /**
     * Number of integers of each corner of the mesh being filled, or 0 if there is no mesh.
     */
    private int cornerInts;

    /**
     * Positions of the mesh being filled.
     */
    private Array positions;

    /**
     * Normals of the mesh being filled.
     */
    private Array normals;

    /**
     * Texture coordinates of the mesh being filled.
     */
    private Array textureCoordinates;

    /**
     * Colors of the mesh being filled.
     */
    private Array colors;

    /**
     * Staging of the primitives, as they come.
     */
    private ChunkStaging polygons;

    /**
     * Number of integers staged in {@link #polygons}.
     */
    private long polygonInts;

    /**
     * Constructor.
     *
     * @param maxBufferedInts limit of the memory of the blocks of primitives of each type, in integers of 4 bytes.
     * @throws IllegalArgumentException if the limit is not positive.
     */
    public MeshStager(final long maxBufferedInts) {
        if (maxBufferedInts <= 0) {
            throw new IllegalArgumentException("the limit of memory must be positive");
        }
        this.maxBufferedInts = maxBufferedInts;
    }

    /**
     * Deletes the files of the mesh that is being filled, if any. It can be called any number of times.
     */
    @Override
    public void close() {
        for (final var array : allArrays()) {
            array.staging.close();
        }
        if (polygons != null) {
            polygons.close();
        }
        release();
    }

    /**
     * Starts a mesh. A mesh that was being filled is discarded and its files deleted.
     *
     * @param newName       name of the mesh, or {@code null}.
     * @param newCornerInts number of integers of each corner of the primitives: the index of the position, and then the
     *                      indices of the arrays that are indexed by corner. From 1 to
     *                      {@link #MAX_CORNER_INTS}.
     * @throws IllegalArgumentException if the number of integers is not valid.
     * @throws IOException              if a temporary file cannot be created.
     */
    public void beginMesh(final String newName, final int newCornerInts) throws IOException {
        if (newCornerInts < 1 || newCornerInts > MAX_CORNER_INTS) {
            throw new IllegalArgumentException("the number of integers of a corner must be from 1 to "
                    + MAX_CORNER_INTS);
        }
        close();
        try {
            positions = newArray(ArrayKind.POSITIONS, null, POSITION_COMPONENTS, StagedMesh.BY_VERTEX);
            polygons = new ChunkStaging();
            polygons.begin();
        } catch (final IOException | RuntimeException e) {
            close();
            throw e;
        }
        this.name = newName;
        this.cornerInts = newCornerInts;
    }

    /**
     * Declares the normals of the mesh.
     *
     * @param slot slot of the index of the normals in a corner: {@link StagedMesh#BY_VERTEX} if they are indexed by
     *             the position.
     * @throws IllegalStateException    if there is no mesh, the normals were declared or have elements.
     * @throws IllegalArgumentException if the slot is not valid.
     * @throws IOException              if a temporary file cannot be created.
     */
    public void useNormals(final int slot) throws IOException {
        checkDeclarable(normals, slot);
        normals = newArray(ArrayKind.NORMALS, null, NORMAL_COMPONENTS, slot);
    }

    /**
     * Declares the texture coordinates of the mesh.
     *
     * @param slot slot of the index of the texture coordinates in a corner.
     * @throws IllegalStateException    if there is no mesh, the coordinates were declared or have elements.
     * @throws IllegalArgumentException if the slot is not valid.
     * @throws IOException              if a temporary file cannot be created.
     */
    public void useTextureCoordinates(final int slot) throws IOException {
        checkDeclarable(textureCoordinates, slot);
        textureCoordinates = newArray(ArrayKind.TEXTURE_COORDINATES, null, TEXTURE_COMPONENTS, slot);
    }

    /**
     * Declares the colors of the mesh, 8 bits for each component.
     *
     * @param components number of components, 3 or 4.
     * @param slot       slot of the index of the colors in a corner.
     * @throws IllegalStateException    if there is no mesh, the colors were declared or have elements.
     * @throws IllegalArgumentException if the slot or the number of components are not valid.
     * @throws IOException              if a temporary file cannot be created.
     */
    public void useColors(final int components, final int slot) throws IOException {
        if (components != RGB_COMPONENTS && components != RGBA_COMPONENTS) {
            throw new IllegalArgumentException("colors have 3 or 4 components");
        }
        checkDeclarable(colors, slot);
        colors = newArray(ArrayKind.COLORS, null, components, slot);
    }

    /**
     * Declares a named attribute of floats.
     *
     * @param attributeName name of the attribute.
     * @param components    number of components of each element, at least 1.
     * @param slot          slot of the index of the attribute in a corner.
     * @throws IllegalStateException    if there is no mesh, or the attribute was declared.
     * @throws IllegalArgumentException if the slot or the number of components are not valid.
     * @throws IOException              if a temporary file cannot be created.
     */
    public void useAttribute(final String attributeName, final int components, final int slot) throws IOException {
        if (components < 1) {
            throw new IllegalArgumentException("an attribute has at least 1 component");
        }
        checkDeclarable(attributes.get(attributeName), slot);
        attributes.put(attributeName, newArray(ArrayKind.ATTRIBUTE, attributeName, components, slot));
    }

    /**
     * Adds a position.
     *
     * @param x x coordinate.
     * @param y y coordinate.
     * @param z z coordinate.
     * @throws IllegalStateException if there is no mesh.
     * @throws IOException           if an I/O error occurs.
     */
    public void addPosition(final float x, final float y, final float z) throws IOException {
        checkMesh();
        final var staging = positions.staging;
        staging.putFloat(x);
        staging.putFloat(y);
        staging.putFloat(z);
        positions.count++;
    }

    /**
     * Adds a normal.
     *
     * @param x x component.
     * @param y y component.
     * @param z z component.
     * @throws IllegalStateException if the normals were not declared.
     * @throws IOException           if an I/O error occurs.
     */
    public void addNormal(final float x, final float y, final float z) throws IOException {
        checkDeclared(normals);
        normals.staging.putFloat(x);
        normals.staging.putFloat(y);
        normals.staging.putFloat(z);
        normals.count++;
    }

    /**
     * Adds a texture coordinate.
     *
     * @param u u coordinate.
     * @param v v coordinate.
     * @throws IllegalStateException if the texture coordinates were not declared.
     * @throws IOException           if an I/O error occurs.
     */
    public void addTextureCoordinate(final float u, final float v) throws IOException {
        checkDeclared(textureCoordinates);
        textureCoordinates.staging.putFloat(u);
        textureCoordinates.staging.putFloat(v);
        textureCoordinates.count++;
    }

    /**
     * Adds a color.
     *
     * @param red   red, 0 to 255.
     * @param green green, 0 to 255.
     * @param blue  blue, 0 to 255.
     * @param alpha alpha, 0 to 255; ignored when the colors have 3 components.
     * @throws IllegalStateException if the colors were not declared.
     * @throws IOException           if an I/O error occurs.
     */
    public void addColor(final int red, final int green, final int blue, final int alpha) throws IOException {
        checkDeclared(colors);
        colors.staging.putByte(red);
        colors.staging.putByte(green);
        colors.staging.putByte(blue);
        if (colors.components == RGBA_COMPONENTS) {
            colors.staging.putByte(alpha);
        }
        colors.count++;
    }

    /**
     * Adds an element of a named attribute.
     *
     * @param attributeName name of the attribute.
     * @param values        values, at least as many as the components of the attribute.
     * @throws IllegalStateException    if the attribute was not declared.
     * @throws IllegalArgumentException if there are too few values.
     * @throws IOException              if an I/O error occurs.
     */
    public void addAttribute(final String attributeName, final float[] values) throws IOException {
        final var attribute = attributes.get(attributeName);
        checkDeclared(attribute);
        if (values.length < attribute.components) {
            throw new IllegalArgumentException("too few values for the attribute " + attributeName);
        }
        for (var i = 0; i < attribute.components; i++) {
            attribute.staging.putFloat(values[i]);
        }
        attribute.count++;
    }

    /**
     * Gets the memory of the blocks that hold values of the mesh being filled that have not been written yet. It
     * lets a reader that fills many meshes at once share one limit among all of them.
     *
     * @return number of bytes, 0 if there is no mesh.
     */
    public int bufferedBytes() {
        var result = polygons == null ? 0 : polygons.bufferLength();
        for (final var array : allArrays()) {
            result += array.staging.bufferLength();
        }
        return result;
    }

    /**
     * Writes the buffered values of the mesh being filled and releases their memory. The mesh can still be filled
     * afterwards.
     *
     * @throws IOException if an I/O error occurs.
     */
    public void releaseBuffers() throws IOException {
        if (polygons != null) {
            polygons.releaseBuffer();
        }
        for (final var array : allArrays()) {
            array.staging.releaseBuffer();
        }
    }

    /**
     * Stages a polygon of at least 3 corners. It is triangulated by {@link #endMesh()}.
     *
     * @param key     key of the group, such as the material.
     * @param corners indices of the corners: {@link #beginMesh(String, int) cornerInts} for each corner.
     * @param count   number of corners.
     * @throws IllegalStateException    if there is no mesh.
     * @throws IllegalArgumentException if there are fewer than 3 corners, or the array is too short.
     * @throws IOException              if an I/O error occurs.
     */
    public void addPolygon(final K key, final int[] corners, final int count) throws IOException {
        if (count < PrimitiveType.TRIANGLE.getCorners()) {
            throw new IllegalArgumentException("a polygon has at least 3 corners");
        }
        stage(PrimitiveType.TRIANGLE, key, corners, count);
    }

    /**
     * Stages a line.
     *
     * @param key     key of the group, such as the material.
     * @param corners indices of its 2 corners: {@link #beginMesh(String, int) cornerInts} for each corner.
     * @throws IllegalStateException    if there is no mesh.
     * @throws IllegalArgumentException if the array is too short.
     * @throws IOException              if an I/O error occurs.
     */
    public void addLine(final K key, final int[] corners) throws IOException {
        stage(PrimitiveType.LINE, key, corners, PrimitiveType.LINE.getCorners());
    }

    /**
     * Stages a point.
     *
     * @param key     key of the group, such as the material.
     * @param corners indices of its corner: {@link #beginMesh(String, int) cornerInts} integers.
     * @throws IllegalStateException    if there is no mesh.
     * @throws IllegalArgumentException if the array is too short.
     * @throws IOException              if an I/O error occurs.
     */
    public void addPoint(final K key, final int[] corners) throws IOException {
        stage(PrimitiveType.POINT, key, corners, PrimitiveType.POINT.getCorners());
    }

    /**
     * Finishes the mesh: checks the indices, triangulates the polygons and distributes the primitives. The stager
     * has no mesh afterwards, and the files belong to the returned mesh, unless this method fails, in which case
     * they are deleted.
     *
     * @return the staged mesh, which the caller must close.
     * @throws IllegalStateException if there is no mesh.
     * @throws GeometryDataException if an index is negative or not lower than the number of elements of its array.
     * @throws IOException           if an I/O error occurs.
     */
    public StagedMesh<K> endMesh() throws IOException, GeometryDataException {
        checkMesh();
        try {
            final var mesh = finishMesh();
            release();
            return mesh;
        } catch (final IOException | GeometryDataException | RuntimeException e) {
            close();
            throw e;
        }
    }

    /**
     * Forgets the mesh being filled without deleting its files.
     */
    private void release() {
        positions = null;
        normals = null;
        textureCoordinates = null;
        colors = null;
        polygons = null;
        attributes.clear();
        keys.clear();
        keyIds.clear();
        polygonInts = 0;
        cornerInts = 0;
        name = null;
    }

    /**
     * Creates an array with its staging started.
     *
     * @param kind       kind.
     * @param arrayName  name, or {@code null}.
     * @param components number of components.
     * @param slot       slot.
     * @return the array.
     * @throws IOException if the staging cannot be created.
     */
    private static Array newArray(final ArrayKind kind, final String arrayName, final int components,
                                  final int slot) throws IOException {
        final var array = new Array(kind, arrayName, components, slot);
        array.staging.begin();
        return array;
    }

    /**
     * Gets all the arrays of the mesh being filled.
     *
     * @return arrays.
     */
    private List<Array> allArrays() {
        final var result = new ArrayList<Array>(4 + attributes.size());
        for (final var array : new Array[]{positions, normals, textureCoordinates, colors}) {
            if (array != null) {
                result.add(array);
            }
        }
        result.addAll(attributes.values());
        return result;
    }

    /**
     * Checks that there is a mesh.
     */
    private void checkMesh() {
        if (positions == null) {
            throw new IllegalStateException("there is no mesh: call beginMesh");
        }
    }

    /**
     * Checks that an array can be declared.
     *
     * @param existing array that is already declared, or {@code null}.
     * @param slot     slot.
     */
    private void checkDeclarable(final Array existing, final int slot) {
        checkMesh();
        if (existing != null) {
            throw new IllegalStateException("the array was already declared");
        }
        if (slot < 0 || slot >= cornerInts) {
            throw new IllegalArgumentException("the slot must be from 0 to " + (cornerInts - 1));
        }
    }

    /**
     * Checks that an array was declared.
     *
     * @param array array, or {@code null}.
     */
    private void checkDeclared(final Array array) {
        checkMesh();
        if (array == null) {
            throw new IllegalStateException("the array was not declared");
        }
    }

    /**
     * Stages a primitive.
     *
     * @param type    type.
     * @param key     key.
     * @param corners indices of the corners.
     * @param count   number of corners.
     * @throws IOException if an I/O error occurs.
     */
    private void stage(final PrimitiveType type, final K key, final int[] corners, final int count)
            throws IOException {
        checkMesh();
        final var length = count * cornerInts;
        if (corners.length < length) {
            throw new IllegalArgumentException("too few indices for the corners");
        }
        var id = keyIds.get(key);
        if (id == null) {
            id = keys.size();
            keys.add(key);
            keyIds.put(key, id);
        }
        polygons.putInt((id << TYPE_BITS) | type.ordinal());
        polygons.putInt(count);
        for (var i = 0; i < length; i++) {
            polygons.putInt(corners[i]);
        }
        polygonInts += HEADER_INTS + length;
    }

    /**
     * Does the work of {@link #endMesh()}.
     *
     * @return the mesh.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if an index is not valid.
     */
    private StagedMesh<K> finishMesh() throws IOException, GeometryDataException {
        for (final var array : allArrays()) {
            array.staging.end();
        }
        polygons.end();
        final var output = new ChunkStaging();
        try {
            output.begin();
            final var groups = distribute(output);
            output.end();
            polygons.close();
            return new StagedMesh<>(name, cornerInts, stagedArrays(), output, groups);
        } catch (final IOException | GeometryDataException | RuntimeException e) {
            output.close();
            throw e;
        }
    }

    /**
     * Reads the staged primitives, checks them, and writes triangles, lines and points by key.
     *
     * @param output staging of the result.
     * @return groups of primitives.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if an index is not valid.
     */
    private List<PrimitiveGroup<K>> distribute(final ChunkStaging output) throws IOException, GeometryDataException {
        final var types = PrimitiveType.values();
        final var blocks = new ArrayList<TriangleBlocks<Integer>>(types.length);
        for (final var type : types) {
            blocks.add(new TriangleBlocks<>(output, type.getCorners() * cornerInts, maxBufferedInts));
        }
        final var limits = limits();
        if (polygonInts > 0) {
            final var reader = new PolygonReader();
            final var cache = new CoordinatesCache();
            final var triangulator = new PolygonTriangulator();
            var current = new int[0];
            var coordinates = new float[0];
            var triangles = new int[0];
            var triangle = new int[PrimitiveType.TRIANGLE.getCorners() * cornerInts];
            var primitive = 0L;
            while (reader.hasMore()) {
                final var header = reader.next();
                final var count = reader.next();
                final var type = types[header & TYPE_MASK];
                final var id = header >>> TYPE_BITS;
                final var length = count * cornerInts;
                if (current.length < length) {
                    current = new int[length];
                }
                reader.read(current, length);
                check(current, count, limits, primitive);
                primitive++;
                final var block = blocks.get(type.ordinal());
                if (type != PrimitiveType.TRIANGLE || count == PrimitiveType.TRIANGLE.getCorners()) {
                    block.add(id, current);
                    continue;
                }
                if (coordinates.length < count * POSITION_COMPONENTS) {
                    coordinates = new float[count * POSITION_COMPONENTS];
                    triangles = new int[(count - 2) * PrimitiveType.TRIANGLE.getCorners()];
                }
                for (var i = 0; i < count; i++) {
                    cache.read(current[i * cornerInts], coordinates, i * POSITION_COMPONENTS);
                }
                final var n = triangulator.triangulate(coordinates, count, triangles);
                for (var t = 0; t < n; t++) {
                    for (var c = 0; c < PrimitiveType.TRIANGLE.getCorners(); c++) {
                        System.arraycopy(current, triangles[t * PrimitiveType.TRIANGLE.getCorners() + c] * cornerInts,
                                triangle, c * cornerInts, cornerInts);
                    }
                    block.add(id, triangle);
                }
            }
            cache.close();
        }
        final var result = new ArrayList<PrimitiveGroup<K>>();
        for (var i = types.length - 1; i >= 0; i--) {
            for (final var group : blocks.get(i).finish()) {
                result.add(new PrimitiveGroup<>(types[i], keys.get(group.key()), group.positions(), group.counts()));
            }
        }
        return result;
    }

    /**
     * Gets the number of elements that the index of each slot of a corner must be lower than.
     *
     * @return limits by slot.
     */
    private long[] limits() {
        final var result = new long[cornerInts];
        Arrays.fill(result, Long.MAX_VALUE);
        for (final var array : allArrays()) {
            result[array.slot] = Math.min(result[array.slot], array.count);
        }
        return result;
    }

    /**
     * Checks the indices of a primitive.
     *
     * @param indices   indices of its corners.
     * @param count     number of corners.
     * @param limits    limit of each slot.
     * @param primitive number of the primitive, for the message.
     * @throws GeometryDataException if an index is not valid.
     */
    private void check(final int[] indices, final int count, final long[] limits, final long primitive)
            throws GeometryDataException {
        for (var corner = 0; corner < count; corner++) {
            for (var slot = 0; slot < cornerInts; slot++) {
                final var index = indices[corner * cornerInts + slot];
                if (index < 0 || index >= limits[slot]) {
                    throw new GeometryDataException("Index " + index + " out of range (" + limits[slot]
                            + " elements) in corner " + corner + " of primitive " + primitive);
                }
            }
        }
    }

    /**
     * Gets the immutable description of all the arrays.
     *
     * @return descriptions.
     */
    private List<StagedArray> stagedArrays() {
        final var result = new ArrayList<StagedArray>();
        for (final var array : allArrays()) {
            result.add(new StagedArray(array.kind, array.name, array.staging, 0, array.count, array.components,
                    array.slot));
        }
        return result;
    }

    /**
     * Array being filled.
     */
    private static final class Array {

        /**
         * Kind.
         */
        private final ArrayKind kind;

        /**
         * Name, or {@code null}.
         */
        private final String name;

        /**
         * Number of components of each element.
         */
        private final int components;

        /**
         * Slot of its index in a corner.
         */
        private final int slot;

        /**
         * Staging of the values.
         */
        private final ChunkStaging staging = new ChunkStaging();

        /**
         * Number of elements.
         */
        private long count;

        /**
         * Constructor.
         *
         * @param kind       kind.
         * @param name       name, or {@code null}.
         * @param components number of components.
         * @param slot       slot.
         */
        private Array(final ArrayKind kind, final String name, final int components, final int slot) {
            this.kind = kind;
            this.name = name;
            this.components = components;
            this.slot = slot;
        }
    }

    /**
     * Sequential reader of the staged primitives, by windows.
     */
    private final class PolygonReader {

        /**
         * Window of integers.
         */
        private int[] window = new int[0];

        /**
         * Position in the window.
         */
        private int cursor;

        /**
         * Number of integers that were read from the staging.
         */
        private long consumed;

        /**
         * Constructor.
         *
         * @throws IOException if the staging cannot be opened.
         */
        private PolygonReader() throws IOException {
            polygons.openFileAccess();
        }

        /**
         * Gets whether there are more integers.
         *
         * @return true if there are more.
         */
        private boolean hasMore() {
            return cursor < window.length || consumed < polygonInts;
        }

        /**
         * Reads the next integer.
         *
         * @return the integer.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the staging is shorter than expected.
         */
        private int next() throws IOException, GeometryDataException {
            if (cursor == window.length) {
                final var n = (int) Math.min(WINDOW_INTS, polygonInts - consumed);
                window = polygons.readInts(consumed * Integer.BYTES, Integer.BYTES, n);
                consumed += n;
                cursor = 0;
            }
            return window[cursor++];
        }

        /**
         * Reads several integers.
         *
         * @param target array where they are written.
         * @param length number of integers.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the staging is shorter than expected.
         */
        private void read(final int[] target, final int length) throws IOException, GeometryDataException {
            for (var i = 0; i < length; i++) {
                target[i] = next();
            }
        }
    }

    /**
     * Map of blocks of positions by number, in access order, that evicts the least recently used one when it has more
     * than {@link #CACHE_MAX_BLOCKS}.
     */
    private static final class BlockMap extends LinkedHashMap<Integer, float[]> {

        /**
         * Serial version.
         */
        private static final long serialVersionUID = 1L;

        /**
         * Load factor of the map.
         */
        private static final float LOAD_FACTOR = 0.75f;

        /**
         * Constructor, with access order so that the least recently used block is evicted.
         */
        BlockMap() {
            super(CACHE_MAX_BLOCKS * 2, LOAD_FACTOR, true);
        }

        @Override
        protected boolean removeEldestEntry(final Map.Entry<Integer, float[]> eldest) {
            return size() > CACHE_MAX_BLOCKS;
        }
    }

    /**
     * Cache of blocks of positions, with a maximum size, so that polygons can be triangulated whatever the order of
     * their vertices without reading the whole file.
     */
    private final class CoordinatesCache {

        /**
         * Blocks by number, from the least to the most recently used.
         */
        private final BlockMap blocks = new BlockMap();

        /**
         * Whether the file access to the positions is open.
         */
        private boolean open;

        /**
         * Reads a position.
         *
         * @param index  index of the position, already checked.
         * @param target array where x, y and z are written.
         * @param offset position of x in the array.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the file is shorter than expected.
         */
        private void read(final int index, final float[] target, final int offset)
                throws IOException, GeometryDataException {
            final var number = index / CACHE_BLOCK_VERTICES;
            var block = blocks.get(number);
            if (block == null) {
                if (!open) {
                    positions.staging.openFileAccess();
                    open = true;
                }
                final var first = (long) number * CACHE_BLOCK_VERTICES;
                final var n = (int) Math.min(CACHE_BLOCK_VERTICES, positions.count - first);
                block = positions.staging.readFloats(first * POSITION_COMPONENTS * Float.BYTES,
                        n * POSITION_COMPONENTS);
                blocks.put(number, block);
            }
            System.arraycopy(block, (index - number * CACHE_BLOCK_VERTICES) * POSITION_COMPONENTS, target, offset,
                    POSITION_COMPONENTS);
        }

        /**
         * Releases the cache and the file access.
         */
        private void close() {
            blocks.clear();
            if (open) {
                positions.staging.closeFileAccess();
                open = false;
            }
        }
    }
}
