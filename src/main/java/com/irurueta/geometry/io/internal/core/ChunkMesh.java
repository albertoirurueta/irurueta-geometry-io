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
package com.irurueta.geometry.io.internal.core;

import com.irurueta.geometry.io.DataChunk;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.MorphTarget;
import com.irurueta.geometry.io.PrimitiveType;
import com.irurueta.geometry.io.VertexAttribute;
import com.irurueta.geometry.mesh.TriangleMesh3D;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.List;

/**
 * Joins the triangles of several data chunks into a single {@link TriangleMesh3D} and splits it back into chunks.
 * <p>
 * The mesh is in scene coordinates (after the transformation of each chunk) and has one triangle group per chunk,
 * whose value is the position of the chunk in the list. Colours, both sets of texture coordinates and the vertex
 * attributes are packed in the extra attributes of the mesh. Each chunk has its own layout of them, so chunks can
 * have different attributes: values are never mixed between groups, and unused components are zero.
 * <p>
 * <b>Morph targets.</b> The position deltas and normal deltas of each morph target of a chunk are packed in the extra
 * attributes too, after the vertex attributes and before the joint weights, so a simplification of the mesh
 * interpolates them linearly along each collapsed edge, as any other attribute (interpolated normal deltas are not
 * normalised). The chunks that are returned have new {@link MorphTarget} instances with the same names, default weights
 * and order, with arrays for the same deltas that their source had (a null array stays null). Deltas are not
 * transformed with the chunk: they stay in the space of its mesh, as the coordinates of the chunks that are returned.
 * Coordinates of the mesh are those of the base shape, which is where a simplification of the mesh measures its error.
 * The extra attributes of the mesh, and hence the heap, grow with the number of vertices times the number of targets
 * of one chunk times 3 values (positions only or normals only) or 6 values (both).
 * <p>
 * <b>Skinned chunks.</b> A chunk with joint indices and weights adds one extra component for each joint of its skin
 * that it uses with a positive weight, in ascending order of joint of the skin, which holds the weight of that joint
 * for each vertex (weights of a joint repeated in a vertex are added). Joint indices of a chunk with a joint palette
 * are translated with it, so chunks with different palettes are joined by the joints of the skin. When splitting, the
 * influences of each vertex are obtained again with {@link InfluenceSelector}: the largest weights are kept, as many as
 * the influences per vertex of the chunk, and they are divided by their sum. So influences can come back in a different
 * order, a joint appears only once in a vertex, and a vertex without positive weights gets joint 0 with weight 1. The
 * skin, the joint palette and the number of influences per vertex are kept, and joint indices of a chunk with a palette
 * refer to it again (so a vertex without positive weights gets position 0 of the palette). Joints of a result are a
 * subset of those of its source, so a limit of joints that the source fulfilled still holds. Candidates of a vertex are
 * in the order of the joints of the skin, not of the palette, so ties between weights are resolved equally in chunks
 * with different palettes. Coordinates are those of the bind shape, since skins are not applied, so this is the pose in
 * which a simplification of the mesh measures its error. The transformation of a chunk that has a skin is not applied
 * either, and can even be degenerate: the joint matrices of the skin place its vertices in the scene, not the
 * transformation of its node, so chunks of different nodes that touch in the bind shape touch in the mesh. It is kept
 * in the chunks that are returned. The extra attributes of the mesh, and hence the heap, grow with the number of
 * vertices times the number of joints used by one chunk.
 * <p>
 * The chunks given to {@link #join(List)} and {@link #split(TriangleMesh3D, List)} must have passed
 * {@link ChunkChecks#check(DataChunk)}, contain triangles (possibly none) and not have a degenerate transformation,
 * unless they have a skin.
 * Chunks accepted by {@link #isSimplifiable(DataChunk)} fulfill this once checked. Input chunks are never modified.
 */
public final class ChunkMesh {

    /**
     * Number of coordinates of a vertex or a normal.
     */
    private static final int XYZ = 3;

    /**
     * Number of vertices of a triangle.
     */
    private static final int CORNERS = 3;

    /**
     * Number of texture coordinates of a vertex.
     */
    private static final int UV = 2;

    /**
     * Constructor.
     */
    private ChunkMesh() {
    }

    /**
     * Indicates if a chunk has triangles that can be joined into a mesh.
     *
     * @param chunk chunk to be checked.
     * @return true if it contains triangles, at least one, and its transformation (if any) is not degenerate or is
     * ignored because the chunk has a skin.
     */
    public static boolean isSimplifiable(final DataChunk chunk) {
        final var coords = chunk.getVerticesCoordinatesData();
        if (coords == null || chunk.getPrimitiveType() != PrimitiveType.TRIANGLES || triangleCount(chunk) == 0) {
            return false;
        }
        return !isPlacedByTransform(chunk) || !new ChunkTransformer(chunk.getTransform()).isDegenerate();
    }

    /**
     * Indicates if the transformation of a chunk places its vertices in the scene. A chunk that has a skin is placed by
     * the joint matrices of its skin, which go from the space of its mesh to the scene, so its transformation (the one
     * of its node) is ignored, as when it is drawn.
     *
     * @param chunk chunk to be checked.
     * @return true if the chunk has a transformation and no skin.
     */
    public static boolean isPlacedByTransform(final DataChunk chunk) {
        return chunk.isTransformAvailable() && !chunk.isSkinAvailable();
    }

    /**
     * Joins the triangles of chunks into a single mesh.
     * <p>
     * Coordinates and normals are transformed with the transformation of their chunk, and the winding is reversed for
     * reflections. Vertices keep their order, chunk after chunk. The mesh has normals if any chunk has them (zero
     * normals are used for the other ones), and triangle groups if there is more than one chunk.
     *
     * @param chunks chunks to be joined. See the class description for the requirements they must fulfill.
     * @return a new mesh.
     * @throws GeometryDataException    if the joined data would exceed the maximum length of a Java array.
     * @throws IllegalArgumentException if a chunk has a degenerate transformation.
     */
    public static TriangleMesh3D join(final List<DataChunk> chunks) throws GeometryDataException {
        var vertices = 0L;
        var triangles = 0L;
        var components = 0L;
        var hasNormals = false;
        final var usedJoints = new ArrayList<int[]>(chunks.size());
        for (final var chunk : chunks) {
            final var joints = usedJoints(chunk);
            usedJoints.add(joints);
            vertices += vertexCount(chunk);
            triangles += triangleCount(chunk);
            components = Math.max(components, extraComponents(chunk) + joints.length);
            hasNormals |= chunk.isNormalsDataAvailable();
        }
        requireArrayLength(vertices, XYZ);
        requireArrayLength(triangles, CORNERS);
        requireArrayLength(components, 1);
        requireArrayLength(vertices, components);

        final var vertexCount = (int) vertices;
        final var stride = (int) components;
        final var coords = new double[vertexCount * XYZ];
        final var normals = hasNormals ? new double[vertexCount * XYZ] : null;
        final var indices = new int[(int) triangles * CORNERS];
        final var groups = chunks.size() > 1 ? new int[(int) triangles] : null;
        final var extra = stride > 0 ? new float[vertexCount * stride] : null;

        var vertex = 0;
        var triangle = 0;
        for (var group = 0; group < chunks.size(); group++) {
            final var chunk = chunks.get(group);
            final var transformer = transformer(chunk);
            final var count = vertexCount(chunk);
            final var chunkTriangles = triangleCount(chunk);
            joinGeometry(chunk, transformer, vertex, coords, normals);
            joinIndices(chunk, transformer, vertex, triangle, indices);
            joinExtra(chunk, usedJoints.get(group), vertex, stride, extra);
            if (groups != null) {
                Arrays.fill(groups, triangle, triangle + chunkTriangles, group);
            }
            vertex += count;
            triangle += chunkTriangles;
        }

        final var mesh = new TriangleMesh3D(coords, indices, normals, null, 0, null, null);
        mesh.setTriangleGroups(groups);
        if (extra != null) {
            mesh.setExtraAttributes(extra, stride);
        }
        return mesh;
    }

    /**
     * Splits a mesh created with {@link #join(List)}, which may have been simplified afterwards, into one chunk per
     * group.
     * <p>
     * Each new chunk is in the local coordinates of its source, has only the attributes its source has (with the same
     * storage type and components) and the morph targets of its source, and keeps its material, name, primitive type,
     * colour components, transformation, skin, joint palette and number of influences per vertex. A source with
     * indices results in a chunk with indices, whose vertices keep the order they have in the mesh; vertices not used
     * by any triangle are dropped. A source without indices results in a chunk without them, with three vertices per
     * triangle. A group without triangles results in a chunk with empty arrays.
     *
     * @param mesh   mesh to be split. No vertex can be used by triangles of different groups.
     * @param chunks the chunks that were joined, in the same order.
     * @return a new list with the new chunks, in the order of the provided ones.
     * @throws IllegalArgumentException if a vertex is used by two groups, the mesh has several chunks but no triangle
     *                                  groups, or a chunk has a degenerate transformation.
     */
    public static List<DataChunk> split(final TriangleMesh3D mesh, final List<DataChunk> chunks) {
        final var indices = mesh.getIndices();
        final var groups = mesh.getTriangleGroups();
        final var triangles = mesh.getNumberOfTriangles();
        if (groups == null && triangles > 0 && chunks.size() != 1) {
            throw new IllegalArgumentException("Triangle groups are required for several chunks");
        }

        // count the triangles and vertices of each group
        final var triangleStart = new int[chunks.size() + 1];
        final var vertexStart = new int[chunks.size() + 1];
        final var vertexGroup = new int[mesh.getNumberOfVertices()];
        Arrays.fill(vertexGroup, -1);
        for (var t = 0; t < triangles; t++) {
            final var group = groups == null ? 0 : groups[t];
            triangleStart[group + 1]++;
            for (var k = 0; k < CORNERS; k++) {
                final var v = indices[t * CORNERS + k];
                if (vertexGroup[v] < 0) {
                    vertexGroup[v] = group;
                    vertexStart[group + 1]++;
                } else if (vertexGroup[v] != group) {
                    throw new IllegalArgumentException("A vertex is used by two groups");
                }
            }
        }
        for (var group = 0; group < chunks.size(); group++) {
            triangleStart[group + 1] += triangleStart[group];
            vertexStart[group + 1] += vertexStart[group];
        }

        // fill the triangles and vertices of each group
        final var groupTriangles = new int[triangles];
        final var next = Arrays.copyOf(triangleStart, chunks.size());
        for (var t = 0; t < triangles; t++) {
            groupTriangles[next[groups == null ? 0 : groups[t]]++] = t;
        }
        final var groupVertices = new int[vertexStart[chunks.size()]];
        final var localIndex = new int[vertexGroup.length];
        System.arraycopy(vertexStart, 0, next, 0, chunks.size());
        for (var v = 0; v < vertexGroup.length; v++) {
            final var group = vertexGroup[v];
            if (group >= 0) {
                localIndex[v] = next[group] - vertexStart[group];
                groupVertices[next[group]++] = v;
            }
        }

        final var coords = mesh.getCoordinates();
        final var normals = mesh.getNormals();
        final var extra = mesh.getExtraAttributes();
        final var stride = mesh.getExtraAttributeComponents();
        final var result = new ArrayList<DataChunk>(chunks.size());
        for (var group = 0; group < chunks.size(); group++) {
            final var source = chunks.get(group);
            final var transformer = transformer(source);
            final var reflection = transformer != null && transformer.isReflection();
            final var chunk = copyProperties(source);
            final int[] selection;
            if (source.isIndicesDataAvailable()) {
                selection = Arrays.copyOfRange(groupVertices, vertexStart[group], vertexStart[group + 1]);
                chunk.setIndicesData(splitIndices(indices, groupTriangles, triangleStart[group],
                        triangleStart[group + 1], localIndex, reflection));
            } else {
                selection = splitIndices(indices, groupTriangles, triangleStart[group], triangleStart[group + 1],
                        null, reflection);
            }
            splitGeometry(source, transformer, selection, coords, normals, chunk);
            splitExtra(source, selection, extra, stride, chunk);
            result.add(chunk);
        }
        return result;
    }

    /**
     * Gets the number of vertices of a chunk.
     *
     * @param chunk chunk.
     * @return number of vertices.
     */
    private static int vertexCount(final DataChunk chunk) {
        final var coords = chunk.getVerticesCoordinatesData();
        return coords == null ? 0 : coords.length / XYZ;
    }

    /**
     * Gets the number of triangles of a chunk.
     *
     * @param chunk chunk containing triangles.
     * @return number of triangles.
     */
    private static int triangleCount(final DataChunk chunk) {
        final var indices = chunk.getIndicesData();
        return (indices == null ? vertexCount(chunk) : indices.length) / CORNERS;
    }

    /**
     * Gets the joints of the skin that influence a chunk with a positive finite weight.
     *
     * @param chunk chunk.
     * @return joints of the skin (unsigned joint indices, translated with the joint palette if there is one) in
     * ascending order without repetitions, empty if the chunk has no joint indices and weights.
     */
    private static int[] usedJoints(final DataChunk chunk) {
        final var joints = chunk.getJointIndicesData();
        final var weights = chunk.getJointWeightsData();
        final var result = new BitSet();
        if (joints != null && weights != null) {
            for (var i = 0; i < joints.length; i++) {
                if (isInfluence(weights[i])) {
                    result.set(Short.toUnsignedInt(joints[i]));
                }
            }
        }
        final var palette = chunk.getJointPalette();
        if (palette == null) {
            return result.stream().toArray();
        }
        return result.stream().map(position -> palette[position]).sorted().distinct().toArray();
    }

    /**
     * Indicates if a joint weight influences its vertex.
     *
     * @param weight joint weight.
     * @return true if the weight is positive and finite.
     */
    private static boolean isInfluence(final float weight) {
        return weight > 0.0f && Float.isFinite(weight);
    }

    /**
     * Gets the number of values per vertex that the colours, texture coordinates, vertex attributes and morph targets
     * of a chunk use in the extra attributes of a mesh.
     *
     * @param chunk chunk.
     * @return number of components.
     */
    private static long extraComponents(final DataChunk chunk) {
        var result = 0L;
        if (chunk.isColorDataAvailable()) {
            result += chunk.getColorComponents();
        }
        if (chunk.isFloatColorDataAvailable()) {
            result += chunk.getColorComponents();
        }
        if (chunk.isTextureCoordinatesDataAvailable()) {
            result += UV;
        }
        if (chunk.isSecondTextureCoordinatesDataAvailable()) {
            result += UV;
        }
        for (final var attribute : chunk.getVertexAttributes()) {
            result += attribute.getComponents();
        }
        for (final var target : chunk.getMorphTargets()) {
            if (target.getPositionDeltas() != null) {
                result += XYZ;
            }
            if (target.getNormalDeltas() != null) {
                result += XYZ;
            }
        }
        return result;
    }

    /**
     * Checks that an array can be allocated.
     *
     * @param count      number of elements.
     * @param components values per element.
     * @throws GeometryDataException if the length would exceed the maximum length of a Java array.
     */
    private static void requireArrayLength(final long count, final long components) throws GeometryDataException {
        if (components > 0 && count > ChunkArrays.MAX_ARRAY_LENGTH / components) {
            throw new GeometryDataException("Chunks are too large to be joined: " + count + " elements of "
                    + components + " values exceed the maximum length of an array");
        }
    }

    /**
     * Gets the transformer of a chunk.
     *
     * @param chunk chunk.
     * @return transformer, or null if the chunk has no transformation or it is ignored because the chunk has a skin.
     * @throws IllegalArgumentException if the transformation is degenerate.
     */
    private static ChunkTransformer transformer(final DataChunk chunk) {
        if (!isPlacedByTransform(chunk)) {
            return null;
        }
        final var transformer = new ChunkTransformer(chunk.getTransform());
        if (transformer.isDegenerate()) {
            throw new IllegalArgumentException("The transformation of a chunk is degenerate");
        }
        return transformer;
    }

    /**
     * Copies the coordinates and normals of a chunk into the arrays of the mesh, in scene coordinates.
     *
     * @param chunk       chunk.
     * @param transformer transformer of the chunk, or null.
     * @param vertex      first vertex of the chunk in the mesh.
     * @param coords      coordinates of the mesh.
     * @param normals     normals of the mesh, or null.
     */
    private static void joinGeometry(final DataChunk chunk, final ChunkTransformer transformer, final int vertex,
                                     final double[] coords, final double[] normals) {
        final var from = vertex * XYZ;
        final var length = vertexCount(chunk) * XYZ;
        final var source = chunk.getVerticesCoordinatesData();
        for (var i = 0; i < length; i++) {
            coords[from + i] = source[i];
        }
        final var sourceNormals = chunk.getNormalsData();
        if (sourceNormals != null) {
            for (var i = 0; i < length; i++) {
                normals[from + i] = sourceNormals[i];
            }
        }
        if (transformer != null) {
            // normals need the coordinates before being transformed
            if (sourceNormals != null) {
                transformer.transformNormals(normals, coords, from, from + length);
            }
            transformer.transformCoordinates(coords, from, from + length);
        }
    }

    /**
     * Copies the indices of a chunk into the ones of the mesh.
     *
     * @param chunk       chunk.
     * @param transformer transformer of the chunk, or null.
     * @param vertex      first vertex of the chunk in the mesh.
     * @param triangle    first triangle of the chunk in the mesh.
     * @param indices     indices of the mesh.
     */
    private static void joinIndices(final DataChunk chunk, final ChunkTransformer transformer, final int vertex,
                                    final int triangle, final int[] indices) {
        final var from = triangle * CORNERS;
        final var length = triangleCount(chunk) * CORNERS;
        final var source = chunk.getIndicesData();
        for (var i = 0; i < length; i++) {
            indices[from + i] = vertex + (source == null ? i : source[i]);
        }
        if (transformer != null && transformer.isReflection()) {
            for (var i = from; i < from + length; i += CORNERS) {
                final var tmp = indices[i + 1];
                indices[i + 1] = indices[i + 2];
                indices[i + 2] = tmp;
            }
        }
    }

    /**
     * Packs the colours, texture coordinates, vertex attributes, morph target deltas and joint weights of a chunk into
     * the extra attributes of the mesh.
     *
     * @param chunk  chunk.
     * @param joints joints of the skin used by the chunk, in ascending order.
     * @param vertex first vertex of the chunk in the mesh.
     * @param stride number of components of the extra attributes.
     * @param extra  extra attributes of the mesh, or null if no chunk has any.
     */
    private static void joinExtra(final DataChunk chunk, final int[] joints, final int vertex, final int stride,
                                  final float[] extra) {
        final var count = vertexCount(chunk);
        var offset = vertex * stride;
        final var colors = chunk.getColorData();
        if (colors != null) {
            final var components = chunk.getColorComponents();
            for (var v = 0; v < count; v++) {
                for (var k = 0; k < components; k++) {
                    extra[offset + v * stride + k] = colors[v * components + k];
                }
            }
            offset += components;
        }
        offset = pack(chunk.getFloatColorData(), chunk.getColorComponents(), count, offset, stride, extra);
        offset = pack(chunk.getTextureCoordinatesData(), UV, count, offset, stride, extra);
        offset = pack(chunk.getSecondTextureCoordinatesData(), UV, count, offset, stride, extra);
        for (final var attribute : chunk.getVertexAttributes()) {
            offset = pack(attribute.getValues(), attribute.getComponents(), count, offset, stride, extra);
        }
        for (final var target : chunk.getMorphTargets()) {
            offset = pack(target.getPositionDeltas(), XYZ, count, offset, stride, extra);
            offset = pack(target.getNormalDeltas(), XYZ, count, offset, stride, extra);
        }
        if (joints.length > 0) {
            packInfluences(chunk, joints, count, offset, stride, extra);
        }
    }

    /**
     * Writes the weight of each joint used by a chunk into the extra attributes of the mesh.
     *
     * @param chunk  chunk with joint indices and weights.
     * @param joints joints of the skin used by the chunk, in ascending order.
     * @param count  number of vertices.
     * @param offset position of the first joint weight in the extra attributes.
     * @param stride number of components of the extra attributes.
     * @param extra  extra attributes of the mesh, whose joint components are zero.
     */
    private static void packInfluences(final DataChunk chunk, final int[] joints, final int count, final int offset,
                                       final int stride, final float[] extra) {
        final var indices = chunk.getJointIndicesData();
        final var weights = chunk.getJointWeightsData();
        final var influences = chunk.getInfluencesPerVertex();
        final var palette = chunk.getJointPalette();
        for (var v = 0; v < count; v++) {
            for (var i = v * influences; i < (v + 1) * influences; i++) {
                if (isInfluence(weights[i])) {
                    final var index = Short.toUnsignedInt(indices[i]);
                    final var column = Arrays.binarySearch(joints, palette == null ? index : palette[index]);
                    extra[offset + v * stride + column] += weights[i];
                }
            }
        }
    }

    /**
     * Packs an array into the extra attributes of the mesh.
     *
     * @param values     values to be packed, or null.
     * @param components values per vertex.
     * @param count      number of vertices.
     * @param offset     position of the first value in the extra attributes.
     * @param stride     number of components of the extra attributes.
     * @param extra      extra attributes of the mesh.
     * @return position of the first value of the next array.
     */
    private static int pack(final float[] values, final int components, final int count, final int offset,
                            final int stride, final float[] extra) {
        if (values == null) {
            return offset;
        }
        for (var v = 0; v < count; v++) {
            System.arraycopy(values, v * components, extra, offset + v * stride, components);
        }
        return offset + components;
    }

    /**
     * Creates a chunk with the properties of another one which do not depend on its vertices.
     *
     * @param source source chunk.
     * @return a new chunk.
     */
    private static DataChunk copyProperties(final DataChunk source) {
        final var result = new DataChunk();
        result.setMaterial(source.getMaterial());
        result.setName(source.getName());
        result.setPrimitiveType(source.isPrimitiveTypeAvailable() ? source.getPrimitiveType() : null);
        result.setColorComponents(source.getColorComponents());
        result.setTransform(source.getTransform());
        result.setNode(source.getNode());
        result.setSkin(source.getSkin());
        final var palette = source.getJointPalette();
        result.setJointPalette(palette == null ? null : palette.clone());
        result.setInfluencesPerVertex(source.getInfluencesPerVertex());
        return result;
    }

    /**
     * Gets the indices of the triangles of a group.
     *
     * @param indices        indices of the mesh.
     * @param groupTriangles triangles of the mesh sorted by group.
     * @param from           position of the first triangle of the group (inclusive).
     * @param to             position of the last triangle of the group (exclusive).
     * @param localIndex     index of each mesh vertex within its group, or null to keep mesh indices.
     * @param reflection     true to reverse the winding.
     * @return indices of the group.
     */
    private static int[] splitIndices(final int[] indices, final int[] groupTriangles, final int from, final int to,
                                      final int[] localIndex, final boolean reflection) {
        final var result = new int[(to - from) * CORNERS];
        for (var i = from; i < to; i++) {
            final var source = groupTriangles[i] * CORNERS;
            final var target = (i - from) * CORNERS;
            for (var k = 0; k < CORNERS; k++) {
                // a reflection swaps the second and third vertices
                final var corner = reflection ? (CORNERS - k) % CORNERS : k;
                final var v = indices[source + corner];
                result[target + k] = localIndex == null ? v : localIndex[v];
            }
        }
        return result;
    }

    /**
     * Sets the coordinates, normals and bounding box of a new chunk.
     *
     * @param source      source chunk.
     * @param transformer transformer of the source chunk, or null.
     * @param selection   mesh vertices of the new chunk.
     * @param coords      coordinates of the mesh.
     * @param normals     normals of the mesh, or null.
     * @param chunk       new chunk.
     */
    private static void splitGeometry(final DataChunk source, final ChunkTransformer transformer,
                                      final int[] selection, final double[] coords, final double[] normals,
                                      final DataChunk chunk) {
        if (!source.isVerticesCoordinatesDataAvailable()) {
            return;
        }
        final var chunkCoords = gather(coords, selection);
        final var chunkNormals = source.isNormalsDataAvailable() ? gather(normals, selection) : null;
        if (transformer != null) {
            final var inverse = transformer.inverse();
            if (chunkNormals != null) {
                inverse.transformNormals(chunkNormals, chunkCoords, 0, chunkNormals.length);
            }
            inverse.transformCoordinates(chunkCoords, 0, chunkCoords.length);
        }
        final var result = toFloats(chunkCoords);
        chunk.setVerticesCoordinatesData(result);
        if (chunkNormals != null) {
            chunk.setNormalsData(toFloats(chunkNormals));
        }
        updateBoundingBox(chunk, result);
    }

    /**
     * Sets the colours, texture coordinates, vertex attributes, morph targets, joint indices and joint weights of a new
     * chunk, in the order used by {@link #joinExtra}.
     *
     * @param source    source chunk.
     * @param selection mesh vertices of the new chunk.
     * @param extra     extra attributes of the mesh, or null.
     * @param stride    number of components of the extra attributes.
     * @param chunk     new chunk.
     */
    private static void splitExtra(final DataChunk source, final int[] selection, final float[] extra,
                                   final int stride, final DataChunk chunk) {
        final var components = source.getColorComponents();
        var offset = 0;
        if (source.isColorDataAvailable()) {
            final var values = unpack(extra, stride, offset, components, selection);
            final var colors = new short[values.length];
            for (var i = 0; i < values.length; i++) {
                colors[i] = (short) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, Math.round(values[i])));
            }
            chunk.setColorData(colors);
            offset += components;
        }
        if (source.isFloatColorDataAvailable()) {
            chunk.setFloatColorData(unpack(extra, stride, offset, components, selection));
            offset += components;
        }
        if (source.isTextureCoordinatesDataAvailable()) {
            chunk.setTextureCoordinatesData(unpack(extra, stride, offset, UV, selection));
            offset += UV;
        }
        if (source.isSecondTextureCoordinatesDataAvailable()) {
            chunk.setSecondTextureCoordinatesData(unpack(extra, stride, offset, UV, selection));
            offset += UV;
        }
        for (final var attribute : source.getVertexAttributes()) {
            final var size = attribute.getComponents();
            chunk.addVertexAttribute(new VertexAttribute(attribute.getName(), size,
                    unpack(extra, stride, offset, size, selection)));
            offset += size;
        }
        offset = splitMorphTargets(source, selection, extra, stride, offset, chunk);
        if (source.isJointIndicesDataAvailable()) {
            final var joints = usedJoints(source);
            splitInfluences(candidateIndices(joints, source.getJointPalette()), selection, extra, stride, offset,
                    chunk);
        }
    }

    /**
     * Sets the morph targets of a new chunk from the deltas in the extra attributes of the mesh.
     *
     * @param source    source chunk.
     * @param selection mesh vertices of the new chunk.
     * @param extra     extra attributes of the mesh, or null if there are none.
     * @param stride    number of components of the extra attributes.
     * @param offset    position of the first delta within the components of a vertex.
     * @param chunk     new chunk.
     * @return position of the first component after the deltas.
     */
    private static int splitMorphTargets(final DataChunk source, final int[] selection, final float[] extra,
                                         final int stride, final int offset, final DataChunk chunk) {
        var next = offset;
        final var result = new ArrayList<MorphTarget>(source.getMorphTargets().size());
        for (final var target : source.getMorphTargets()) {
            float[] positions = null;
            if (target.getPositionDeltas() != null) {
                positions = unpack(extra, stride, next, XYZ, selection);
                next += XYZ;
            }
            float[] normals = null;
            if (target.getNormalDeltas() != null) {
                normals = unpack(extra, stride, next, XYZ, selection);
                next += XYZ;
            }
            result.add(new MorphTarget(target.getName(), target.getDefaultWeight(), positions, normals));
        }
        chunk.setMorphTargets(result);
        return next;
    }

    /**
     * Gets the joint index that a chunk uses for each joint of the skin.
     *
     * @param joints  joints of the skin, in ascending order.
     * @param palette joint palette of the chunk, or null.
     * @return the position of each joint in the palette (the first one if it is repeated), in the order of the given
     * joints, or the joints themselves without a palette.
     */
    private static int[] candidateIndices(final int[] joints, final int[] palette) {
        if (palette == null) {
            return joints;
        }
        final var result = new int[joints.length];
        // backwards, so that the first position of a repeated joint is the one that remains
        for (var position = palette.length - 1; position >= 0; position--) {
            final var column = Arrays.binarySearch(joints, palette[position]);
            if (column >= 0) {
                result[column] = position;
            }
        }
        return result;
    }

    /**
     * Sets the joint indices and weights of a new chunk from the joint weights in the extra attributes of the mesh.
     *
     * @param joints    joint index of each joint used by the source chunk, in ascending order of joint of the skin.
     * @param selection mesh vertices of the new chunk.
     * @param extra     extra attributes of the mesh, or null if no joint is used and there are no other attributes.
     * @param stride    number of components of the extra attributes.
     * @param offset    position of the first joint weight within the components of a vertex.
     * @param chunk     new chunk, which already has the number of influences per vertex.
     */
    private static void splitInfluences(final int[] joints, final int[] selection, final float[] extra,
                                        final int stride, final int offset, final DataChunk chunk) {
        final var influences = chunk.getInfluencesPerVertex();
        final var target = new InfluenceSelector.Target(new short[selection.length * influences],
                new float[selection.length * influences], influences);
        final var candidates = new float[joints.length];
        for (var i = 0; i < selection.length; i++) {
            if (joints.length > 0) {
                System.arraycopy(extra, selection[i] * stride + offset, candidates, 0, joints.length);
            }
            InfluenceSelector.select(joints, candidates, 0, joints.length, target, i);
        }
        chunk.setJointIndicesData(target.joints());
        chunk.setJointWeightsData(target.weights());
    }

    /**
     * Gets an array of the extra attributes of the mesh.
     *
     * @param extra      extra attributes of the mesh.
     * @param stride     number of components of the extra attributes.
     * @param offset     position of the array within the components of a vertex.
     * @param components values per vertex.
     * @param selection  vertices to be gathered.
     * @return values of the selected vertices.
     */
    private static float[] unpack(final float[] extra, final int stride, final int offset, final int components,
                                  final int[] selection) {
        final var result = new float[selection.length * components];
        for (var i = 0; i < selection.length; i++) {
            System.arraycopy(extra, selection[i] * stride + offset, result, i * components, components);
        }
        return result;
    }

    /**
     * Gets the x, y, z values of some vertices.
     *
     * @param values    values of all vertices.
     * @param selection vertices to be gathered.
     * @return values of the selected vertices.
     */
    private static double[] gather(final double[] values, final int[] selection) {
        final var result = new double[selection.length * XYZ];
        for (var i = 0; i < selection.length; i++) {
            System.arraycopy(values, selection[i] * XYZ, result, i * XYZ, XYZ);
        }
        return result;
    }

    /**
     * Converts values to single precision.
     *
     * @param values values.
     * @return new array.
     */
    private static float[] toFloats(final double[] values) {
        final var result = new float[values.length];
        for (var i = 0; i < values.length; i++) {
            result[i] = (float) values[i];
        }
        return result;
    }

    /**
     * Sets the bounding box of a chunk from its coordinates. It is left unchanged if there are none.
     *
     * @param chunk  chunk.
     * @param coords coordinates of the chunk.
     */
    private static void updateBoundingBox(final DataChunk chunk, final float[] coords) {
        for (var i = 0; i + 2 < coords.length; i += XYZ) {
            chunk.setMinX(Math.min(chunk.getMinX(), coords[i]));
            chunk.setMinY(Math.min(chunk.getMinY(), coords[i + 1]));
            chunk.setMinZ(Math.min(chunk.getMinZ(), coords[i + 2]));
            chunk.setMaxX(Math.max(chunk.getMaxX(), coords[i]));
            chunk.setMaxY(Math.max(chunk.getMaxY(), coords[i + 1]));
            chunk.setMaxZ(Math.max(chunk.getMaxZ(), coords[i + 2]));
        }
    }
}
