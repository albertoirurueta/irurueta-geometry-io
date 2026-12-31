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
package com.irurueta.geometry.io.internal.usd;

import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.PrimitiveType;
import com.irurueta.geometry.io.internal.core.ChunkArrays;
import com.irurueta.geometry.io.internal.core.ChunkStaging;
import com.irurueta.geometry.io.internal.core.MeshStager;
import com.irurueta.geometry.io.internal.core.StagedGather;
import com.irurueta.geometry.io.internal.core.StagedMesh;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;

/**
 * Stages again, as polygons, lines and points, a prim of a {@link USDAModel} that has a
 * {@linkplain USDAModel.Primitive#topology() general topology}, or that is deformed, so that its chunks can be built
 * from a {@link StagedMesh} whose groups have the path of their material as key.
 * <p>
 * Each corner of a primitive has the index of its point, then the number of the corner if a {@code faceVarying} array
 * has no indices, then the number of the face or segment if a {@code uniform} array has none, and then one index for
 * each indexed {@code faceVarying} or {@code uniform} array. The arrays of the layer are borrowed, not copied, except
 * the indexed {@code vertex} ones, which are written once with one element for each point. Constant arrays use
 * {@link StagedMesh#CONSTANT}.
 * <p>
 * The faces of left-handed meshes are made right-handed: the first corner stays and the others are reversed, with all
 * their indices. Normals are not changed. Faces with fewer than 3 corners are skipped, but their corners are counted.
 * <p>
 * The counts and the indices are read in parallel through windows of bounded size, so memory depends on the size of the
 * largest face and not on the size of the mesh.
 */
public final class USDAMeshStager {

    /**
     * Number of integers, and of points of an expanded array, that are read at once.
     */
    private static final int BLOCK = 8192;

    /**
     * Shift that gives the limit of the memory of the blocks of primitives of each type, in integers.
     */
    private static final int BUFFER_SHIFT = 22;

    /**
     * Limit of the memory of the blocks of primitives of each type, in integers.
     */
    private static final long MAX_BUFFERED_INTS = 1L << BUFFER_SHIFT;

    /**
     * Number of corners of the smallest face that has triangles.
     */
    private static final int MIN_FACE_CORNERS = 3;

    /**
     * Number of points of a segment.
     */
    private static final int SEGMENT_POINTS = 2;

    /**
     * Staging of the layer.
     */
    private final ChunkStaging staging;

    /**
     * Prim that is staged.
     */
    private final USDAModel.Primitive primitive;

    /**
     * Topology of the prim.
     */
    private final USDAModel.Topology topology;

    /**
     * Arrays of the prim but its points.
     */
    private final List<Field> fields;

    /**
     * What gives each integer of a corner after the index of the point.
     */
    private final List<Source> sources = new ArrayList<>();

    /**
     * Constructor.
     *
     * @param model     model of the layer.
     * @param primitive prim of the model.
     */
    private USDAMeshStager(final USDAModel model, final USDAModel.Primitive primitive) {
        staging = model.getStaging();
        this.primitive = primitive;
        topology = primitive.topology() != null ? primitive.topology() : directTopologyOf(primitive);
        fields = fieldsOf(primitive);
    }

    /**
     * Stages a prim.
     * <p>
     * The returned mesh borrows arrays of the staging of the model, so the model must stay open while the mesh is read.
     * Closing the mesh deletes its temporary files and not the one of the model. No other temporary file remains, and
     * none if this method fails. The file access of the staging of the model is closed when this method returns.
     *
     * @param model     model of the layer.
     * @param primitive prim of the model with a general topology.
     * @return mesh named as the prim, which the caller must close. The key of each group is the path of its material,
     * or {@code null}. It has no groups if the prim is a mesh without faces of 3 or more corners.
     * @throws IllegalArgumentException if the prim has no general topology.
     * @throws IOException              if an I/O error occurs.
     * @throws GeometryDataException    if a corner needs too many indices, a point, corner or face cannot be numbered
     *                                  with an {@code int}, a face has too many corners, or the data is not valid. The
     *                                  message tells the path of the prim.
     */
    public static StagedMesh<String> stage(final USDAModel model, final USDAModel.Primitive primitive)
            throws IOException, GeometryDataException {
        if (primitive.topology() == null) {
            throw new IllegalArgumentException("the prim has no general topology: " + primitive.path());
        }
        return stageAny(model, primitive);
    }

    /**
     * Stages a prim, whether it has a general topology or not, as a deformed prim needs: its chunks can only be built
     * from a {@link StagedMesh}. Apart from that it behaves as {@link #stage(USDAModel, USDAModel.Primitive)}.
     *
     * @param model     model of the layer.
     * @param primitive prim of the model.
     * @return mesh named as the prim, which the caller must close.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the prim cannot be staged. The message tells the path of the prim.
     */
    public static StagedMesh<String> stageAny(final USDAModel model, final USDAModel.Primitive primitive)
            throws IOException, GeometryDataException {
        try {
            return new USDAMeshStager(model, primitive).run();
        } catch (final GeometryDataException e) {
            throw new GeometryDataException("Prim " + primitive.path() + ": " + e.getMessage(), e);
        }
    }

    /**
     * Stages the prim.
     *
     * @return the mesh.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the prim cannot be staged.
     */
    private StagedMesh<String> run() throws IOException, GeometryDataException {
        final var slots = assignSlots();
        final var cornerInts = sources.size() + 1;
        checkLimits(cornerInts);
        try (var stager = new MeshStager<String>(MAX_BUFFERED_INTS)) {
            final var points = primitive.points();
            stager.beginMesh(primitive.name(), cornerInts, staging, points.offset(), points.elements());
            try {
                staging.openFileAccess();
                for (var i = 0; i < slots.length; i++) {
                    declare(stager, fields.get(i), slots[i]);
                }
                stagePrimitives(stager, cornerInts);
            } finally {
                staging.closeFileAccess();
            }
            return stager.endMesh();
        }
    }

    /**
     * Gives to each array the integer of a corner that is its index, and fills {@link #sources}.
     *
     * @return slot of each array of {@link #fields}.
     */
    private int[] assignSlots() {
        final var result = new int[fields.size()];
        // slots shared by the arrays without indices; 0 while there is none
        var cornerSlot = 0;
        var faceSlot = 0;
        for (var i = 0; i < result.length; i++) {
            final var array = fields.get(i).array();
            final var indices = array.indices();
            final var perFace = array.interpolation() == USDAModel.Interpolation.UNIFORM;
            if (array.constant()) {
                result[i] = StagedMesh.CONSTANT;
            } else if (array.interpolation() == USDAModel.Interpolation.VERTEX) {
                result[i] = StagedMesh.BY_VERTEX;
            } else if (indices != null) {
                sources.add(new Source(perFace, new IntWindow(indices.offset(), indices.count())));
                result[i] = sources.size();
            } else {
                var slot = perFace ? faceSlot : cornerSlot;
                if (slot == 0) {
                    sources.add(new Source(perFace, null));
                    slot = sources.size();
                }
                if (perFace) {
                    faceSlot = slot;
                } else {
                    cornerSlot = slot;
                }
                result[i] = slot;
            }
        }
        return result;
    }

    /**
     * Checks that the integers of the corners can be staged.
     *
     * @param cornerInts number of integers of each corner.
     * @throws GeometryDataException if there are too many, or a number does not fit in an {@code int}.
     */
    private void checkLimits(final int cornerInts) throws GeometryDataException {
        if (cornerInts > MeshStager.MAX_CORNER_INTS) {
            throw new GeometryDataException("Each corner needs " + cornerInts + " indices and the limit is "
                    + MeshStager.MAX_CORNER_INTS);
        }
        if (primitive.type() != PrimitiveType.TRIANGLES) {
            checkNumbers(topology.corners(), "points");
        }
        for (final var source : sources) {
            if (source.indices() == null) {
                checkNumbers(source.perFace() ? topology.faces() : topology.corners(),
                        source.perFace() ? "faces" : "corners");
            }
        }
    }

    /**
     * Declares an array of the prim in the stager.
     *
     * @param stager stager.
     * @param field  array.
     * @param slot   integer of a corner that is its index.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the data cannot be read.
     */
    private void declare(final MeshStager<String> stager, final Field field, final int slot)
            throws IOException, GeometryDataException {
        final var array = field.array();
        if (slot == StagedMesh.BY_VERTEX && array.indices() != null) {
            expand(stager, field);
            return;
        }
        final var offset = array.offset();
        final var count = array.elements();
        switch (field.kind()) {
            case NORMALS -> stager.borrowNormals(staging, offset, count, slot);
            case TEXTURE_COORDINATES -> stager.borrowTextureCoordinates(staging, offset, count, slot);
            case SECOND_TEXTURE_COORDINATES -> stager.borrowSecondTextureCoordinates(staging, offset, count, slot);
            case COLORS -> stager.borrowFloatColors(staging, offset, count, slot);
            case OPACITIES -> stager.borrowOpacities(staging, offset, count, slot);
            default -> stager.borrowAttribute(field.name(), array.components(), staging, offset, count, slot);
        }
    }

    /**
     * Writes an indexed array of one element for each point without its indices, a block of points at a time.
     *
     * @param stager stager.
     * @param field  array.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the data cannot be read.
     */
    private void expand(final MeshStager<String> stager, final Field field)
            throws IOException, GeometryDataException {
        final var array = field.array();
        final var components = array.components();
        switch (field.kind()) {
            case NORMALS -> stager.useNormals(StagedMesh.BY_VERTEX);
            case TEXTURE_COORDINATES -> stager.useTextureCoordinates(StagedMesh.BY_VERTEX);
            case SECOND_TEXTURE_COORDINATES -> stager.useSecondTextureCoordinates(StagedMesh.BY_VERTEX);
            case COLORS -> stager.useFloatColors(StagedMesh.BY_VERTEX);
            case OPACITIES -> stager.useOpacities(StagedMesh.BY_VERTEX);
            default -> stager.useAttribute(field.name(), components, StagedMesh.BY_VERTEX);
        }
        final var indices = array.indices();
        final var values = new float[BLOCK * components];
        final var element = new float[components];
        var done = 0L;
        while (done < indices.count()) {
            final var n = (int) Math.min(BLOCK, indices.count() - done);
            final var elements = staging.readInts(indices.offset() + done * Integer.BYTES, Integer.BYTES, n);
            StagedGather.gather(array.offset(), elements, n, components * Float.BYTES, components,
                    staging::readFloats, values);
            for (var i = 0; i < n; i++) {
                System.arraycopy(values, i * components, element, 0, components);
                add(stager, field, element);
            }
            done += n;
        }
    }

    /**
     * Stages the faces, segments or points of the prim.
     *
     * @param stager     stager.
     * @param cornerInts number of integers of each corner.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the data cannot be read, or a face has too many corners.
     */
    private void stagePrimitives(final MeshStager<String> stager, final int cornerInts)
            throws IOException, GeometryDataException {
        final var type = primitive.type();
        final var mesh = type == PrimitiveType.TRIANGLES;
        // a mesh without general topology has no counts: all its faces are triangles
        final var counts = mesh && topology.countsOffset() >= 0
                ? new IntWindow(topology.countsOffset(), topology.faces()) : null;
        final var points = mesh ? new IntWindow(primitive.indices().offset(), primitive.indices().count()) : null;
        final var primitives = type == PrimitiveType.POINTS ? topology.corners() : topology.faces();
        final var faceValues = new int[sources.size()];
        var corners = new int[SEGMENT_POINTS * cornerInts];
        var corner = 0L;
        try (var subsets = subsets()) {
            for (var face = 0L; face < primitives; face++) {
                final var count = switch (type) {
                    case TRIANGLES -> counts != null ? counts.next() : MIN_FACE_CORNERS;
                    case LINES -> SEGMENT_POINTS;
                    case POINTS -> 1;
                };
                for (var s = 0; s < faceValues.length; s++) {
                    final var source = sources.get(s);
                    if (source.perFace()) {
                        faceValues[s] = source.value(face);
                    }
                }
                if (mesh && count < MIN_FACE_CORNERS) {
                    skipFace(points, count);
                    corner += count;
                    continue;
                }
                final var length = (long) count * cornerInts;
                if (length > corners.length) {
                    corners = new int[checkLength(length)];
                }
                for (var k = 0; k < count; k++) {
                    final var reversed = topology.leftHanded() && k > 0;
                    final var at = (reversed ? count - k : k) * cornerInts;
                    corners[at] = mesh ? points.next() : (int) corner;
                    for (var s = 0; s < faceValues.length; s++) {
                        final var source = sources.get(s);
                        corners[at + s + 1] = source.perFace() ? faceValues[s] : source.value(corner);
                    }
                    corner++;
                }
                final var subset = subsets.subsetOf(face);
                final var material = subset == USDAFaceSubsets.NONE
                        ? primitive.materialPath() : topology.subsets().get(subset).materialPath();
                switch (type) {
                    case TRIANGLES -> stager.addPolygon(material, corners, count);
                    case LINES -> stager.addLine(material, corners);
                    default -> stager.addPoint(material, corners);
                }
            }
        }
    }

    /**
     * Creates what gives the subset of each face.
     *
     * @return the subsets of the faces.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the indices of the subsets cannot be read.
     */
    private USDAFaceSubsets subsets() throws IOException, GeometryDataException {
        final var list = topology.subsets().stream()
                .map(subset -> new USDAFaceSubsets.Subset(subset.offset(), subset.count(), subset.ascending()))
                .toList();
        return new USDAFaceSubsets(staging, list);
    }

    /**
     * Passes over the indices of the corners of a face that has no triangles.
     *
     * @param points indices of the points of the corners.
     * @param count  number of corners.
     */
    private void skipFace(final IntWindow points, final int count) {
        points.skip(count);
        for (final var source : sources) {
            if (!source.perFace() && source.indices() != null) {
                source.indices().skip(count);
            }
        }
    }

    /**
     * Adds an element of an expanded array.
     *
     * @param stager stager.
     * @param field  array.
     * @param values values of the element.
     * @throws IOException if an I/O error occurs.
     */
    private static void add(final MeshStager<String> stager, final Field field, final float[] values)
            throws IOException {
        switch (field.kind()) {
            case NORMALS -> stager.addNormal(values[0], values[1], values[2]);
            case TEXTURE_COORDINATES -> stager.addTextureCoordinate(values[0], values[1]);
            case SECOND_TEXTURE_COORDINATES -> stager.addSecondTextureCoordinate(values[0], values[1]);
            case COLORS -> stager.addFloatColor(values[0], values[1], values[2]);
            case OPACITIES -> stager.addOpacity(values[0]);
            default -> stager.addAttribute(field.name(), values);
        }
    }

    /**
     * Describes the topology of a prim whose arrays can be turned into chunks directly: a mesh of right-handed
     * triangles, segments or points, without subsets.
     *
     * @param primitive prim without general topology.
     * @return its topology, without counts.
     */
    private static USDAModel.Topology directTopologyOf(final USDAModel.Primitive primitive) {
        final var vertices = primitive.vertexCount();
        return switch (primitive.type()) {
            case TRIANGLES -> {
                final var corners = primitive.indices() != null ? primitive.indices().count() : 0;
                final var faces = corners / MIN_FACE_CORNERS;
                yield new USDAModel.Topology(-1, faces, corners, faces, false, List.of());
            }
            case LINES -> new USDAModel.Topology(-1, vertices / SEGMENT_POINTS, vertices, 0, false, List.of());
            case POINTS -> new USDAModel.Topology(-1, 0, vertices, 0, false, List.of());
        };
    }

    /**
     * Gets the arrays of a prim but its points. Of extra attributes with the same name, only the last one is kept.
     *
     * @param primitive prim.
     * @return the arrays that the prim has.
     */
    private static List<Field> fieldsOf(final USDAModel.Primitive primitive) {
        final var result = new ArrayList<Field>();
        addField(result, Kind.NORMALS, null, primitive.normals());
        addField(result, Kind.TEXTURE_COORDINATES, null, primitive.textureCoordinates());
        addField(result, Kind.SECOND_TEXTURE_COORDINATES, null, primitive.secondTextureCoordinates());
        addField(result, Kind.COLORS, null, primitive.colors());
        addField(result, Kind.OPACITIES, null, primitive.opacities());
        final var attributes = new LinkedHashMap<String, USDAModel.StagedArray>();
        for (final var attribute : primitive.attributes()) {
            attributes.put(attribute.name(), attribute.array());
        }
        attributes.forEach((name, array) -> addField(result, Kind.ATTRIBUTE, name, array));
        return result;
    }

    /**
     * Adds an array to a list if the prim has it.
     *
     * @param fields list.
     * @param kind   kind of array.
     * @param name   name of an extra attribute, or null.
     * @param array  array, or null.
     */
    private static void addField(final List<Field> fields, final Kind kind, final String name,
                                 final USDAModel.StagedArray array) {
        if (array != null) {
            fields.add(new Field(kind, name, array));
        }
    }

    /**
     * Checks that the elements of something can be numbered with an {@code int}.
     *
     * @param count number of elements.
     * @param what  what is counted.
     * @throws GeometryDataException if they cannot.
     */
    private static void checkNumbers(final long count, final String what) throws GeometryDataException {
        if (count - 1 > Integer.MAX_VALUE) {
            throw new GeometryDataException("There are " + count + " " + what + ", which cannot be numbered");
        }
    }

    /**
     * Checks that the indices of the corners of a face fit in an array.
     *
     * @param length number of indices.
     * @return the number as an {@code int}.
     * @throws GeometryDataException if they do not fit.
     */
    private static int checkLength(final long length) throws GeometryDataException {
        if (length > ChunkArrays.MAX_ARRAY_LENGTH) {
            throw new GeometryDataException("A face has too many corners");
        }
        return (int) length;
    }

    /**
     * Kind of array of a prim.
     */
    private enum Kind {

        /**
         * Normals.
         */
        NORMALS,

        /**
         * First set of texture coordinates.
         */
        TEXTURE_COORDINATES,

        /**
         * Second set of texture coordinates.
         */
        SECOND_TEXTURE_COORDINATES,

        /**
         * Colors.
         */
        COLORS,

        /**
         * Opacities.
         */
        OPACITIES,

        /**
         * Extra attribute.
         */
        ATTRIBUTE
    }

    /**
     * Array of a prim.
     *
     * @param kind  kind of array.
     * @param name  name of an extra attribute, or null.
     * @param array position of its values.
     */
    private record Field(Kind kind, String name, USDAModel.StagedArray array) {
    }

    /**
     * What gives one of the integers of the corners.
     *
     * @param perFace true if it has one value for each face or segment, false if it has one for each corner.
     * @param indices indices of an indexed array, or null if the integer is the number of the face or corner.
     */
    private record Source(boolean perFace, IntWindow indices) {

        /**
         * Gets the next value.
         *
         * @param number number of the face or corner.
         * @return the value.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the indices cannot be read.
         */
        int value(final long number) throws IOException, GeometryDataException {
            return indices != null ? indices.next() : (int) number;
        }
    }

    /**
     * Sequential reader of staged integers through a window. The file access of the staging must be open.
     */
    private final class IntWindow {

        /**
         * Position of the first value, in bytes.
         */
        private final long offset;

        /**
         * Number of values.
         */
        private final long count;

        /**
         * Number of values before the next one.
         */
        private long position;

        /**
         * Values of the window.
         */
        private int[] window = {};

        /**
         * Number of the value that is first in the window.
         */
        private long start;

        /**
         * Constructor.
         *
         * @param offset position of the first value, in bytes.
         * @param count  number of values.
         */
        private IntWindow(final long offset, final long count) {
            this.offset = offset;
            this.count = count;
        }

        /**
         * Reads the next value.
         *
         * @return the value.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the staging ends before the value.
         */
        private int next() throws IOException, GeometryDataException {
            if (position - start >= window.length) {
                start = position;
                final var n = (int) Math.min(BLOCK, count - position);
                window = staging.readInts(offset + position * Integer.BYTES, Integer.BYTES, n);
            }
            return window[(int) (position++ - start)];
        }

        /**
         * Passes over some values.
         *
         * @param values number of values.
         */
        private void skip(final long values) {
            position += values;
        }
    }
}
