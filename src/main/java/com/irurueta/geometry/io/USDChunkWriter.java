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

import com.irurueta.geometry.io.internal.core.ChunkChecks;
import com.irurueta.geometry.io.internal.core.ChunkTransforms;
import com.irurueta.geometry.io.internal.core.SRGBColors;
import com.irurueta.geometry.io.internal.usd.USDFormat;
import com.irurueta.geometry.io.internal.usd.USDLayerWriter;
import com.irurueta.geometry.io.internal.usd.USDNames;
import java.io.IOException;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Writes the chunks of a mesh as prims of a USD layer, through a {@link USDLayerWriter}, so that the text and the
 * crate encodings hold the same scene. Each chunk becomes one prim, a child of the prim that is open when
 * {@link #writeChunk(DataChunk, String, boolean, float[])} is called (the root of the layer).
 * <p>
 * The mapping is:
 * <ul>
 * <li>a chunk of triangles is a {@code Mesh} with {@code points}, {@code faceVertexCounts} (all 3),
 * {@code faceVertexIndices} (the indices, or 0 to n-1 without them) and {@code subdivisionScheme = "none"};</li>
 * <li>a chunk of points is a {@code Points} prim with {@code points} and a constant {@code widths};</li>
 * <li>a chunk of lines is a linear {@code BasisCurves} prim with two points for each segment,
 * {@code curveVertexCounts} (all 2) and a constant {@code widths}; its normals are lost
 * ({@link GeometryFeature#NORMALS}). Points and lines whose indices are not {@code 0..n-1} are gathered through
 * them, with the rest of the per-vertex arrays;</li>
 * <li>every prim has an {@code extent} computed from its points;</li>
 * <li>the name is a valid and unique identifier, and the original goes to {@code displayName} when it differs;</li>
 * <li>the transform is {@code xformOp:transform} (row vectors) with {@code xformOpOrder} when it is affine, finite
 * and has a positive determinant (it is omitted when it is the identity, see {@link ChunkTransforms}), and it is
 * applied to the data otherwise;</li>
 * <li>normals are {@code normals}, texture coordinates are {@code primvars:st} and {@code primvars:st1} (V is not
 * flipped, as USD and the chunks have the origin at the bottom), colours are {@code primvars:displayColor} (linear)
 * and {@code primvars:displayOpacity} (alpha), and the extra attributes of 1 to 4 components are
 * {@code primvars:<name>}, all of them {@code vertex} primvars. Extra attributes with more components are lost
 * ({@link GeometryFeature#EXTRA_ATTRIBUTES});</li>
 * <li>8-bit colours are converted from sRGB to linear; floating point colours are clamped to 0 to 1 and, when a chunk
 * has both kinds, the 8-bit ones are lost ({@link GeometryFeature#VERTEX_COLORS}), as in glTF. Non-finite values of
 * the attributes are written as zero and the feature is lost.</li>
 * </ul>
 * Coordinates that are not finite are a {@link GeometryDataException}. Arrays are written from those of the chunk, and
 * only the arrays that have to be gathered or converted are copied, so memory is bounded by the size of a chunk. Chunks
 * without vertices or without primitives are skipped.
 */
class USDChunkWriter {

    /**
     * Width of the points and lines by default, in units of the scene.
     */
    static final float DEFAULT_WIDTH = 0.01f;

    /**
     * Number of coordinates of a vertex.
     */
    private static final int XYZ = 3;

    /**
     * Number of texture coordinates of a vertex.
     */
    private static final int UV = 2;

    /**
     * Largest number of components of an extra attribute that can be written.
     */
    private static final int MAX_COMPONENTS = 4;

    /**
     * Number of vertices of a triangle.
     */
    private static final int TRIANGLE_SIZE = 3;

    /**
     * Number of vertices of a segment.
     */
    private static final int SEGMENT_SIZE = 2;

    /**
     * Number of values of the matrix of a transform.
     */
    private static final int MATRIX_VALUES = 16;

    /**
     * Number of rows and columns of the matrix of a transform.
     */
    private static final int MATRIX_SIZE = 4;

    /**
     * Number of levels of an 8-bit colour component.
     */
    private static final int LEVELS = 256;

    /**
     * Highest level of an 8-bit colour component.
     */
    private static final int MAX_LEVEL = LEVELS - 1;

    /**
     * Name of the primvars that the chunk writer gives to its own arrays, so extra attributes do not use them.
     */
    private static final List<String> RESERVED = List.of(USDFormat.ST, USDFormat.ST1, USDFormat.DISPLAY_COLOR,
            USDFormat.DISPLAY_OPACITY);

    /**
     * Base name of the prims of triangles.
     */
    private static final String MESH_NAME = "Mesh";

    /**
     * Base name of the prims of points.
     */
    private static final String POINTS_NAME = "Points";

    /**
     * Base name of the prims of lines.
     */
    private static final String LINES_NAME = "Lines";

    /**
     * Base name of the primvars of extra attributes.
     */
    private static final String ATTRIBUTE_NAME = "attribute";

    /**
     * Linear value of each of the 256 levels of an sRGB component.
     */
    private static final float[] SRGB_TO_LINEAR = new float[LEVELS];

    static {
        for (var i = 0; i < LEVELS; i++) {
            SRGB_TO_LINEAR[i] = SRGBColors.toLinear((short) i);
        }
    }

    /**
     * Destination of the scene.
     */
    private final USDLayerWriter layer;

    /**
     * Names of the prims that have been written, which are siblings.
     */
    private final USDNames.Unique names;

    /**
     * Width of points and lines.
     */
    private float width = DEFAULT_WIDTH;

    /**
     * Constructor.
     *
     * @param layer destination of the scene, which is not closed by this writer. Its layer and the prim that contains
     *              the chunks must have been started.
     */
    USDChunkWriter(final USDLayerWriter layer) {
        this(layer, new USDNames.Unique());
    }

    /**
     * Constructor.
     *
     * @param layer destination of the scene, which is not closed by this writer. Its layer and the prim that contains
     *              the chunks must have been started.
     * @param names names used by the siblings of the prims, shared with the writer of materials (which are siblings of
     *              the chunks) so that no name repeats.
     */
    USDChunkWriter(final USDLayerWriter layer, final USDNames.Unique names) {
        this.layer = layer;
        this.names = names;
    }

    /**
     * Gets the width of points and lines.
     *
     * @return width in units of the scene.
     */
    float getWidth() {
        return width;
    }

    /**
     * Sets the width of points and lines.
     *
     * @param width width in units of the scene, positive and finite.
     * @throws IllegalArgumentException if the width is not positive and finite.
     */
    void setWidth(final float width) {
        if (!(width > 0.0f) || !Float.isFinite(width)) {
            throw new IllegalArgumentException("The width must be positive and finite");
        }
        this.width = width;
    }

    /**
     * Indicates if the colours that are written for a chunk have an alpha that is not opaque.
     *
     * @param chunk chunk to check.
     * @return true if any vertex is not opaque, false if all of them are or the colours have no alpha.
     */
    static boolean hasTranslucentColors(final DataChunk chunk) {
        final var components = chunk.getColorComponents();
        if (!hasAlpha(components)) {
            return false;
        }
        if (chunk.isFloatColorDataAvailable()) {
            final var floats = chunk.getFloatColorData();
            for (var i = alphaIndexOf(components); i < floats.length; i += components) {
                if (!(floats[i] >= 1.0f)) {
                    return true;
                }
            }
        } else if (chunk.isColorDataAvailable()) {
            final var shorts = chunk.getColorData();
            for (var i = alphaIndexOf(components); i < shorts.length; i += components) {
                if (shorts[i] < MAX_LEVEL) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Writes a chunk as a prim.
     *
     * @param chunk        chunk to write.
     * @param materialPath path of the material that the prim is bound to, or {@code null} for none.
     * @param doubleSided  true to mark the prim as double sided.
     * @param colorFactor  red, green, blue and alpha factors applied to the colours, or {@code null} for none.
     * @return features of the chunk that cannot be written, which is empty if nothing is lost or the chunk is skipped.
     * @throws GeometryDataException if the arrays of the chunk are not consistent or a coordinate is not finite.
     * @throws IOException           if the data cannot be written.
     */
    Set<GeometryFeature> writeChunk(final DataChunk chunk, final String materialPath, final boolean doubleSided,
                                    final float[] colorFactor) throws GeometryDataException, IOException {
        final var vertexCount = ChunkChecks.check(chunk);
        final var lost = EnumSet.noneOf(GeometryFeature.class);
        final var originalIndices = chunk.getIndicesData();
        if (vertexCount == 0 || originalIndices != null && originalIndices.length == 0) {
            return lost;
        }

        var source = chunk;
        double[][] kept = null;
        if (chunk.isTransformAvailable()) {
            kept = ChunkTransforms.keptMatrix(chunk.getTransform());
            if (kept == null) {
                source = chunk.withTransformApplied();
            } else if (ChunkTransforms.isIdentity(kept)) {
                kept = null;
            }
        }

        final var type = source.getPrimitiveType();
        final var indices = source.getIndicesData();
        final var order = type != PrimitiveType.TRIANGLES && indices != null && !isSequence(indices, vertexCount)
                ? indices : null;
        final var count = order != null ? order.length : vertexCount;
        if (type == PrimitiveType.LINES && source.isNormalsDataAvailable()) {
            lost.add(GeometryFeature.NORMALS);
        }

        final var points = gather(source.getVerticesCoordinatesData(), XYZ, order, count);
        final var extent = extentOf(points, count);
        beginPrim(chunk, type, materialPath);
        writeTopology(type, indices, count, vertexCount);
        layer.floatArray(USDFormat.TYPE_POINT3F_ARRAY, USDFormat.ATTR_POINTS, XYZ, points, count * XYZ, null);
        layer.attribute(USDFormat.TYPE_FLOAT3_ARRAY, USDFormat.ATTR_EXTENT, false, extent);
        if (type != PrimitiveType.TRIANGLES) {
            layer.floatArray(USDFormat.TYPE_FLOAT_ARRAY, USDFormat.ATTR_WIDTHS, 1, new float[]{width}, 1,
                    USDFormat.INTERPOLATION_CONSTANT);
        }
        writeAttributes(source, type, new Gathering(order, count, colorFactor), lost);
        if (doubleSided) {
            layer.attribute(USDFormat.TYPE_BOOL, USDFormat.ATTR_DOUBLE_SIDED, true, Boolean.TRUE);
        }
        if (materialPath != null) {
            layer.relationship(USDFormat.REL_MATERIAL_BINDING, materialPath);
        }
        if (kept != null) {
            writeTransform(kept);
        }
        layer.endPrim();
        return lost;
    }

    /**
     * Writes what describes how the points are joined.
     *
     * @param type        type of the primitives.
     * @param indices     indices of the chunk, or null.
     * @param count       number of points written.
     * @param vertexCount number of vertices of the chunk.
     * @throws IOException           if the data cannot be written.
     * @throws GeometryDataException if a value cannot be written.
     */
    private void writeTopology(final PrimitiveType type, final int[] indices, final int count, final int vertexCount)
            throws IOException, GeometryDataException {
        switch (type) {
            case TRIANGLES -> {
                final var corners = indices != null ? indices.length : vertexCount;
                layer.constantIntArray(USDFormat.ATTR_FACE_VERTEX_COUNTS, TRIANGLE_SIZE, corners / TRIANGLE_SIZE);
                layer.intArray(USDFormat.ATTR_FACE_VERTEX_INDICES, indices != null ? indices : sequence(vertexCount),
                        corners);
                layer.attribute(USDFormat.TYPE_TOKEN, USDFormat.ATTR_SUBDIVISION_SCHEME, true,
                        USDFormat.SUBDIVISION_NONE);
            }
            case LINES -> {
                layer.constantIntArray(USDFormat.ATTR_CURVE_VERTEX_COUNTS, SEGMENT_SIZE, count / SEGMENT_SIZE);
                layer.attribute(USDFormat.TYPE_TOKEN, USDFormat.ATTR_CURVE_TYPE, true, USDFormat.CURVE_LINEAR);
            }
            default -> {
                // points need nothing more than their positions
            }
        }
    }

    /**
     * Writes normals, texture coordinates, colours and extra attributes.
     *
     * @param chunk     chunk with the data, without a transform that has to be applied.
     * @param type      type of the primitives.
     * @param gathering vertices that are written, and factors applied to their colours.
     * @param lost      receives the features that cannot be written.
     * @throws IOException           if the data cannot be written.
     * @throws GeometryDataException if a value cannot be written.
     */
    private void writeAttributes(final DataChunk chunk, final PrimitiveType type, final Gathering gathering,
                                 final Set<GeometryFeature> lost) throws IOException, GeometryDataException {
        final var order = gathering.order();
        final var count = gathering.count();
        if (chunk.isNormalsDataAvailable() && type != PrimitiveType.LINES) {
            writeVertexArray(new ArrayTarget(USDFormat.TYPE_NORMAL3F_ARRAY, USDFormat.ATTR_NORMALS), XYZ,
                    chunk.getNormalsData(), order, count, GeometryFeature.NORMALS, lost);
        }
        if (chunk.isTextureCoordinatesDataAvailable()) {
            writeVertexArray(new ArrayTarget(USDFormat.TYPE_TEXCOORD2F_ARRAY, USDFormat.PRIMVAR_ST), UV,
                    chunk.getTextureCoordinatesData(), order, count, GeometryFeature.TEXTURE_COORDINATES, lost);
        }
        if (chunk.isSecondTextureCoordinatesDataAvailable()) {
            writeVertexArray(new ArrayTarget(USDFormat.TYPE_TEXCOORD2F_ARRAY, USDFormat.PRIMVAR_ST1), UV,
                    chunk.getSecondTextureCoordinatesData(), order, count,
                    GeometryFeature.SECOND_TEXTURE_COORDINATES, lost);
        }
        if (chunk.isFloatColorDataAvailable()) {
            writeColors(chunk.getFloatColorData(), null, chunk.getColorComponents(), gathering, lost);
            if (chunk.isColorDataAvailable()) {
                lost.add(GeometryFeature.VERTEX_COLORS);
            }
        } else if (chunk.isColorDataAvailable()) {
            writeColors(null, chunk.getColorData(), chunk.getColorComponents(), gathering, lost);
        }
        final var primvars = new USDNames.Unique();
        for (final var reserved : RESERVED) {
            primvars.next(reserved);
        }
        for (final var extra : chunk.getVertexAttributes()) {
            if (extra.getComponents() > MAX_COMPONENTS) {
                lost.add(GeometryFeature.EXTRA_ATTRIBUTES);
            } else {
                writeVertexArray(new ArrayTarget(extraTypeOf(extra.getComponents()),
                        USDFormat.PRIMVAR_PREFIX + primvars.next(extra.getName(), ATTRIBUTE_NAME)),
                        extra.getComponents(), extra.getValues(), order, count, GeometryFeature.EXTRA_ATTRIBUTES,
                        lost);
            }
        }
    }

    /**
     * Writes an array with one tuple per vertex, as a primvar of vertex interpolation (or the normals).
     *
     * @param target    type and name of the attribute.
     * @param tupleSize number of floats of each vertex.
     * @param values    values of the chunk.
     * @param order     indices through which the values are gathered, or null.
     * @param count     number of vertices written.
     * @param feature   feature reported as lost when a value is not finite.
     * @param lost      receives the feature when a value is not finite.
     * @throws IOException           if the data cannot be written.
     * @throws GeometryDataException if a value cannot be written.
     */
    private void writeVertexArray(final ArrayTarget target, final int tupleSize, final float[] values,
                                  final int[] order, final int count, final GeometryFeature feature,
                                  final Set<GeometryFeature> lost) throws IOException, GeometryDataException {
        final var gathered = gather(values, tupleSize, order, count);
        layer.floatArray(target.type(), target.name(), tupleSize, finite(gathered, count * tupleSize, feature, lost),
                count * tupleSize, USDFormat.INTERPOLATION_VERTEX);
    }

    /**
     * Writes the colours as {@code displayColor} and, when they have alpha, {@code displayOpacity}.
     *
     * @param floats     floating point colours, or null.
     * @param shorts     8-bit sRGB colours, or null.
     * @param components number of components of each colour: 1 (grey), 2 (grey and alpha), 3 or 4.
     * @param gathering  vertices that are written, and factors applied to their colours.
     * @param lost       receives the features that cannot be written.
     * @throws IOException           if the data cannot be written.
     * @throws GeometryDataException if a value cannot be written.
     */
    private void writeColors(final float[] floats, final short[] shorts, final int components,
                             final Gathering gathering, final Set<GeometryFeature> lost)
            throws IOException, GeometryDataException {
        if (components < 1) {
            return;
        }
        final var order = gathering.order();
        final var count = gathering.count();
        final var alpha = hasAlpha(components);
        final var green = components >= XYZ ? 1 : 0;
        final var blue = components >= XYZ ? 2 : 0;
        final var alphaIndex = alphaIndexOf(components);
        final var rgb = new float[count * XYZ];
        final var opacity = alpha ? new float[count] : null;
        for (var i = 0; i < count; i++) {
            final var base = (order != null ? order[i] : i) * components;
            if (floats != null) {
                rgb[i * XYZ] = unit(floats[base], lost);
                rgb[i * XYZ + 1] = unit(floats[base + green], lost);
                rgb[i * XYZ + 2] = unit(floats[base + blue], lost);
                if (alpha) {
                    opacity[i] = unit(floats[base + alphaIndex], lost);
                }
            } else {
                rgb[i * XYZ] = SRGB_TO_LINEAR[level(shorts[base])];
                rgb[i * XYZ + 1] = SRGB_TO_LINEAR[level(shorts[base + green])];
                rgb[i * XYZ + 2] = SRGB_TO_LINEAR[level(shorts[base + blue])];
                if (alpha) {
                    opacity[i] = level(shorts[base + alphaIndex]) / (float) MAX_LEVEL;
                }
            }
        }
        applyFactor(gathering.colorFactor(), rgb, opacity);
        layer.floatArray(USDFormat.TYPE_COLOR3F_ARRAY, USDFormat.PRIMVAR_DISPLAY_COLOR, XYZ, rgb, count * XYZ,
                USDFormat.INTERPOLATION_VERTEX);
        if (alpha) {
            layer.floatArray(USDFormat.TYPE_FLOAT_ARRAY, USDFormat.PRIMVAR_DISPLAY_OPACITY, 1, opacity, count,
                    USDFormat.INTERPOLATION_VERTEX);
        }
    }

    /**
     * Multiplies colours and opacities by the factors of their material.
     *
     * @param factor  red, green, blue and alpha factors, or null to keep the colours as they are.
     * @param rgb     colours, which are modified.
     * @param opacity opacities, which are modified, or null if there are none.
     */
    private static void applyFactor(final float[] factor, final float[] rgb, final float[] opacity) {
        if (factor == null) {
            return;
        }
        for (var i = 0; i < rgb.length; i++) {
            rgb[i] *= factor[i % XYZ];
        }
        if (opacity != null) {
            for (var i = 0; i < opacity.length; i++) {
                opacity[i] *= factor[XYZ];
            }
        }
    }

    /**
     * Indicates if colours have alpha.
     *
     * @param components number of components of each colour.
     * @return true for 2 components (grey and alpha), and for 4 or more.
     */
    private static boolean hasAlpha(final int components) {
        return components == UV || components >= MAX_COMPONENTS;
    }

    /**
     * Gets the position of the alpha of a colour.
     *
     * @param components number of components of each colour, which has alpha.
     * @return position of the alpha among the components.
     */
    private static int alphaIndexOf(final int components) {
        return components == UV ? 1 : XYZ;
    }

    /**
     * Writes the transform that is kept in the prim.
     *
     * @param matrix 4x4 matrix with column vectors.
     * @throws IOException           if the data cannot be written.
     * @throws GeometryDataException if a value is not finite.
     */
    private void writeTransform(final double[][] matrix) throws IOException, GeometryDataException {
        final var values = new double[MATRIX_VALUES];
        for (var r = 0; r < MATRIX_SIZE; r++) {
            for (var c = 0; c < MATRIX_SIZE; c++) {
                values[r * MATRIX_SIZE + c] = matrix[c][r];
            }
        }
        layer.attribute(USDFormat.TYPE_MATRIX4D, USDFormat.ATTR_XFORM_OP_TRANSFORM, false, values);
        layer.attribute(USDFormat.TYPE_TOKEN_ARRAY, USDFormat.ATTR_XFORM_OP_ORDER, true,
                new String[]{USDFormat.ATTR_XFORM_OP_TRANSFORM});
    }

    /**
     * Starts the prim of a chunk, with a unique name and the original one as display name when it differs.
     *
     * @param chunk        chunk to write.
     * @param type         type of the primitives.
     * @param materialPath path of the material, or null.
     * @throws IOException if the data cannot be written.
     */
    private void beginPrim(final DataChunk chunk, final PrimitiveType type, final String materialPath)
            throws IOException {
        final var original = chunk.isNameAvailable() ? chunk.getName() : null;
        final var name = names.next(original, baseNameOf(type));
        final var displayName = original != null && !original.isEmpty() && !original.equals(name) ? original : null;
        final var schemas = materialPath != null ? List.of(USDFormat.API_MATERIAL_BINDING) : List.<String>of();
        layer.beginPrim(typeNameOf(type), name, new USDLayerWriter.PrimOptions(null, displayName, schemas));
    }

    /**
     * Gets the name of the type of prim of some primitives.
     *
     * @param type type of the primitives.
     * @return name of the type.
     */
    private static String typeNameOf(final PrimitiveType type) {
        return switch (type) {
            case TRIANGLES -> USDFormat.TYPE_MESH;
            case LINES -> USDFormat.TYPE_BASIS_CURVES;
            case POINTS -> USDFormat.TYPE_POINTS;
        };
    }

    /**
     * Gets the name of a prim that has no name.
     *
     * @param type type of the primitives.
     * @return base name.
     */
    private static String baseNameOf(final PrimitiveType type) {
        return switch (type) {
            case TRIANGLES -> MESH_NAME;
            case LINES -> LINES_NAME;
            case POINTS -> POINTS_NAME;
        };
    }

    /**
     * Gets the type of the primvar of an extra attribute.
     *
     * @param components number of components, from 1 to 4.
     * @return type of the array.
     */
    private static String extraTypeOf(final int components) {
        return switch (components) {
            case 1 -> USDFormat.TYPE_FLOAT_ARRAY;
            case UV -> USDFormat.TYPE_FLOAT2_ARRAY;
            case XYZ -> USDFormat.TYPE_FLOAT3_ARRAY;
            default -> USDFormat.TYPE_FLOAT4_ARRAY;
        };
    }

    /**
     * Indicates if indices are {@code 0..n-1}, one for each vertex.
     *
     * @param indices     indices.
     * @param vertexCount number of vertices.
     * @return true if the indices are the sequence of the vertices.
     */
    private static boolean isSequence(final int[] indices, final int vertexCount) {
        if (indices.length != vertexCount) {
            return false;
        }
        for (var i = 0; i < indices.length; i++) {
            if (indices[i] != i) {
                return false;
            }
        }
        return true;
    }

    /**
     * Builds the indices {@code 0..n-1}.
     *
     * @param n number of indices.
     * @return the indices.
     */
    private static int[] sequence(final int n) {
        final var result = new int[n];
        for (var i = 0; i < n; i++) {
            result[i] = i;
        }
        return result;
    }

    /**
     * Gathers the tuples of some vertices.
     *
     * @param values    values of the chunk, with {@code tupleSize} per vertex.
     * @param tupleSize number of values of a vertex.
     * @param order     indices of the vertices to take, or null to take all of them.
     * @param count     number of vertices to take.
     * @return {@code values} when there is no order, or a new array with the tuples of the vertices in the order.
     */
    private static float[] gather(final float[] values, final int tupleSize, final int[] order, final int count) {
        if (order == null) {
            return values;
        }
        final var result = new float[count * tupleSize];
        for (var i = 0; i < count; i++) {
            System.arraycopy(values, order[i] * tupleSize, result, i * tupleSize, tupleSize);
        }
        return result;
    }

    /**
     * Replaces the values that are not finite by zero.
     *
     * @param values  values.
     * @param length  number of values to check.
     * @param feature feature reported when a value is not finite.
     * @param lost    receives the feature when a value is not finite.
     * @return {@code values} if all of them are finite, or a copy with zeros in their place.
     */
    private static float[] finite(final float[] values, final int length, final GeometryFeature feature,
                                  final Set<GeometryFeature> lost) {
        for (var i = 0; i < length; i++) {
            if (!Float.isFinite(values[i])) {
                final var result = new float[length];
                System.arraycopy(values, 0, result, 0, length);
                for (var j = i; j < length; j++) {
                    if (!Float.isFinite(result[j])) {
                        result[j] = 0.0f;
                    }
                }
                lost.add(feature);
                return result;
            }
        }
        return values;
    }

    /**
     * Computes the extent of some points.
     *
     * @param points coordinates.
     * @param count  number of points.
     * @return minimum and maximum of each coordinate, 6 values.
     * @throws GeometryDataException if a coordinate is not finite.
     */
    private static float[] extentOf(final float[] points, final int count) throws GeometryDataException {
        final var extent = new float[2 * XYZ];
        for (var c = 0; c < XYZ; c++) {
            extent[c] = Float.POSITIVE_INFINITY;
            extent[XYZ + c] = Float.NEGATIVE_INFINITY;
        }
        for (var i = 0; i < count * XYZ; i++) {
            final var value = points[i];
            if (!Float.isFinite(value)) {
                throw new GeometryDataException("The coordinates of the vertex " + i / XYZ
                        + " of a chunk are not finite, and USD cannot hold them");
            }
            final var c = i % XYZ;
            extent[c] = Math.min(extent[c], value);
            extent[XYZ + c] = Math.max(extent[XYZ + c], value);
        }
        return extent;
    }

    /**
     * Limits a floating point colour component to 0 to 1, with zero for non finite values.
     *
     * @param value component.
     * @param lost  receives {@link GeometryFeature#FLOAT_COLORS} if the component is not finite.
     * @return component from 0 to 1.
     */
    private static float unit(final float value, final Set<GeometryFeature> lost) {
        if (!Float.isFinite(value)) {
            lost.add(GeometryFeature.FLOAT_COLORS);
            return 0.0f;
        }
        return Math.min(Math.max(value, 0.0f), 1.0f);
    }

    /**
     * Limits an 8-bit colour component to its range.
     *
     * @param value component.
     * @return level from 0 to 255.
     */
    private static int level(final short value) {
        return Math.min(Math.max(value, 0), MAX_LEVEL);
    }

    /**
     * Type and name of an array attribute that is written.
     *
     * @param type USD type of the array.
     * @param name name of the attribute.
     */
    private record ArrayTarget(String type, String name) {
    }

    /**
     * Vertices of a chunk that are written.
     *
     * @param order       indices through which the arrays are gathered, or null.
     * @param count       number of vertices written.
     * @param colorFactor red, green, blue and alpha factors applied to the colours, or null.
     */
    private record Gathering(int[] order, int count, float[] colorFactor) {
    }
}
