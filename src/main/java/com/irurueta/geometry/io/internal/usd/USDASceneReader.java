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
import com.irurueta.geometry.io.Material;
import com.irurueta.geometry.io.PrimitiveType;
import com.irurueta.geometry.io.USDUpAxis;
import com.irurueta.geometry.io.internal.core.ChunkStaging;
import com.irurueta.geometry.io.internal.gltf.GLTFScene;
import java.io.IOException;
import java.io.InputStream;
import java.io.PushbackInputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Reads the structure of a USDA layer written by {@link USDALayerWriter} (and the usual layers around that subset) into
 * a {@link USDAModel}, without building chunks: that is done later from the model.
 * <p>
 * It is a handler of {@link USDAParser}. The numeric arrays of {@code Mesh}, {@code Points} and linear
 * {@code BasisCurves} prims ({@code points}, {@code normals}, {@code primvars:st}, {@code primvars:st1},
 * {@code primvars:displayColor}, {@code primvars:displayOpacity}, any other float primvar and
 * {@code faceVertexIndices}) are staged, value by value, in one {@link ChunkStaging}; {@code faceVertexCounts} and
 * {@code curveVertexCounts} are checked while they are read and never kept. The heap only holds the structure: one
 * small record for each prim.
 * <p>
 * {@code Xform}, {@code Scope} and typeless prims are traversed, and the {@code xformOp:transform} of each of them is
 * composed with the one of its ancestors (matrices with row vectors in the file, as {@code USDChunkWriter} writes them)
 * with {@link GLTFScene#multiply(double[], double[])}. Prims of any other type, with their descendants, and
 * {@code over} and {@code class} prims are skipped. A {@code Material} prim and the {@code Shader} prims in it are read
 * as a network, and {@link USDAMaterialBuilder} turns the networks that geometry prims are bound to into
 * {@link Material}s, one for each network, shared by its prims.
 * <p>
 * The reader fails with a {@link GeometryDataException} that tells the path of the prim and the line, and that names
 * what is not supported, on: USDC layers, {@code faceVarying} and {@code uniform} primvars, indexed primvars, faces
 * that are not triangles, curves that are not linear or whose segments have more than two points, transform operations
 * other than {@code xformOp:transform}, and (through {@link USDAParser}) references, payloads, variants, time samples
 * and the other composition arcs. {@code interpolation = "constant"} is accepted: the array has one element and is
 * flagged {@linkplain USDAModel.StagedArray#constant() constant}, to be expanded when the chunk is built. The units and
 * the up axis that the layer does not declare are the fallbacks of USD ({@value #FALLBACK_METERS_PER_UNIT} and
 * {@code Y}).
 * <p>
 * Instances read one layer: {@link #read(InputStream)} is called once.
 */
public final class USDASceneReader implements USDAParser.Handler {

    /**
     * Unit that USD assumes when a layer declares none (centimeters).
     */
    public static final double FALLBACK_METERS_PER_UNIT = 0.01;

    /**
     * Number of elements of an array that is constant.
     */
    private static final long CONSTANT_ELEMENTS = 1;

    /**
     * Number of vertices of a face.
     */
    private static final int TRIANGLE_SIZE = 3;

    /**
     * Number of points of a segment.
     */
    private static final int SEGMENT_SIZE = 2;

    /**
     * Components of a scalar.
     */
    private static final int SCALAR = 1;

    /**
     * Components of texture coordinates.
     */
    private static final int UV = 2;

    /**
     * Components of positions, normals and colors.
     */
    private static final int XYZ = 3;

    /**
     * Components of the largest tuple of an extra attribute.
     */
    private static final int XYZW = 4;

    /**
     * Number of values of a matrix.
     */
    private static final int MATRIX_VALUES = 16;

    /**
     * Type of a vector.
     */
    private static final String VECTOR3F_ARRAY = "vector3f[]";

    /**
     * Type of a color with alpha.
     */
    private static final String COLOR4F_ARRAY = "color4f[]";

    /**
     * Suffix of the name of the indices of an indexed primvar.
     */
    private static final String INDICES_SUFFIX = ":indices";

    /**
     * Prefix of the transform operations.
     */
    private static final String XFORM_OP_PREFIX = "xformOp:";

    /**
     * Prefix of the location of an error.
     */
    private static final String LINE_PREFIX = "Line ";

    /**
     * Text between the line and the path of the prim in the location of an error.
     */
    private static final String PRIM_INFIX = ", prim ";

    /**
     * Separator between the location of an error and its message.
     */
    private static final String MESSAGE_SEPARATOR = ": ";

    /**
     * Value of a boolean attribute that is true.
     */
    private static final String TRUE = "true";

    /**
     * Separator of the names of prims in a path.
     */
    private static final String PATH_SEPARATOR = "/";

    /**
     * Fallback of the interpolation of a primvar.
     */
    private static final String VARYING = "varying";

    /**
     * Prefix of the description of an array in messages.
     */
    private static final String ARRAY_PREFIX = "Array '";

    /**
     * Text between the description of an array and what is wrong with it.
     */
    private static final String HAS = "' has ";

    /**
     * Message about a value that is not an integer, after the description of an array.
     */
    private static final String NOT_INTEGER = "' has a value that is not an integer: ";

    /**
     * Message about an array of the wrong type, after the description of the array.
     */
    private static final String MUST_BE_OF_TYPE = "' must be of type ";

    /**
     * Start of the message about something that is missing.
     */
    private static final String MISSING = "Missing ";

    /**
     * Closing parenthesis.
     */
    private static final String CLOSE = ")";

    /**
     * Components of each type of array of floats.
     */
    private static final Map<String, Integer> FLOAT_TYPES = Map.of(
            USDFormat.TYPE_FLOAT_ARRAY, SCALAR,
            USDFormat.TYPE_FLOAT2_ARRAY, UV,
            USDFormat.TYPE_TEXCOORD2F_ARRAY, UV,
            USDFormat.TYPE_FLOAT3_ARRAY, XYZ,
            USDFormat.TYPE_POINT3F_ARRAY, XYZ,
            USDFormat.TYPE_NORMAL3F_ARRAY, XYZ,
            USDFormat.TYPE_COLOR3F_ARRAY, XYZ,
            VECTOR3F_ARRAY, XYZ,
            USDFormat.TYPE_FLOAT4_ARRAY, XYZW,
            COLOR4F_ARRAY, XYZW);

    /**
     * Staging where the arrays are written.
     */
    private final ChunkStaging staging = new ChunkStaging();

    /**
     * Prims that are open.
     */
    private final Deque<Node> stack = new ArrayDeque<>();

    /**
     * Geometry prims found.
     */
    private final List<Geometry> geometries = new ArrayList<>();

    /**
     * Networks of the material prims found.
     */
    private final List<USDAModel.Network> networks = new ArrayList<>();

    /**
     * Parser that calls this handler, to tell the line of an error.
     */
    private USDAParser parser;

    /**
     * Unit of the coordinates.
     */
    private double metersPerUnit = FALLBACK_METERS_PER_UNIT;

    /**
     * Axis that points up.
     */
    private USDUpAxis upAxis = USDUpAxis.Y;

    /**
     * Number of open prims that are skipped (the first one and its descendants).
     */
    private int skipped;

    /**
     * Exception created by this reader, which already tells the path and the line.
     */
    private GeometryDataException own;

    @Override
    public void layerMetadata(final String name, final Object value) throws GeometryDataException {
        if (USDFormat.META_METERS_PER_UNIT.equals(name)) {
            if (!(value instanceof Number number) || !(number.doubleValue() > 0.0)
                    || !Double.isFinite(number.doubleValue())) {
                throw invalid(USDFormat.META_METERS_PER_UNIT, value);
            }
            metersPerUnit = number.doubleValue();
        } else if (USDFormat.META_UP_AXIS.equals(name)) {
            if (USDUpAxis.Y.getToken().equals(value)) {
                upAxis = USDUpAxis.Y;
            } else if (USDUpAxis.Z.getToken().equals(value)) {
                upAxis = USDUpAxis.Z;
            } else {
                throw invalid(USDFormat.META_UP_AXIS, value);
            }
        }
    }

    @Override
    public void beginPrim(final String specifier, final String typeName, final String name,
                          final Map<String, Object> metadata) throws GeometryDataException {
        final var parent = stack.peek();
        final var kind = USDFormat.SPECIFIER_DEF.equals(specifier) && skipped == 0 ? kindOf(typeName, parent) : null;
        if (kind == null) {
            skipped++;
            return;
        }
        final var node = new Node(parent, (parent != null ? parent.path : "") + PATH_SEPARATOR + name, kind);
        switch (kind) {
            case GEOMETRY -> {
                final var type = switch (typeName) {
                    case USDFormat.TYPE_POINTS -> PrimitiveType.POINTS;
                    case USDFormat.TYPE_BASIS_CURVES -> PrimitiveType.LINES;
                    default -> PrimitiveType.TRIANGLES;
                };
                final var display = metadata.get(USDFormat.META_DISPLAY_NAME);
                node.geometry = new Geometry(type, node, display instanceof String text && !text.isEmpty() ? text
                        : name);
            }
            case MATERIAL -> node.shaders = new LinkedHashMap<>();
            default -> {
                // containers and shaders have no more to prepare
            }
        }
        stack.push(node);
    }

    @Override
    public void attribute(final String type, final String name, final boolean uniform, final Object value,
                          final Map<String, Object> metadata) throws GeometryDataException {
        final var node = stack.peek();
        if (skipped > 0 || node == null || node.kind == Kind.MATERIAL) {
            return;
        }
        if (node.kind == Kind.SHADER) {
            if (USDFormat.INFO_ID.equals(name)) {
                node.shaderId = value instanceof String text ? text : null;
            } else if (name.startsWith(USDFormat.INPUTS_PREFIX) && value != null) {
                node.inputs.put(name.substring(USDFormat.INPUTS_PREFIX.length()), value);
            }
            return;
        }
        if (name.startsWith(XFORM_OP_PREFIX) || USDFormat.ATTR_XFORM_OP_ORDER.equals(name)) {
            readTransformAttribute(node, name, value);
        } else if (node.kind == Kind.GEOMETRY) {
            final var geometry = node.geometry;
            if (USDFormat.ATTR_DOUBLE_SIDED.equals(name)) {
                geometry.doubleSided = isTrue(value);
            } else if (USDFormat.ATTR_CURVE_TYPE.equals(name) && geometry.type == PrimitiveType.LINES) {
                geometry.curveType = value instanceof String text ? text : null;
            } else {
                checkNotIndexed(name);
            }
        }
    }

    @Override
    public USDAParser.ArraySink arrayAttribute(final String type, final String name, final boolean uniform)
            throws GeometryDataException {
        final var node = stack.peek();
        if (skipped > 0 || node == null || node.kind != Kind.GEOMETRY) {
            return null;
        }
        final var geometry = node.geometry;
        checkNotIndexed(name);
        return switch (name) {
            case USDFormat.ATTR_POINTS -> floats(type, name, XYZ, null, array -> geometry.points = array);
            case USDFormat.ATTR_NORMALS -> floats(type, name, XYZ, USDFormat.INTERPOLATION_VERTEX,
                    array -> geometry.normals = array);
            case USDFormat.PRIMVAR_ST -> floats(type, name, UV, USDFormat.INTERPOLATION_CONSTANT,
                    array -> geometry.textureCoordinates = array);
            case USDFormat.PRIMVAR_ST1 -> floats(type, name, UV, USDFormat.INTERPOLATION_CONSTANT,
                    array -> geometry.secondTextureCoordinates = array);
            case USDFormat.PRIMVAR_DISPLAY_COLOR -> floats(type, name, XYZ, USDFormat.INTERPOLATION_CONSTANT,
                    array -> geometry.colors = array);
            case USDFormat.PRIMVAR_DISPLAY_OPACITY -> floats(type, name, SCALAR, USDFormat.INTERPOLATION_CONSTANT,
                    array -> geometry.opacities = array);
            case USDFormat.ATTR_FACE_VERTEX_INDICES -> geometry.type == PrimitiveType.TRIANGLES
                    ? indices(type, geometry) : null;
            case USDFormat.ATTR_FACE_VERTEX_COUNTS -> geometry.type == PrimitiveType.TRIANGLES
                    ? counts(type, name, TRIANGLE_SIZE, geometry) : null;
            case USDFormat.ATTR_CURVE_VERTEX_COUNTS -> geometry.type == PrimitiveType.LINES
                    ? counts(type, name, SEGMENT_SIZE, geometry) : null;
            default -> otherArray(type, name, geometry);
        };
    }

    @Override
    public void connection(final String name, final String targetPath) {
        final var node = stack.peek();
        if (skipped > 0 || node == null) {
            return;
        }
        if (node.kind == Kind.MATERIAL && USDFormat.OUT_SURFACE.equals(name) && node.surface == null) {
            node.surface = primOf(targetPath);
        } else if (node.kind == Kind.SHADER && name.startsWith(USDFormat.INPUTS_PREFIX)) {
            node.connections.putIfAbsent(name.substring(USDFormat.INPUTS_PREFIX.length()), targetPath);
        }
    }

    @Override
    public void relationship(final String name, final List<String> targets) {
        final var node = stack.peek();
        if (skipped == 0 && node != null && node.kind == Kind.GEOMETRY
                && USDFormat.REL_MATERIAL_BINDING.equals(name) && !targets.isEmpty()) {
            node.geometry.materialPath = targets.getFirst();
            node.geometry.materialLine = parser.getLine();
        }
    }

    @Override
    public void endPrim() throws GeometryDataException {
        if (skipped > 0) {
            skipped--;
            return;
        }
        final var node = stack.pop();
        switch (node.kind) {
            case GEOMETRY -> endGeometry(node.geometry);
            case MATERIAL -> networks.add(new USDAModel.Network(node.path, node.surface, node.shaders));
            case SHADER -> stack.peek().shaders.put(node.path, new USDAModel.Shader(node.path, node.shaderId,
                    node.inputs, node.connections));
            default -> {
                // containers only hold other prims
            }
        }
    }

    /**
     * Reads a layer. The reader cannot be used again afterwards.
     *
     * @param input text of the layer, which is not closed.
     * @return model of the layer, which owns the temporary file with the arrays and must be closed.
     * @throws IOException           if reading or staging fails.
     * @throws GeometryDataException if the layer is a USDC layer, is malformed or uses something that is not supported.
     *                               The message tells the path of the prim and the line.
     */
    public USDAModel read(final InputStream input) throws IOException, GeometryDataException {
        var done = false;
        try {
            final var pushback = new PushbackInputStream(input, USDFormat.USDC_MAGIC.length());
            checkNotCrate(pushback);
            parser = new USDAParser(pushback, this);
            staging.begin();
            parse();
            staging.end();
            final var model = buildModel();
            done = true;
            return model;
        } catch (final UncheckedIOException e) {
            throw e.getCause();
        } finally {
            if (!done) {
                staging.close();
            }
        }
    }

    /**
     * Parses the layer, adding the path of the open prim to the errors of the parser.
     *
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the layer is not valid.
     */
    private void parse() throws IOException, GeometryDataException {
        try {
            parser.parse();
        } catch (final GeometryDataException e) {
            final var open = stack.peek();
            if (e == own || open == null) {
                throw e;
            }
            throw new GeometryDataException(e.getMessage() + " (inside the prim " + open.path + CLOSE, e);
        }
    }

    /**
     * Creates the exception of something that is not acceptable, with the path of the open prim and the line.
     *
     * @param message what is wrong.
     * @return the exception to throw.
     */
    private GeometryDataException error(final String message) {
        final var open = stack.peek();
        final var where = open != null ? PRIM_INFIX + open.path : "";
        own = new GeometryDataException(LINE_PREFIX + parser.getLine() + where + MESSAGE_SEPARATOR + message);
        return own;
    }

    /**
     * Creates the exception of something that is not acceptable in a prim that is already closed.
     *
     * @param geometry prim.
     * @param message  what is wrong.
     * @return the exception to throw.
     */
    private GeometryDataException error(final Geometry geometry, final String message) {
        own = new GeometryDataException(LINE_PREFIX + parser.getLine() + PRIM_INFIX + geometry.node.path
                + MESSAGE_SEPARATOR
                + message);
        return own;
    }

    /**
     * Creates the exception of a value of the metadata of the layer that is not valid.
     *
     * @param name  name of the metadata.
     * @param value its value.
     * @return the exception to throw.
     */
    private GeometryDataException invalid(final String name, final Object value) {
        return error("Invalid " + name + MESSAGE_SEPARATOR + value);
    }

    /**
     * Checks that an attribute is not the indices of a primvar.
     *
     * @param name name of the attribute.
     * @throws GeometryDataException if it is.
     */
    private void checkNotIndexed(final String name) throws GeometryDataException {
        if (name.startsWith(USDFormat.PRIMVAR_PREFIX) && name.endsWith(INDICES_SUFFIX)) {
            throw error("Indexed primvars are not supported: " + name);
        }
    }

    /**
     * Rejects layers in the binary (crate) encoding.
     *
     * @param input stream where the first bytes can be pushed back.
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the layer is a USDC layer.
     */
    private static void checkNotCrate(final PushbackInputStream input) throws IOException, GeometryDataException {
        final var magic = USDFormat.USDC_MAGIC.getBytes(StandardCharsets.US_ASCII);
        final var buffer = new byte[magic.length];
        final var read = input.readNBytes(buffer, 0, buffer.length);
        input.unread(buffer, 0, read);
        if (read == magic.length && Arrays.equals(buffer, magic)) {
            throw new GeometryDataException("USDC layers cannot be read: only USDA text layers are supported");
        }
    }

    /**
     * Decides what a prim is.
     *
     * @param typeName type of the prim, or null.
     * @param parent   open parent, or null.
     * @return the kind, or null if the prim and its descendants are skipped.
     */
    private static Kind kindOf(final String typeName, final Node parent) {
        if (parent != null && parent.kind == Kind.MATERIAL) {
            return USDFormat.TYPE_SHADER.equals(typeName) ? Kind.SHADER : null;
        }
        if (parent != null && parent.kind == Kind.SHADER) {
            return null;
        }
        if (typeName == null) {
            return Kind.CONTAINER;
        }
        return switch (typeName) {
            case USDFormat.TYPE_XFORM, USDFormat.TYPE_SCOPE -> Kind.CONTAINER;
            case USDFormat.TYPE_MESH, USDFormat.TYPE_POINTS, USDFormat.TYPE_BASIS_CURVES -> Kind.GEOMETRY;
            case USDFormat.TYPE_MATERIAL -> Kind.MATERIAL;
            default -> null;
        };
    }

    /**
     * Reads {@code xformOp:transform} and {@code xformOpOrder} of a prim.
     *
     * @param node  open prim.
     * @param name  name of the attribute, which starts with {@code xformOp}.
     * @param value value, or null.
     * @throws GeometryDataException if it is any other transform operation or the matrix is not valid.
     */
    private void readTransformAttribute(final Node node, final String name, final Object value)
            throws GeometryDataException {
        if (USDFormat.ATTR_XFORM_OP_TRANSFORM.equals(name)) {
            if (value != null) {
                node.local = matrixOf(value);
            }
        } else if (USDFormat.ATTR_XFORM_OP_ORDER.equals(name)) {
            if (value instanceof List<?> order) {
                for (final var operation : order) {
                    checkOperation(operation);
                }
                node.transformApplies = order.size() == 1;
            }
        } else {
            throw unsupportedOperation(name);
        }
    }

    /**
     * Checks an element of {@code xformOpOrder}.
     *
     * @param operation element.
     * @throws GeometryDataException if it is not {@code xformOp:transform}.
     */
    private void checkOperation(final Object operation) throws GeometryDataException {
        if (!USDFormat.ATTR_XFORM_OP_TRANSFORM.equals(operation)) {
            throw unsupportedOperation(String.valueOf(operation));
        }
    }

    /**
     * Creates the exception of a transform operation that is not supported.
     *
     * @param operation operation.
     * @return the exception to throw.
     */
    private GeometryDataException unsupportedOperation(final String operation) {
        return error("Unsupported transform operation '" + operation + "': only " + USDFormat.ATTR_XFORM_OP_TRANSFORM
                + " is supported");
    }

    /**
     * Converts the value of a {@code matrix4d} to 16 numbers.
     *
     * @param value rows of the matrix, as given by the parser.
     * @return the numbers in the order of the file (row by row), which for row vectors is the column-major order of
     * the matrix with column vectors.
     * @throws GeometryDataException if it does not have 16 finite numbers.
     */
    private double[] matrixOf(final Object value) throws GeometryDataException {
        final var numbers = new ArrayList<Double>(MATRIX_VALUES);
        flatten(value, numbers);
        if (numbers.size() != MATRIX_VALUES) {
            throw error(USDFormat.ATTR_XFORM_OP_TRANSFORM + " must have 16 numbers");
        }
        final var result = new double[MATRIX_VALUES];
        for (var i = 0; i < MATRIX_VALUES; i++) {
            result[i] = numbers.get(i);
            if (!Double.isFinite(result[i])) {
                throw error(USDFormat.ATTR_XFORM_OP_TRANSFORM + " has a value that is not finite");
            }
        }
        return result;
    }

    /**
     * Adds the numbers of nested lists, up to a limit that stops large values.
     *
     * @param value   number or list.
     * @param numbers list where the numbers are added.
     * @throws GeometryDataException if there is something that is not a number.
     */
    private void flatten(final Object value, final List<Double> numbers) throws GeometryDataException {
        if (value instanceof Number number) {
            if (numbers.size() > MATRIX_VALUES) {
                return;
            }
            numbers.add(number.doubleValue());
        } else if (value instanceof List<?> list) {
            for (final var element : list) {
                flatten(element, numbers);
            }
        } else {
            throw error(USDFormat.ATTR_XFORM_OP_TRANSFORM + " must be a matrix of numbers");
        }
    }

    /**
     * Checks the value of a boolean attribute.
     *
     * @param value value as given by the parser ({@code 1} or {@code true}).
     * @return true if it is true.
     */
    private static boolean isTrue(final Object value) {
        if (value instanceof Number number) {
            return number.doubleValue() != 0.0;
        }
        return TRUE.equals(value);
    }

    /**
     * Creates the sink of an array of floats that is staged.
     *
     * @param type                  type of the attribute.
     * @param name                  name of the attribute.
     * @param components            components that the attribute must have.
     * @param defaultInterpolation  interpolation when the array has none, or null if it has no interpolation.
     * @param target                receives the position of the staged array.
     * @return the sink.
     * @throws GeometryDataException if the type is not supported for the attribute.
     */
    private USDAParser.ArraySink floats(final String type, final String name, final int components,
                                        final String defaultInterpolation, final Consumer<USDAModel.StagedArray> target)
            throws GeometryDataException {
        final var actual = FLOAT_TYPES.get(type);
        if (actual == null || actual != components) {
            throw error(ARRAY_PREFIX + name + "' has the type " + type + " and must have " + components
                    + " components of floats");
        }
        return new FloatSink(name, components, defaultInterpolation, target);
    }

    /**
     * Creates the sink of an array that is not one of the standard ones: other float primvars are staged and the rest
     * is skipped.
     *
     * @param type     type of the attribute.
     * @param name     name of the attribute.
     * @param geometry prim.
     * @return the sink, or null to skip the array.
     */
    private USDAParser.ArraySink otherArray(final String type, final String name, final Geometry geometry) {
        final var components = FLOAT_TYPES.get(type);
        if (components == null || !name.startsWith(USDFormat.PRIMVAR_PREFIX)) {
            return null;
        }
        final var primvar = name.substring(USDFormat.PRIMVAR_PREFIX.length());
        return new FloatSink(name, components, USDFormat.INTERPOLATION_CONSTANT,
                array -> geometry.attributes.add(new USDAModel.NamedArray(primvar, array)));
    }

    /**
     * Creates the sink of the indices of the faces.
     *
     * @param type     type of the attribute.
     * @param geometry prim.
     * @return the sink.
     * @throws GeometryDataException if the type is not {@code int[]}.
     */
    private USDAParser.ArraySink indices(final String type, final Geometry geometry) throws GeometryDataException {
        if (!USDFormat.TYPE_INT_ARRAY.equals(type)) {
            throw error(ARRAY_PREFIX + USDFormat.ATTR_FACE_VERTEX_INDICES + MUST_BE_OF_TYPE
                    + USDFormat.TYPE_INT_ARRAY);
        }
        return new IndexSink(geometry);
    }

    /**
     * Creates the sink of the counts of the vertices of faces or curves.
     *
     * @param type     type of the attribute.
     * @param name     name of the attribute.
     * @param expected the only count that is accepted.
     * @param geometry prim.
     * @return the sink.
     * @throws GeometryDataException if the type is not {@code int[]}.
     */
    private USDAParser.ArraySink counts(final String type, final String name, final int expected,
                                        final Geometry geometry) throws GeometryDataException {
        if (!USDFormat.TYPE_INT_ARRAY.equals(type)) {
            throw error(ARRAY_PREFIX + name + MUST_BE_OF_TYPE + USDFormat.TYPE_INT_ARRAY);
        }
        return new CountSink(name, expected, geometry);
    }

    /**
     * Checks a prim that has been read and keeps it.
     *
     * @param geometry prim that ends.
     * @throws GeometryDataException if the prim is not consistent.
     */
    private void endGeometry(final Geometry geometry) throws GeometryDataException {
        final var points = geometry.points;
        final var type = geometry.type;
        final var hasTopology = type != PrimitiveType.POINTS && (geometry.counted >= 0 || geometry.indices != null);
        if (points == null && !hasTopology || points != null && points.count() == 0) {
            return;
        }
        if (points == null) {
            throw error(geometry, MISSING + USDFormat.ATTR_POINTS);
        }
        switch (type) {
            case TRIANGLES -> checkMesh(geometry, points);
            case LINES -> checkCurves(geometry, points);
            default -> {
                // points need nothing else
            }
        }
        final var vertices = points.elements();
        checkElements(geometry, USDFormat.ATTR_NORMALS, geometry.normals, vertices);
        checkElements(geometry, USDFormat.PRIMVAR_ST, geometry.textureCoordinates, vertices);
        checkElements(geometry, USDFormat.PRIMVAR_ST1, geometry.secondTextureCoordinates, vertices);
        checkElements(geometry, USDFormat.PRIMVAR_DISPLAY_COLOR, geometry.colors, vertices);
        checkElements(geometry, USDFormat.PRIMVAR_DISPLAY_OPACITY, geometry.opacities, vertices);
        for (final var attribute : geometry.attributes) {
            checkElements(geometry, USDFormat.PRIMVAR_PREFIX + attribute.name(), attribute.array(), vertices);
        }
        geometries.add(geometry);
    }

    /**
     * Checks the topology of a mesh.
     *
     * @param geometry prim.
     * @param points   its points.
     * @throws GeometryDataException if it is missing or inconsistent.
     */
    private void checkMesh(final Geometry geometry, final USDAModel.StagedArray points) throws GeometryDataException {
        if (geometry.counted < 0) {
            throw error(geometry, MISSING + USDFormat.ATTR_FACE_VERTEX_COUNTS);
        }
        if (geometry.indices == null) {
            throw error(geometry, MISSING + USDFormat.ATTR_FACE_VERTEX_INDICES);
        }
        if (geometry.indices.count() != geometry.counted * TRIANGLE_SIZE) {
            throw error(geometry, USDFormat.ATTR_FACE_VERTEX_INDICES + " has " + geometry.indices.count()
                    + " values but the faces need " + geometry.counted * TRIANGLE_SIZE);
        }
        if (geometry.maxIndex >= points.elements()) {
            throw error(geometry, USDFormat.ATTR_FACE_VERTEX_INDICES + " refers to the vertex " + geometry.maxIndex
                    + " but there are " + points.elements() + " points");
        }
    }

    /**
     * Checks the topology of a set of curves.
     *
     * @param geometry prim.
     * @param points   its points.
     * @throws GeometryDataException if it is missing, not linear or inconsistent.
     */
    private void checkCurves(final Geometry geometry, final USDAModel.StagedArray points) throws GeometryDataException {
        if (!USDFormat.CURVE_LINEAR.equals(geometry.curveType)) {
            throw error(geometry, "Only linear curves are supported, and " + USDFormat.ATTR_CURVE_TYPE + " is "
                    + geometry.curveType);
        }
        if (geometry.counted < 0) {
            throw error(geometry, MISSING + USDFormat.ATTR_CURVE_VERTEX_COUNTS);
        }
        if (points.elements() != geometry.counted * SEGMENT_SIZE) {
            throw error(geometry, "There are " + points.elements() + " points but the segments need "
                    + geometry.counted * SEGMENT_SIZE);
        }
    }

    /**
     * Checks that an array has one element for each vertex, or one for the whole prim if it is constant.
     *
     * @param geometry prim.
     * @param name     name of the attribute.
     * @param array    staged array, or null.
     * @param vertices number of vertices.
     * @throws GeometryDataException if the number of elements is not the expected one.
     */
    private void checkElements(final Geometry geometry, final String name, final USDAModel.StagedArray array,
                               final long vertices) throws GeometryDataException {
        if (array == null) {
            return;
        }
        final var expected = array.constant() ? CONSTANT_ELEMENTS : vertices;
        if (array.elements() != expected) {
            throw error(geometry, ARRAY_PREFIX + name + HAS + array.elements() + " elements and must have "
                    + expected);
        }
    }

    /**
     * Builds the model when the layer has been read.
     *
     * @return the model.
     * @throws GeometryDataException if a prim is bound to a material that does not exist, or a texture is not
     *                               supported.
     */
    private USDAModel buildModel() throws GeometryDataException {
        final var byPath = new HashMap<String, USDAModel.Network>();
        for (final var network : networks) {
            byPath.putIfAbsent(network.path(), network);
        }
        final var builder = new USDAMaterialBuilder();
        final var materials = new HashMap<String, Material>();
        final var vertexColorsOnly = new HashSet<String>();
        final var primitives = new ArrayList<USDAModel.Primitive>(geometries.size());
        for (final var geometry : geometries) {
            final var bound = geometry.materialPath;
            if (bound != null && !materials.containsKey(bound) && !vertexColorsOnly.contains(bound)) {
                final var network = byPath.get(bound);
                if (network == null) {
                    throw new GeometryDataException(LINE_PREFIX + geometry.materialLine + PRIM_INFIX
                            + geometry.node.path
                            + MESSAGE_SEPARATOR + "the material " + bound + " is not a Material prim of the layer");
                }
                final var material = builder.build(network);
                if (material == null) {
                    vertexColorsOnly.add(bound);
                } else {
                    materials.put(bound, material);
                }
            }
            if (bound != null && geometry.doubleSided && materials.containsKey(bound)) {
                materials.get(bound).setDoubleSided(true);
            }
        }
        for (final var geometry : geometries) {
            primitives.add(primitiveOf(geometry, materials.containsKey(geometry.materialPath)));
        }
        return new USDAModel(metersPerUnit, upAxis, primitives, networks, materials, builder.getImages(), staging);
    }

    /**
     * Converts a prim that was read into its record.
     *
     * @param geometry prim.
     * @param material true if it is bound to a material that is in the model.
     * @return the record.
     */
    private static USDAModel.Primitive primitiveOf(final Geometry geometry, final boolean material) {
        return new USDAModel.Primitive(geometry.type, geometry.node.path, geometry.name, globalOf(geometry.node),
                geometry.points, geometry.normals, geometry.textureCoordinates, geometry.secondTextureCoordinates,
                geometry.colors, geometry.opacities, geometry.indices, geometry.attributes,
                material ? geometry.materialPath : null, geometry.doubleSided);
    }

    /**
     * Composes the transforms of a prim and its ancestors.
     *
     * @param node prim.
     * @return 4x4 matrix with column vectors, in column-major order, or null if no prim of the chain has a transform.
     */
    private static double[] globalOf(final Node node) {
        final var parent = node.parent != null ? globalOf(node.parent) : null;
        final var local = node.transformApplies ? node.local : null;
        if (parent == null) {
            return local;
        }
        return local == null ? parent : GLTFScene.multiply(parent, local);
    }

    /**
     * Gets the path of the prim of the path of an output.
     *
     * @param output path such as {@code /Root/Mat/Surface.outputs:surface}.
     * @return the path without the attribute.
     */
    private static String primOf(final String output) {
        final var dot = output.lastIndexOf('.');
        return dot < 0 ? output : output.substring(0, dot);
    }

    /**
     * Kind of a prim that is read.
     */
    private enum Kind {

        /**
         * {@code Xform}, {@code Scope} or a prim without type.
         */
        CONTAINER,

        /**
         * {@code Mesh}, {@code Points} or {@code BasisCurves}.
         */
        GEOMETRY,

        /**
         * {@code Material}.
         */
        MATERIAL,

        /**
         * {@code Shader} inside a material.
         */
        SHADER
    }

    /**
     * Prim that is open, or an ancestor of a geometry prim.
     */
    private static final class Node {

        /**
         * Parent, or null for a root prim.
         */
        private final Node parent;

        /**
         * Path of the prim.
         */
        private final String path;

        /**
         * Kind of prim.
         */
        private final Kind kind;

        /**
         * Values of {@code xformOp:transform} in the order of the file, or null.
         */
        private double[] local;

        /**
         * True if {@code xformOpOrder} applies {@code xformOp:transform}.
         */
        private boolean transformApplies;

        /**
         * Geometry, for a geometry prim.
         */
        private Geometry geometry;

        /**
         * Path of the shader of {@code outputs:surface}, for a material.
         */
        private String surface;

        /**
         * Shaders by path, for a material.
         */
        private Map<String, USDAModel.Shader> shaders;

        /**
         * {@code info:id}, for a shader.
         */
        private String shaderId;

        /**
         * Values of the inputs, for a shader.
         */
        private final Map<String, Object> inputs = new LinkedHashMap<>();

        /**
         * Connections of the inputs, for a shader.
         */
        private final Map<String, String> connections = new LinkedHashMap<>();

        /**
         * Constructor.
         *
         * @param parent parent, or null.
         * @param path   path of the prim.
         * @param kind   kind of prim.
         */
        Node(final Node parent, final String path, final Kind kind) {
            this.parent = parent;
            this.path = path;
            this.kind = kind;
        }
    }

    /**
     * Geometry prim while it is read.
     */
    private static final class Geometry {

        /**
         * Type of the primitives.
         */
        private final PrimitiveType type;

        /**
         * Open prim.
         */
        private final Node node;

        /**
         * Name of the chunk.
         */
        private final String name;

        /**
         * Positions.
         */
        private USDAModel.StagedArray points;

        /**
         * Normals.
         */
        private USDAModel.StagedArray normals;

        /**
         * First set of texture coordinates.
         */
        private USDAModel.StagedArray textureCoordinates;

        /**
         * Second set of texture coordinates.
         */
        private USDAModel.StagedArray secondTextureCoordinates;

        /**
         * Colors.
         */
        private USDAModel.StagedArray colors;

        /**
         * Opacities.
         */
        private USDAModel.StagedArray opacities;

        /**
         * Indices of the faces.
         */
        private USDAModel.StagedArray indices;

        /**
         * Other primvars.
         */
        private final List<USDAModel.NamedArray> attributes = new ArrayList<>();

        /**
         * Path of the material, or null.
         */
        private String materialPath;

        /**
         * Line where the material binding was read.
         */
        private long materialLine;

        /**
         * True if the prim is double sided.
         */
        private boolean doubleSided;

        /**
         * Type of the curves.
         */
        private String curveType;

        /**
         * Number of faces or segments counted, or -1 if their counts were not read.
         */
        private long counted = -1;

        /**
         * Largest index of the faces, or -1.
         */
        private long maxIndex = -1;

        /**
         * Constructor.
         *
         * @param type type of the primitives.
         * @param node open prim.
         * @param name name of the chunk.
         */
        Geometry(final PrimitiveType type, final Node node, final String name) {
            this.type = type;
            this.node = node;
            this.name = name;
        }
    }

    /**
     * Sink that stages an array of floats.
     */
    private final class FloatSink implements USDAParser.ArraySink {

        /**
         * Name of the attribute.
         */
        private final String name;

        /**
         * Components of each element.
         */
        private final int components;

        /**
         * Interpolation when the attribute has none, or null if it has no interpolation.
         */
        private final String defaultInterpolation;

        /**
         * Receives the position of the array.
         */
        private final Consumer<USDAModel.StagedArray> target;

        /**
         * Position of the first value.
         */
        private final long offset = staging.position();

        /**
         * Number of values received.
         */
        private long count;

        /**
         * Constructor.
         *
         * @param name                 name of the attribute.
         * @param components           components of each element.
         * @param defaultInterpolation interpolation when it is not declared, or null if it has none.
         * @param target               receives the position of the array.
         */
        FloatSink(final String name, final int components, final String defaultInterpolation,
                  final Consumer<USDAModel.StagedArray> target) {
            this.name = name;
            this.components = components;
            this.defaultInterpolation = defaultInterpolation;
            this.target = target;
        }

        @Override
        public void integer(final long value) throws GeometryDataException {
            put(value);
        }

        @Override
        public void number(final double value) throws GeometryDataException {
            put(value);
        }

        @Override
        public void end(final Map<String, Object> metadata) throws GeometryDataException {
            if (count % components != 0) {
                throw error(ARRAY_PREFIX + name + HAS + count + " values, which are not whole elements of "
                        + components);
            }
            var constant = false;
            if (defaultInterpolation != null) {
                final var interpolation = metadata.getOrDefault(USDFormat.META_INTERPOLATION, defaultInterpolation);
                if (USDFormat.INTERPOLATION_CONSTANT.equals(interpolation)) {
                    constant = true;
                } else if (!USDFormat.INTERPOLATION_VERTEX.equals(interpolation) && !VARYING.equals(interpolation)) {
                    throw error(ARRAY_PREFIX + name + "' has the interpolation " + interpolation
                            + ", and only vertex and constant are supported");
                }
            }
            target.accept(new USDAModel.StagedArray(offset, count, components, constant));
        }

        /**
         * Stages a value.
         *
         * @param value value.
         * @throws GeometryDataException if it is not finite as a float.
         */
        private void put(final double value) throws GeometryDataException {
            final var converted = (float) value;
            if (!Float.isFinite(converted)) {
                throw error(ARRAY_PREFIX + name + "' has a value that is not finite: " + value);
            }
            try {
                staging.putFloat(converted);
            } catch (final IOException e) {
                throw new UncheckedIOException(e);
            }
            count++;
        }
    }

    /**
     * Sink that stages the indices of the faces.
     */
    private final class IndexSink implements USDAParser.ArraySink {

        /**
         * Prim that is read.
         */
        private final Geometry geometry;

        /**
         * Position of the first value.
         */
        private final long offset = staging.position();

        /**
         * Number of values received.
         */
        private long count;

        /**
         * Largest value received.
         */
        private long max = -1;

        /**
         * Constructor.
         *
         * @param geometry prim that is read.
         */
        IndexSink(final Geometry geometry) {
            this.geometry = geometry;
        }

        @Override
        public void integer(final long value) throws GeometryDataException {
            if (value < 0 || value > Integer.MAX_VALUE) {
                throw error(ARRAY_PREFIX + USDFormat.ATTR_FACE_VERTEX_INDICES + "' has an invalid index: " + value);
            }
            try {
                staging.putInt((int) value);
            } catch (final IOException e) {
                throw new UncheckedIOException(e);
            }
            max = Math.max(max, value);
            count++;
        }

        @Override
        public void number(final double value) throws GeometryDataException {
            throw error(ARRAY_PREFIX + USDFormat.ATTR_FACE_VERTEX_INDICES + NOT_INTEGER + value);
        }

        @Override
        public void end(final Map<String, Object> metadata) {
            geometry.indices = new USDAModel.StagedArray(offset, count, SCALAR, false);
            geometry.maxIndex = max;
        }
    }

    /**
     * Sink that checks the counts of vertices of faces or curves, without keeping them.
     */
    private final class CountSink implements USDAParser.ArraySink {

        /**
         * Name of the attribute.
         */
        private final String name;

        /**
         * The only count that is accepted.
         */
        private final int expected;

        /**
         * Prim that is read.
         */
        private final Geometry geometry;

        /**
         * Number of counts received.
         */
        private long count;

        /**
         * Constructor.
         *
         * @param name     name of the attribute.
         * @param expected the only count that is accepted.
         * @param geometry prim that is read.
         */
        CountSink(final String name, final int expected, final Geometry geometry) {
            this.name = name;
            this.expected = expected;
            this.geometry = geometry;
        }

        @Override
        public void integer(final long value) throws GeometryDataException {
            if (value != expected) {
                throw error(ARRAY_PREFIX + name + "' has the count " + value + " at the position " + count
                        + " and only " + expected + " is supported (" + (expected == TRIANGLE_SIZE ? "triangles"
                        : "linear curves of segments") + CLOSE);
            }
            count++;
        }

        @Override
        public void number(final double value) throws GeometryDataException {
            throw error(ARRAY_PREFIX + name + NOT_INTEGER + value);
        }

        @Override
        public void end(final Map<String, Object> metadata) {
            geometry.counted = count;
        }
    }
}
