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
import java.io.UncheckedIOException;
import java.nio.channels.FileChannel;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.LongConsumer;
import java.util.function.Supplier;
import java.util.stream.DoubleStream;
import java.util.stream.Stream;

/**
 * Reads the structure of a USD layer, in text (USDA) or binary (USDC), written by this library (and the usual layers
 * around that subset) into a {@link USDAModel}, without building chunks: that is done later from the model.
 * <p>
 * It is a handler of {@link USDAParser}. The numeric arrays of {@code Mesh}, {@code Points} and linear
 * {@code BasisCurves} prims ({@code points}, {@code normals}, {@code primvars:normals}, {@code primvars:st},
 * {@code primvars:st1}, {@code primvars:displayColor}, {@code primvars:displayOpacity}, any other float primvar, the
 * indices of the primvars, {@code faceVertexCounts}, {@code faceVertexIndices} and the face indices of the
 * {@code GeomSubset} prims) are staged, value by value, in one {@link ChunkStaging}; {@code curveVertexCounts} are
 * checked while they are read and never kept. The heap only holds the structure: one small record for each prim.
 * <p>
 * Faces of any size are read, faces with fewer than 3 corners having no triangles, with every interpolation
 * ({@code vertex}, {@code varying}, {@code faceVarying}, {@code uniform} and {@code constant}), indexed primvars,
 * {@code leftHanded} meshes and the {@code GeomSubset} children of a mesh that bind a material to some of its faces
 * ({@code elementType = "face"} and {@code familyName = "materialBind"}; other subsets are ignored). A prim that needs
 * more than what a chunk can be built from has a {@linkplain USDAModel.Primitive#topology() topology}. Primvars other
 * than the standard ones are ignored if their {@code elementSize} is not 1 or if they are constant and have several
 * elements. {@code normal3f[] primvars:normals} wins over {@code normals}. Arrays that are not numeric are skipped,
 * except {@code xformOpOrder}. The time samples of {@code points} and {@code normals} are read too: an animated reading
 * stages all of them in a second {@link ChunkStaging}, and both readings use the earliest one as the value of an
 * attribute without default value. An animated reading fails if a sample that it uses is blocked or has a number of
 * elements that differs from that of the value of its attribute. Subdivision surfaces are read as their control mesh:
 * {@code subdivisionScheme} is not used. {@code holeIndices} are not used either, and a material bound to an ancestor of
 * a prim is not inherited.
 * <p>
 * {@code Xform}, {@code Scope} and typeless prims are traversed, and the transform of each of them, given by
 * {@link USDATransform}, is composed with the one of its ancestors with
 * {@link GLTFScene#multiply(double[], double[])}, unless it resets the stack. Prims of any other type, with their
 * descendants, and {@code over} and {@code class} prims are skipped. A {@code Material} prim and the {@code Shader}
 * prims in it are read as a network, and {@link USDAMaterialBuilder} turns the networks that geometry prims and their
 * subsets are bound to into {@link Material}s, one for each network, shared by its prims.
 * <p>
 * The {@code SkelRoot} prim is a container too. Of the time samples, a reading that is not animated only uses the
 * earliest one of the attributes without default value: points, normals, transform operations, {@code doubleSided} and
 * the inputs of shaders. Those of the other attributes are skipped, except the ones of topology, primvars and
 * {@code xformOpOrder}, which are not supported. {@code Camera}, {@code Skeleton}, {@code SkelAnimation} and
 * {@code BlendShape} prims are skipped.
 * <p>
 * An animated reading also reads those prims and keeps, for {@link USDAModel#getStructure()}, the hierarchy, the time
 * samples of transform operations, {@code visibility}, cameras, colours of materials and skeletal animations, the
 * binding of UsdSkel and the times of the layer. Arrays of influences and blend shapes are staged, and influences never
 * are extra attributes. Geometry inside a prim that a static reading skips is skipped too, so both give the same
 * primitives. {@code dualQuaternion} skinning is not supported. {@code USDZReader} reads with animation when it is
 * enabled, and then builds the scene with {@link USDASceneBuilder}, which makes a vertex animation of each prim with
 * samples of points or normals. A vertex animation gives the values of every vertex at each frame, so a skinning shader
 * cannot play it, and it cannot be combined with a skin or blend shapes. The scene owns the frames and must be closed by
 * whoever receives it.
 * <p>
 * The reader fails with a {@link GeometryDataException} that tells the path of the prim and the line, and that names
 * what is wrong or not supported, on: arrays whose length does not match their interpolation, unknown
 * interpolations, indices out of range, curves that are not linear or whose segments have more than two points,
 * transform operations that are missing, not supported or have no inverse, and (through {@link USDAParser}) references,
 * payloads, variants, time samples that are not supported and the other composition arcs. The units and the up axis
 * that the layer does not declare are the fallbacks of USD ({@value #FALLBACK_METERS_PER_UNIT} and {@code Y}).
 * <p>
 * Instances read one layer: {@link #read(InputStream)}, for text, or {@link #read(Path, long, long, LongConsumer)},
 * for a binary layer, is called once. A binary layer is parsed by {@code USDCParser}, which calls this reader as
 * {@link USDAParser} does; its errors tell the path of the prim or property and no line.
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
     * Start of the location of an error that has no line.
     */
    private static final String PRIM_PREFIX = "Prim ";

    /**
     * Text between the line and the path of the prim in the location of an error.
     */
    private static final String PRIM_INFIX = ", prim ";

    /**
     * Separator between the location of an error and its message.
     */
    private static final String MESSAGE_SEPARATOR = ": ";

    /**
     * Text between the name of an array and its interpolation, when it is unknown.
     */
    private static final String UNKNOWN_INTERPOLATION = "' has the unknown interpolation ";

    /**
     * Value of a boolean attribute that is true.
     */
    private static final String TRUE = "true";

    /**
     * Start of the message about a value that is not valid.
     */
    private static final String INVALID = "Invalid ";

    /**
     * Separator of the names of prims in a path.
     */
    private static final String PATH_SEPARATOR = "/";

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
     * Text between the number of elements of an array and the expected one.
     */
    private static final String MUST_HAVE = " elements and must have ";

    /**
     * Text before the number of what exists, when an index is out of range.
     */
    private static final String AND_THERE_ARE = " and there are ";

    /**
     * Text before the position of a count that is wrong.
     */
    private static final String AT_THE_POSITION = " at the position ";

    /**
     * Number of values of a matrix.
     */
    private static final int MATRIX_VALUES = 16;

    /**
     * Attributes of geometry that give its topology, whose time samples are not supported.
     */
    private static final Set<String> TOPOLOGY_ATTRIBUTES = Set.of(USDFormat.ATTR_FACE_VERTEX_COUNTS,
            USDFormat.ATTR_FACE_VERTEX_INDICES, USDFormat.ATTR_CURVE_VERTEX_COUNTS, USDFormat.ATTR_ORIENTATION,
            USDFormat.ATTR_CURVE_TYPE);

    /**
     * Attributes of a subset whose time samples are not supported.
     */
    private static final Set<String> SUBSET_ATTRIBUTES = Set.of(USDFormat.ATTR_INDICES, USDFormat.ATTR_ELEMENT_TYPE,
            USDFormat.ATTR_FAMILY_NAME);

    /**
     * Inputs of a surface that can be animated.
     */
    private static final Set<String> ANIMATED_INPUTS = Set.of(USDFormat.INPUT_DIFFUSE_COLOR, USDFormat.INPUT_OPACITY,
            USDFormat.INPUT_EMISSIVE_COLOR);

    /**
     * Attributes of a camera that it uses.
     */
    private static final Set<String> CAMERA_ATTRIBUTES = Set.of("projection", "focalLength", "horizontalAperture",
            "verticalAperture", "horizontalApertureOffset", "verticalApertureOffset", "clippingRange");

    /**
     * Arrays of a skeletal animation that can be animated.
     */
    private static final Set<String> SKEL_ANIMATION_ARRAYS = Set.of(USDFormat.ATTR_TRANSLATIONS,
            USDFormat.ATTR_ROTATIONS, USDFormat.ATTR_SCALES, USDFormat.ATTR_BLEND_SHAPE_WEIGHTS);

    /**
     * Attributes of a skeleton.
     */
    private static final Set<String> SKELETON_ATTRIBUTES = Set.of(USDFormat.ATTR_JOINTS,
            USDFormat.ATTR_BIND_TRANSFORMS, USDFormat.ATTR_REST_TRANSFORMS);

    /**
     * Attributes of a blend shape.
     */
    private static final Set<String> BLEND_SHAPE_ATTRIBUTES = Set.of(USDFormat.ATTR_OFFSETS,
            USDFormat.ATTR_NORMAL_OFFSETS, USDFormat.ATTR_POINT_INDICES);

    /**
     * Attributes of UsdSkel, and visibility, whose default values are kept.
     */
    private static final Set<String> KEPT_ATTRIBUTES = Set.of(USDFormat.ATTR_VISIBILITY, USDFormat.ATTR_JOINTS,
            USDFormat.ATTR_BLEND_SHAPES, USDFormat.ATTR_SKEL_JOINTS, USDFormat.ATTR_SKEL_BLEND_SHAPES,
            USDFormat.ATTR_SKINNING_METHOD, USDFormat.PRIMVAR_GEOM_BIND_TRANSFORM);

    /**
     * Arrays of tokens that are kept.
     */
    private static final Set<String> KEPT_TOKEN_ARRAYS = Set.of(USDFormat.ATTR_JOINTS, USDFormat.ATTR_BLEND_SHAPES,
            USDFormat.ATTR_SKEL_JOINTS, USDFormat.ATTR_SKEL_BLEND_SHAPES);

    /**
     * Relationships of UsdSkel that are kept.
     */
    private static final Set<String> KEPT_RELATIONSHIPS = Set.of(USDFormat.REL_SKELETON,
            USDFormat.REL_ANIMATION_SOURCE, USDFormat.REL_BLEND_SHAPE_TARGETS);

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
     * Staging where the frames of the samples of points and normals are written, used by an animated reading.
     */
    private final ChunkStaging frames = new ChunkStaging();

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
     * True to keep what the scene of an animated reading needs.
     */
    private final boolean animation;

    /**
     * Number of joint influences to be kept for each point.
     */
    private final int influencesPerVertex;

    /**
     * Prims that give or animate nodes, in the order of the layer.
     */
    private final List<USDAPrim> prims = new ArrayList<>();

    /**
     * Metadata of the layer with its times.
     */
    private final Map<String, Object> times = new HashMap<>();

    /**
     * Time code of the earliest sample that animates something.
     */
    private double earliest = Double.POSITIVE_INFINITY;

    /**
     * Time code of the latest sample that animates something.
     */
    private double latest = Double.NEGATIVE_INFINITY;

    /**
     * True when the text of the layer has been parsed.
     */
    private boolean parsed;

    /**
     * True when the staging of the frames has been started.
     */
    private boolean framesStarted;

    /**
     * Gives the location in the layer of what is being read, to start error messages: the line of a text layer, or an
     * empty text for a layer without lines, where the path of the prim is enough.
     */
    private Supplier<String> location = () -> "";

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

    /**
     * Constructor of a reader that reads layers as static.
     */
    public USDASceneReader() {
        animation = false;
        influencesPerVertex = 0;
    }

    /**
     * Constructor.
     *
     * @param animation           true to also read what animates the layer, so that its scene can be built.
     * @param influencesPerVertex number of joint influences to be kept for each point, at least 1. It is only used with
     *                            animation.
     * @throws IllegalArgumentException if there is animation and the number of influences is lower than 1.
     */
    public USDASceneReader(final boolean animation, final int influencesPerVertex) {
        if (animation && influencesPerVertex < 1) {
            throw new IllegalArgumentException("influencesPerVertex must be at least 1: " + influencesPerVertex);
        }
        this.animation = animation;
        this.influencesPerVertex = influencesPerVertex;
    }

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
        } else if (USDFormat.META_TIME_CODES_PER_SECOND.equals(name)
                || USDFormat.META_FRAMES_PER_SECOND.equals(name)
                || USDFormat.META_START_TIME_CODE.equals(name) || USDFormat.META_END_TIME_CODE.equals(name)) {
            times.put(name, value);
        }
    }

    @Override
    public boolean isArraySkipped(final String type, final String name) {
        return !(USDFormat.ATTR_XFORM_OP_ORDER.equals(name)
                || animation && skipped == 0 && KEPT_TOKEN_ARRAYS.contains(name));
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
        final var path = (parent != null ? parent.path : "") + PATH_SEPARATOR + name;
        final var display = metadata.get(USDFormat.META_DISPLAY_NAME) instanceof String text && !text.isEmpty()
                ? text : name;
        final var node = new Node(parent, path, kind, new USDATransform(message -> errorOf(path, message)));
        if (animation) {
            node.prim = newPrim(node, typeName, display);
        }
        switch (kind) {
            case GEOMETRY -> {
                final var type = switch (typeName) {
                    case USDFormat.TYPE_POINTS -> PrimitiveType.POINTS;
                    case USDFormat.TYPE_BASIS_CURVES -> PrimitiveType.LINES;
                    default -> PrimitiveType.TRIANGLES;
                };
                node.geometry = new Geometry(type, node, display);
            }
            case SUBSET -> node.subset = new Subset(node.path);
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
        if (node.kind == Kind.SUBSET) {
            if (USDFormat.ATTR_ELEMENT_TYPE.equals(name)) {
                node.subset.faces = value == null || USDFormat.ELEMENT_TYPE_FACE.equals(value);
            } else if (USDFormat.ATTR_FAMILY_NAME.equals(name)) {
                node.subset.materialBind = USDFormat.FAMILY_MATERIAL_BIND.equals(value);
            }
            return;
        }
        if (node.prim != null && value != null) {
            keep(node.prim, name, value);
        }
        if (USDFormat.ATTR_XFORM_OP_ORDER.equals(name)) {
            node.transform.setOrder(value);
        } else if (name.startsWith(XFORM_OP_PREFIX)) {
            node.transform.put(name, value);
        } else if (node.kind == Kind.GEOMETRY) {
            final var geometry = node.geometry;
            if (USDFormat.ATTR_DOUBLE_SIDED.equals(name)) {
                geometry.doubleSided = value != null ? isTrue(value) : null;
            } else if (USDFormat.ATTR_NORMALS.equals(name)) {
                geometry.declareNormalsInterpolation(metadata);
            } else if (USDFormat.ATTR_CURVE_TYPE.equals(name) && geometry.type == PrimitiveType.LINES) {
                geometry.curveType = value instanceof String text ? text : null;
            } else if (USDFormat.ATTR_ORIENTATION.equals(name) && geometry.type == PrimitiveType.TRIANGLES) {
                geometry.leftHanded = USDFormat.ORIENTATION_LEFT_HANDED.equals(value);
            }
        }
    }

    @Override
    public USDAParser.ArraySink arrayAttribute(final String type, final String name, final boolean uniform)
            throws GeometryDataException {
        final var node = stack.peek();
        if (skipped > 0 || node == null) {
            return null;
        }
        if (node.kind == Kind.SUBSET) {
            return USDFormat.ATTR_INDICES.equals(name)
                    ? integers(type, name, array -> node.subset.indices = array) : null;
        }
        if (node.kind != Kind.GEOMETRY) {
            return node.prim != null ? primArray(node.prim, type, name) : null;
        }
        final var geometry = node.geometry;
        if (name.startsWith(USDFormat.PRIMVAR_SKEL_PREFIX)) {
            return node.prim != null ? influenceArray(node, type, name) : null;
        }
        if (name.startsWith(USDFormat.PRIMVAR_PREFIX) && name.endsWith(INDICES_SUFFIX)) {
            final var primvar = name.substring(0, name.length() - INDICES_SUFFIX.length());
            return integers(type, name, array -> geometry.primvarIndices.put(primvar, array));
        }
        if (USDFormat.PRIMVAR_NORMALS.equals(name) && USDFormat.TYPE_NORMAL3F_ARRAY.equals(type)) {
            return floats(type, name, XYZ, USDAModel.Interpolation.CONSTANT, array -> geometry.primvarNormals = array);
        }
        return switch (name) {
            case USDFormat.ATTR_POINTS -> floats(type, name, XYZ, null, array -> geometry.points = array);
            case USDFormat.ATTR_NORMALS -> floats(type, name, XYZ, USDAModel.Interpolation.VERTEX,
                    array -> geometry.normals = array);
            case USDFormat.PRIMVAR_ST -> floats(type, name, UV, USDAModel.Interpolation.CONSTANT,
                    array -> geometry.textureCoordinates = array);
            case USDFormat.PRIMVAR_ST1 -> floats(type, name, UV, USDAModel.Interpolation.CONSTANT,
                    array -> geometry.secondTextureCoordinates = array);
            case USDFormat.PRIMVAR_DISPLAY_COLOR -> floats(type, name, XYZ, USDAModel.Interpolation.CONSTANT,
                    array -> geometry.colors = array);
            case USDFormat.PRIMVAR_DISPLAY_OPACITY -> floats(type, name, SCALAR, USDAModel.Interpolation.CONSTANT,
                    array -> geometry.opacities = array);
            case USDFormat.ATTR_FACE_VERTEX_INDICES -> geometry.type == PrimitiveType.TRIANGLES
                    ? integers(type, name, array -> geometry.indices = array) : null;
            case USDFormat.ATTR_FACE_VERTEX_COUNTS -> geometry.type == PrimitiveType.TRIANGLES
                    ? faceCounts(type, geometry) : null;
            case USDFormat.ATTR_CURVE_VERTEX_COUNTS -> geometry.type == PrimitiveType.LINES
                    ? curveCounts(type, geometry) : null;
            default -> otherArray(type, name, geometry);
        };
    }

    @Override
    public USDAParser.TimeSampleSink timeSamples(final String type, final String name, final boolean uniform)
            throws GeometryDataException {
        final var node = stack.peek();
        if (skipped > 0 || node == null) {
            return USDAParser.SKIPPED_SAMPLES;
        }
        return switch (node.kind) {
            case MATERIAL -> USDAParser.SKIPPED_SAMPLES;
            case SHADER -> inputSamples(node, name);
            case SUBSET -> SUBSET_ATTRIBUTES.contains(name) ? null : USDAParser.SKIPPED_SAMPLES;
            case GEOMETRY -> geometrySamples(type, name, node);
            default -> primSamples(name, node);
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
        if (skipped == 0 && node != null && node.prim != null && KEPT_RELATIONSHIPS.contains(name)) {
            node.prim.put(name, List.copyOf(targets));
        }
        if (skipped > 0 || node == null || !USDFormat.REL_MATERIAL_BINDING.equals(name) || targets.isEmpty()) {
            return;
        }
        if (node.kind == Kind.GEOMETRY) {
            node.geometry.materialPath = targets.getFirst();
            node.geometry.materialLocation = location.get();
        } else if (node.kind == Kind.SUBSET) {
            node.subset.materialPath = targets.getFirst();
            node.subset.materialLocation = location.get();
        }
    }

    @Override
    public void endPrim() throws GeometryDataException {
        if (skipped > 0) {
            skipped--;
            return;
        }
        // the transform is composed while the prim is open, so that errors tell its path
        final var open = stack.peek();
        open.local = open.transform.matrix();
        final var node = stack.pop();
        switch (node.kind) {
            case GEOMETRY -> {
                if (node.prim != null) {
                    endBinding(node);
                }
                endGeometry(node.geometry);
            }
            case SUBSET -> {
                if (node.subset.isMaterialSubset()) {
                    node.parent.geometry.subsets.add(node.subset);
                }
            }
            case MATERIAL -> networks.add(new USDAModel.Network(node.path, node.surface, node.shaders));
            case SHADER -> stack.peek().shaders.put(node.path, new USDAModel.Shader(node.path, node.shaderId,
                    node.inputs, node.connections, node.samples));
            default -> {
                // containers only hold other prims
            }
        }
    }

    /**
     * Reads a text layer. The reader cannot be used again afterwards.
     *
     * @param input text of the layer, which is not closed.
     * @return model of the layer, which owns the temporary file with the arrays and must be closed.
     * @throws IOException           if reading or staging fails.
     * @throws GeometryDataException if the layer is not USDA (e.g. it is a USDC layer), is malformed or uses something
     *                               that is not supported. The message tells the path of the prim and the line.
     */
    public USDAModel read(final InputStream input) throws IOException, GeometryDataException {
        return parseAndBuild(() -> {
            final var parser = new USDAParser(input, this);
            location = () -> LINE_PREFIX + parser.getLine();
            staging.begin();
            parse(parser);
        });
    }

    /**
     * Reads a layer in the binary (USDC) encoding, which is a whole file or a part of a larger one (e.g. a stored
     * entry of a package). The file is closed when this method returns. The reader cannot be used again afterwards.
     *
     * @param file     file that contains the layer.
     * @param offset   position of the first byte of the layer in the file.
     * @param length   number of bytes of the layer.
     * @param progress receives the number of bytes of the layer that have been visited, which never decreases and ends
     *                 at the length of the layer.
     * @return model of the layer, which owns the temporary file with the arrays and must be closed.
     * @throws IOException           if reading or staging fails.
     * @throws GeometryDataException if the layer is not a USDC layer, is of an unsupported version, is malformed, is
     *                               over a limit or uses something that is not supported. The message tells the path of
     *                               the prim or property.
     */
    public USDAModel read(final Path file, final long offset, final long length, final LongConsumer progress)
            throws IOException, GeometryDataException {
        try (var channel = FileChannel.open(file, StandardOpenOption.READ);
             var input = new USDCInput(channel, offset, length)) {
            // a layer without lines: the location of the errors stays empty
            return parseAndBuild(() -> {
                staging.begin();
                new USDCParser(input, this, progress).parse();
            });
        }
    }

    /**
     * Parses a layer that this reader receives and builds its model, releasing the temporary files on failure.
     *
     * @param parsing parsing of the layer, which starts the staging.
     * @return model of the layer.
     * @throws IOException           if reading or staging fails.
     * @throws GeometryDataException if the layer is not valid.
     */
    private USDAModel parseAndBuild(final Parsing parsing) throws IOException, GeometryDataException {
        var done = false;
        try {
            parsing.run();
            parsed = true;
            staging.end();
            frames.end();
            final var model = buildModel();
            done = true;
            return model;
        } catch (final UncheckedIOException e) {
            throw e.getCause();
        } finally {
            if (!done) {
                staging.close();
                frames.close();
            }
        }
    }

    /**
     * Parses the layer, adding the path of the open prim to the errors of the parser.
     *
     * @param parser parser of the layer.
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the layer is not valid.
     */
    private void parse(final USDAParser parser) throws IOException, GeometryDataException {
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
     * Creates the exception of something that is not acceptable, with the path of the open prim and the location.
     *
     * @param message what is wrong.
     * @return the exception to throw.
     */
    private GeometryDataException error(final String message) {
        final var open = stack.peek();
        own = new GeometryDataException(located(location.get(), open != null ? open.path : null, message));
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
        own = new GeometryDataException(located(location.get(), geometry.node.path, message));
        return own;
    }

    /**
     * Creates the exception of something that is not acceptable in a given prim, which tells the location while
     * the layer is being parsed.
     *
     * @param path    path of the prim.
     * @param message what is wrong.
     * @return the exception to throw.
     */
    private GeometryDataException errorOf(final String path, final String message) {
        if (parsed) {
            return new GeometryDataException(located("", path, message));
        }
        own = new GeometryDataException(located(location.get(), path, message));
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
        return error(INVALID + name + MESSAGE_SEPARATOR + value);
    }

    /**
     * Decides what a prim is.
     *
     * @param typeName type of the prim, or null.
     * @param parent   open parent, or null.
     * @return the kind, or null if the prim and its descendants are skipped.
     */
    private Kind kindOf(final String typeName, final Node parent) {
        if (parent != null && parent.kind == Kind.MATERIAL) {
            return USDFormat.TYPE_SHADER.equals(typeName) ? Kind.SHADER : null;
        }
        if (parent != null && (parent.kind == Kind.SHADER || parent.kind == Kind.SUBSET
                || parent.kind == Kind.CAMERA)) {
            return null;
        }
        if (parent != null && parent.kind == Kind.GEOMETRY && parent.geometry.type == PrimitiveType.TRIANGLES
                && USDFormat.TYPE_GEOM_SUBSET.equals(typeName)) {
            return Kind.SUBSET;
        }
        final var kind = typeName == null ? Kind.CONTAINER : switch (typeName) {
            case USDFormat.TYPE_XFORM, USDFormat.TYPE_SCOPE, USDFormat.TYPE_SKEL_ROOT -> Kind.CONTAINER;
            case USDFormat.TYPE_MESH, USDFormat.TYPE_POINTS, USDFormat.TYPE_BASIS_CURVES -> Kind.GEOMETRY;
            case USDFormat.TYPE_MATERIAL -> Kind.MATERIAL;
            case USDFormat.TYPE_CAMERA -> animation ? Kind.CAMERA : null;
            case USDFormat.TYPE_SKELETON -> animation ? Kind.SKELETON : null;
            case USDFormat.TYPE_SKEL_ANIMATION -> animation ? Kind.SKEL_ANIMATION : null;
            case USDFormat.TYPE_BLEND_SHAPE -> animation ? Kind.BLEND_SHAPE : null;
            default -> null;
        };
        // what a static reading skips gives no primitives to an animated one either
        final var hidden = parent != null && parent.skippedIfStatic;
        return hidden && (kind == Kind.GEOMETRY || kind == Kind.MATERIAL) ? null : kind;
    }

    /**
     * Creates the prim that an animated reading keeps for a node, if it keeps one.
     *
     * @param node     open prim.
     * @param typeName type of the prim, or null.
     * @param name     name of its node.
     * @return the prim, or null for materials, shaders and subsets.
     */
    private USDAPrim newPrim(final Node node, final String typeName, final String name) {
        final var type = switch (node.kind) {
            case CONTAINER -> USDFormat.TYPE_SKEL_ROOT.equals(typeName)
                    ? USDAPrim.Type.SKEL_ROOT : USDAPrim.Type.CONTAINER;
            case GEOMETRY -> USDAPrim.Type.GEOMETRY;
            case CAMERA -> USDAPrim.Type.CAMERA;
            case SKELETON -> USDAPrim.Type.SKELETON;
            case SKEL_ANIMATION -> USDAPrim.Type.SKEL_ANIMATION;
            case BLEND_SHAPE -> USDAPrim.Type.BLEND_SHAPE;
            default -> null;
        };
        if (type == null) {
            return null;
        }
        final var path = node.path;
        final var prim = new USDAPrim(type, path, name, node.parent != null ? node.parent.prim : null,
                node.transform, message -> errorOf(path, message));
        prims.add(prim);
        return prim;
    }

    /**
     * Keeps the default value of an attribute of a prim of an animated reading.
     *
     * @param prim  prim.
     * @param name  name of the attribute.
     * @param value value.
     */
    private static void keep(final USDAPrim prim, final String name, final Object value) {
        if (prim.camera() != null) {
            prim.camera().attribute(name, value);
        }
        if (KEPT_ATTRIBUTES.contains(name)) {
            prim.put(name, value);
        }
    }

    /**
     * Creates the sink of an array of a skeleton, a skeletal animation or a blend shape.
     *
     * @param prim prim.
     * @param type type of the attribute.
     * @param name name of the attribute.
     * @return the sink, or null to skip the array.
     * @throws GeometryDataException if the type is not supported for the attribute.
     */
    private USDAParser.ArraySink primArray(final USDAPrim prim, final String type, final String name)
            throws GeometryDataException {
        return switch (prim.type()) {
            case SKELETON -> SKELETON_ATTRIBUTES.contains(name) ? heapArray(prim, name) : null;
            case SKEL_ANIMATION -> SKEL_ANIMATION_ARRAYS.contains(name) ? heapArray(prim, name) : null;
            case BLEND_SHAPE -> blendShapeArray(prim, type, name);
            default -> null;
        };
    }

    /**
     * Creates the sink of an array that is held in the heap.
     *
     * @param prim prim.
     * @param name name of the attribute.
     * @return the sink.
     * @throws GeometryDataException if it cannot be created.
     */
    private static USDAParser.ArraySink heapArray(final USDAPrim prim, final String name)
            throws GeometryDataException {
        return USDASampleSinks.array(new USDASamples(name, prim::error), numbers -> prim.put(name, numbers));
    }

    /**
     * Creates the sink of an array of a blend shape, which is staged.
     *
     * @param prim prim of the shape.
     * @param type type of the attribute.
     * @param name name of the attribute.
     * @return the sink, or null to skip the array.
     * @throws GeometryDataException if the type is not supported for the attribute.
     */
    private USDAParser.ArraySink blendShapeArray(final USDAPrim prim, final String type, final String name)
            throws GeometryDataException {
        if (!BLEND_SHAPE_ATTRIBUTES.contains(name)) {
            return null;
        }
        if (!USDFormat.ATTR_POINT_INDICES.equals(name)) {
            return floats(type, name, XYZ, null, array -> prim.put(name, array));
        }
        if (!USDFormat.TYPE_UINT_ARRAY.equals(type)) {
            checkIntArray(type, name);
        }
        return new IntegerSink(name, array -> prim.put(name, array.array()));
    }

    /**
     * Creates the sink of a primvar of the joint influences, which is staged and kept in its mesh with its
     * interpolation and element size.
     *
     * @param node open geometry prim.
     * @param type type of the attribute.
     * @param name name of the attribute.
     * @return the sink, or null to skip the array.
     * @throws GeometryDataException if the primvar is indexed or its type is wrong.
     */
    private USDAParser.ArraySink influenceArray(final Node node, final String type, final String name)
            throws GeometryDataException {
        if (name.endsWith(INDICES_SUFFIX)) {
            throw error("Indexed joint influences are not supported");
        }
        if (USDFormat.PRIMVAR_JOINT_INDICES.equals(name)) {
            checkIntArray(type, name);
            final var indices = new Integers[1];
            final var sink = new IntegerSink(name, array -> indices[0] = array);
            return new PrimvarSink(name, sink, (interpolation, elementSize) -> {
                node.jointIndices = new USDAModel.StagedArray(indices[0].offset(), indices[0].count(), SCALAR,
                        interpolation, null);
                node.jointIndicesSize = elementSize;
            });
        }
        if (USDFormat.PRIMVAR_JOINT_WEIGHTS.equals(name)) {
            final var weights = new USDAModel.StagedArray[1];
            final var sink = floats(type, name, SCALAR, null, array -> weights[0] = array);
            return new PrimvarSink(name, sink, (interpolation, elementSize) -> {
                node.jointWeights = new USDAModel.StagedArray(weights[0].offset(), weights[0].count(), SCALAR,
                        interpolation, null);
                node.jointWeightsSize = elementSize;
            });
        }
        return null;
    }

    /**
     * Checks the binding of a geometry prim of an animated reading that ends and keeps it in its prim.
     *
     * @param node geometry prim.
     * @throws GeometryDataException if the influences or the geometry bind transform are not consistent.
     */
    private void endBinding(final Node node) throws GeometryDataException {
        final var indices = node.jointIndices;
        final var weights = node.jointWeights;
        if (indices != null || weights != null) {
            if (indices == null || weights == null) {
                throw node.prim.error(MISSING + (indices == null ? USDFormat.PRIMVAR_JOINT_INDICES
                        : USDFormat.PRIMVAR_JOINT_WEIGHTS));
            }
            if (node.jointIndicesSize != node.jointWeightsSize) {
                throw node.prim.error("The element sizes of the joint indices and weights differ: "
                        + node.jointIndicesSize + " and " + node.jointWeightsSize);
            }
            node.prim.setInfluences(new USDAInfluences.Primvars(indices, weights, node.jointIndicesSize));
        }
        final var bind = node.prim.value(USDFormat.PRIMVAR_GEOM_BIND_TRANSFORM);
        if (bind != null) {
            final var matrix = flatten(bind).toArray();
            if (matrix.length != MATRIX_VALUES || !Arrays.stream(matrix).allMatch(Double::isFinite)) {
                throw node.prim.error(USDFormat.PRIMVAR_GEOM_BIND_TRANSFORM + " must be a matrix of " + MATRIX_VALUES
                        + " finite numbers");
            }
            node.prim.setGeomBindTransform(matrix);
        }
    }

    /**
     * Gets the numbers of a value of nested lists, in order.
     *
     * @param value number or list.
     * @return the numbers, with NaN for anything that is not one.
     */
    private static DoubleStream flatten(final Object value) {
        if (value instanceof List<?> list) {
            return list.stream().flatMapToDouble(USDASceneReader::flatten);
        }
        return DoubleStream.of(value instanceof Number number ? number.doubleValue() : Double.NaN);
    }

    /**
     * Gets the sink of the samples of an input of a shader.
     *
     * @param node open shader.
     * @param name name of the attribute.
     * @return the sink, or null if the samples are not supported.
     */
    private USDAParser.TimeSampleSink inputSamples(final Node node, final String name) {
        if (USDFormat.INFO_ID.equals(name)) {
            return null;
        }
        if (!name.startsWith(USDFormat.INPUTS_PREFIX)) {
            return USDAParser.SKIPPED_SAMPLES;
        }
        final var input = name.substring(USDFormat.INPUTS_PREFIX.length());
        final var samples = new USDASamples(name, message -> errorOf(node.path, message));
        final Consumer<USDASamples> target = result -> node.samples.put(input, result);
        return animation && ANIMATED_INPUTS.contains(input)
                ? USDASampleSinks.all(samples, this::sampleAt, target)
                : USDASampleSinks.earliest(samples, target);
    }

    /**
     * Gets the sink of the samples of an attribute of a geometry prim.
     *
     * @param type type of the attribute.
     * @param name name of the attribute.
     * @param node open geometry prim.
     * @return the sink, or null if the samples are not supported.
     * @throws GeometryDataException if the type is not supported for the attribute.
     */
    private USDAParser.TimeSampleSink geometrySamples(final String type, final String name, final Node node)
            throws GeometryDataException {
        if (name.startsWith(USDFormat.PRIMVAR_SKEL_PREFIX) || name.startsWith(USDFormat.SKEL_PREFIX)) {
            // they only matter to animation
            return animation ? null : USDAParser.SKIPPED_SAMPLES;
        }
        final var geometry = node.geometry;
        if (USDFormat.ATTR_POINTS.equals(name)) {
            if (geometry.pointSamples == null) {
                geometry.pointSamples = frameSamples(type, name, () -> geometry.points != null, metadata -> {
                    // points have no interpolation
                });
            }
            return geometry.pointSamples;
        }
        if (USDFormat.ATTR_NORMALS.equals(name)) {
            if (geometry.normalSamples == null) {
                geometry.normalSamples = frameSamples(type, name, () -> geometry.normals != null,
                        geometry::declareNormalsInterpolation);
            }
            return geometry.normalSamples;
        }
        if (TOPOLOGY_ATTRIBUTES.contains(name) || name.startsWith(USDFormat.PRIMVAR_PREFIX)
                && (name.endsWith(INDICES_SUFFIX) || FLOAT_TYPES.containsKey(type))) {
            return null;
        }
        if (USDFormat.ATTR_DOUBLE_SIDED.equals(name)) {
            return USDASampleSinks.earliest(new USDASamples(name, message -> errorOf(node.path, message)),
                    samples -> node.geometry.doubleSidedSamples = samples);
        }
        return primSamples(name, node);
    }

    /**
     * Creates the sink of the samples of points or normals, which are staged. A static reading of an attribute that
     * already has its default value does not use them, so neither their type is checked nor they are staged.
     *
     * @param type       type of the attribute.
     * @param name       name of the attribute.
     * @param hasDefault tells whether the attribute has a default value.
     * @param metadata   receives the metadata of the samples.
     * @return the sink.
     * @throws GeometryDataException if the type is not supported for the attribute.
     */
    private USDAFrames frameSamples(final String type, final String name, final BooleanSupplier hasDefault,
                                    final Consumer<Map<String, Object>> metadata) throws GeometryDataException {
        if (animation || !hasDefault.getAsBoolean()) {
            checkFloats(type, name, XYZ);
        }
        return new USDAFrames(name, staging, animation ? startedFrames() : null, hasDefault, this::sampleAt, metadata);
    }

    /**
     * Gets the staging of the frames, starting it the first time.
     *
     * @return the staging.
     */
    private ChunkStaging startedFrames() {
        if (!framesStarted) {
            try {
                frames.begin();
            } catch (final IOException e) {
                throw new UncheckedIOException(e);
            }
            framesStarted = true;
        }
        return frames;
    }

    /**
     * Gets the sink of the samples of an attribute of a prim that has a transform.
     *
     * @param name name of the attribute.
     * @param node open prim.
     * @return the sink, or null if the samples are not supported.
     */
    private USDAParser.TimeSampleSink primSamples(final String name, final Node node) {
        if (USDFormat.ATTR_XFORM_OP_ORDER.equals(name)) {
            return null;
        }
        if (name.startsWith(XFORM_OP_PREFIX)) {
            final var samples = new USDASamples(name, message -> errorOf(node.path, message));
            final Consumer<USDASamples> target = result -> node.transform.putSamples(name, result);
            return animation ? USDASampleSinks.all(samples, this::sampleAt, target)
                    : USDASampleSinks.earliest(samples, target);
        }
        final var prim = node.prim;
        if (prim == null) {
            return USDAParser.SKIPPED_SAMPLES;
        }
        if (USDFormat.ATTR_VISIBILITY.equals(name)) {
            return allSamples(prim, name, prim::putSamples);
        }
        return switch (prim.type()) {
            case CAMERA -> CAMERA_ATTRIBUTES.contains(name)
                    ? allSamples(prim, name, prim.camera()::timeSamples) : USDAParser.SKIPPED_SAMPLES;
            case SKELETON -> SKELETON_ATTRIBUTES.contains(name) ? null : USDAParser.SKIPPED_SAMPLES;
            case SKEL_ANIMATION -> skelAnimationSamples(prim, name);
            case BLEND_SHAPE -> BLEND_SHAPE_ATTRIBUTES.contains(name) ? null : USDAParser.SKIPPED_SAMPLES;
            default -> name.startsWith(USDFormat.SKEL_PREFIX) ? null : USDAParser.SKIPPED_SAMPLES;
        };
    }

    /**
     * Gets the sink of the samples of an attribute of a skeletal animation.
     *
     * @param prim prim.
     * @param name name of the attribute.
     * @return the sink, or null if the samples are not supported.
     */
    private USDAParser.TimeSampleSink skelAnimationSamples(final USDAPrim prim, final String name) {
        if (SKEL_ANIMATION_ARRAYS.contains(name)) {
            return allSamples(prim, name, prim::putSamples);
        }
        return USDFormat.ATTR_JOINTS.equals(name) || USDFormat.ATTR_BLEND_SHAPES.equals(name)
                ? null : USDAParser.SKIPPED_SAMPLES;
    }

    /**
     * Creates the sink that keeps all the samples of an attribute of a prim.
     *
     * @param prim   prim.
     * @param name   name of the attribute.
     * @param target receives the samples.
     * @return the sink.
     */
    private USDAParser.TimeSampleSink allSamples(final USDAPrim prim, final String name,
                                                 final Consumer<USDASamples> target) {
        return USDASampleSinks.all(new USDASamples(name, prim::error), this::sampleAt, target);
    }

    /**
     * Takes into account the time of a sample that animates something.
     *
     * @param time time code.
     */
    private void sampleAt(final double time) {
        earliest = Math.min(earliest, time);
        latest = Math.max(latest, time);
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
     * Gets the interpolation that the metadata of an array declare.
     *
     * @param name                 name of the attribute.
     * @param declared             value of the metadata, or null.
     * @param defaultInterpolation interpolation when it is not declared.
     * @return the interpolation.
     * @throws GeometryDataException if it is unknown.
     */
    private USDAModel.Interpolation declaredInterpolation(final String name, final Object declared,
                                                    final USDAModel.Interpolation defaultInterpolation)
            throws GeometryDataException {
        if (declared == null) {
            return defaultInterpolation;
        }
        final var result = interpolationNamed(declared);
        if (result == null) {
            throw error(ARRAY_PREFIX + name + UNKNOWN_INTERPOLATION + declared);
        }
        return result;
    }

    /**
     * Gets the interpolation of a name.
     *
     * @param declared value of the metadata.
     * @return the interpolation, or null if it is unknown.
     */
    private static USDAModel.Interpolation interpolationNamed(final Object declared) {
        return switch (String.valueOf(declared)) {
            case USDFormat.INTERPOLATION_VERTEX, USDFormat.INTERPOLATION_VARYING -> USDAModel.Interpolation.VERTEX;
            case USDFormat.INTERPOLATION_FACE_VARYING -> USDAModel.Interpolation.FACE_VARYING;
            case USDFormat.INTERPOLATION_UNIFORM -> USDAModel.Interpolation.UNIFORM;
            case USDFormat.INTERPOLATION_CONSTANT -> USDAModel.Interpolation.CONSTANT;
            default -> null;
        };
    }

    /**
     * Creates the sink of an array of floats that is staged.
     *
     * @param type                 type of the attribute.
     * @param name                 name of the attribute.
     * @param components           components that the attribute must have.
     * @param defaultInterpolation interpolation when the array has none, or null if it has no interpolation.
     * @param target               receives the position of the staged array.
     * @return the sink.
     * @throws GeometryDataException if the type is not supported for the attribute.
     */
    private USDAParser.ArraySink floats(final String type, final String name, final int components,
                                        final USDAModel.Interpolation defaultInterpolation,
                                        final Consumer<USDAModel.StagedArray> target) throws GeometryDataException {
        checkFloats(type, name, components);
        return new FloatSink(name, components, defaultInterpolation, false, target);
    }

    /**
     * Checks that an array is of floats with a number of components.
     *
     * @param type       type of the attribute.
     * @param name       name of the attribute.
     * @param components components that the attribute must have.
     * @throws GeometryDataException if the type is not supported for the attribute.
     */
    private void checkFloats(final String type, final String name, final int components)
            throws GeometryDataException {
        final var actual = FLOAT_TYPES.get(type);
        if (actual == null || actual != components) {
            throw error(ARRAY_PREFIX + name + "' has the type " + type + " and must have " + components
                    + " components of floats");
        }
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
        return new FloatSink(name, components, USDAModel.Interpolation.CONSTANT, true,
                array -> geometry.attributes.add(new USDAModel.NamedArray(primvar, array)));
    }

    /**
     * Creates the sink of an array of indices, which is staged.
     *
     * @param type   type of the attribute.
     * @param name   name of the attribute.
     * @param target receives the position and the range of the staged array.
     * @return the sink.
     * @throws GeometryDataException if the type is not {@code int[]}.
     */
    private USDAParser.ArraySink integers(final String type, final String name, final Consumer<Integers> target)
            throws GeometryDataException {
        checkIntArray(type, name);
        return new IntegerSink(name, target);
    }

    /**
     * Creates the sink of the counts of the vertices of the faces.
     *
     * @param type     type of the attribute.
     * @param geometry prim.
     * @return the sink.
     * @throws GeometryDataException if the type is not {@code int[]}.
     */
    private USDAParser.ArraySink faceCounts(final String type, final Geometry geometry) throws GeometryDataException {
        checkIntArray(type, USDFormat.ATTR_FACE_VERTEX_COUNTS);
        return new FaceCountSink(geometry);
    }

    /**
     * Creates the sink of the counts of the points of curves.
     *
     * @param type     type of the attribute.
     * @param geometry prim.
     * @return the sink.
     * @throws GeometryDataException if the type is not {@code int[]}.
     */
    private USDAParser.ArraySink curveCounts(final String type, final Geometry geometry)
            throws GeometryDataException {
        checkIntArray(type, USDFormat.ATTR_CURVE_VERTEX_COUNTS);
        return new CurveCountSink(geometry);
    }

    /**
     * Checks that an array is of integers.
     *
     * @param type type of the attribute.
     * @param name name of the attribute.
     * @throws GeometryDataException if the type is not {@code int[]}.
     */
    private void checkIntArray(final String type, final String name) throws GeometryDataException {
        if (!USDFormat.TYPE_INT_ARRAY.equals(type)) {
            throw error(ARRAY_PREFIX + name + MUST_BE_OF_TYPE + USDFormat.TYPE_INT_ARRAY);
        }
    }

    /**
     * Stages an integer.
     *
     * @param value value.
     */
    private void stage(final int value) {
        try {
            staging.putInt(value);
        } catch (final IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Checks a prim that has been read and keeps it.
     *
     * @param geometry prim that ends.
     * @throws GeometryDataException if the prim is not consistent.
     */
    private void endGeometry(final Geometry geometry) throws GeometryDataException {
        geometry.points = valueOf(geometry, USDFormat.ATTR_POINTS, geometry.points, geometry.pointSamples, null);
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
        if (geometry.primvarNormals != null) {
            // the samples of normals are not used either
            geometry.normalSamples = null;
            geometry.normals = resolve(geometry, USDFormat.PRIMVAR_NORMALS, geometry.primvarNormals, false);
        } else {
            geometry.normals = resolve(geometry, USDFormat.ATTR_NORMALS, normalsOf(geometry), false);
        }
        geometry.textureCoordinates = resolve(geometry, USDFormat.PRIMVAR_ST, geometry.textureCoordinates, false);
        geometry.secondTextureCoordinates = resolve(geometry, USDFormat.PRIMVAR_ST1,
                geometry.secondTextureCoordinates, false);
        geometry.colors = resolve(geometry, USDFormat.PRIMVAR_DISPLAY_COLOR, geometry.colors, false);
        geometry.opacities = resolve(geometry, USDFormat.PRIMVAR_DISPLAY_OPACITY, geometry.opacities, false);
        final var attributes = new ArrayList<USDAModel.NamedArray>(geometry.attributes.size());
        for (final var attribute : geometry.attributes) {
            final var array = resolve(geometry, USDFormat.PRIMVAR_PREFIX + attribute.name(), attribute.array(), true);
            if (array != null) {
                attributes.add(new USDAModel.NamedArray(attribute.name(), array));
            }
        }
        geometry.attributes.clear();
        geometry.attributes.addAll(attributes);
        checkSubsets(geometry);
        keepFrames(geometry);
        geometries.add(geometry);
    }

    /**
     * Gets the value of points or normals: their default value, or else their earliest sample. An animated reading also
     * checks that every sample has as many elements as that value.
     *
     * @param geometry      prim.
     * @param name          name of the attribute.
     * @param value         default value, or null.
     * @param samples       samples of the attribute, or null.
     * @param interpolation interpolation of the value that a sample gives, or null for the vertex one.
     * @return the value, or null if there is none.
     * @throws GeometryDataException if a sample that is used is not valid.
     */
    private USDAModel.StagedArray valueOf(final Geometry geometry, final String name,
                                          final USDAModel.StagedArray value, final USDAFrames samples,
                                          final USDAModel.Interpolation interpolation) throws GeometryDataException {
        if (samples == null) {
            return value;
        }
        if (animation || value == null) {
            final var problem = samples.problem();
            if (problem != null) {
                throw error(geometry, problem);
            }
        }
        final var result = value != null ? value : samples.earliest(
                interpolation != null ? interpolation : USDAModel.Interpolation.VERTEX);
        if (result != null) {
            for (final var frame : samples.frames()) {
                if (frame.elements() != result.elements()) {
                    throw error(geometry, ARRAY_PREFIX + name + "' has a sample with " + frame.elements()
                            + " elements, and all of them must have " + result.elements());
                }
            }
        }
        return result;
    }

    /**
     * Gets the normals of a prim that has no {@code primvars:normals}, with the interpolation that they declare.
     *
     * @param geometry prim.
     * @return the normals, or null if there are none.
     * @throws GeometryDataException if a sample that is used is not valid or the interpolation is unknown.
     */
    private USDAModel.StagedArray normalsOf(final Geometry geometry) throws GeometryDataException {
        final var normals = valueOf(geometry, USDFormat.ATTR_NORMALS, geometry.normals, geometry.normalSamples,
                USDAModel.Interpolation.VERTEX);
        final var declared = geometry.normalsInterpolation;
        if (normals == null || declared == null) {
            return normals;
        }
        final var interpolation = interpolationNamed(declared);
        if (interpolation == null) {
            throw error(geometry, ARRAY_PREFIX + USDFormat.ATTR_NORMALS + UNKNOWN_INTERPOLATION + declared);
        }
        return new USDAModel.StagedArray(normals.offset(), normals.count(), normals.components(), interpolation, null);
    }

    /**
     * Keeps the frames of a prim of an animated reading in its prim.
     *
     * @param geometry prim that has been checked.
     */
    private static void keepFrames(final Geometry geometry) {
        final var prim = geometry.node.prim;
        if (prim == null) {
            return;
        }
        if (geometry.pointSamples != null) {
            prim.setPointFrames(geometry.pointSamples.frames());
        }
        if (geometry.normalSamples != null) {
            prim.setNormalFrames(geometry.normalSamples.frames());
        }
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
        if (geometry.indices.count != geometry.corners) {
            throw error(geometry, USDFormat.ATTR_FACE_VERTEX_INDICES + " has " + geometry.indices.count
                    + " values but the faces need " + geometry.corners);
        }
        if (geometry.indices.max >= points.elements()) {
            throw error(geometry, USDFormat.ATTR_FACE_VERTEX_INDICES + " refers to the vertex " + geometry.indices.max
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
     * Checks that an array has one element, or one index, for what its interpolation says, and that its indices are in
     * range.
     *
     * @param geometry prim, whose topology has been checked.
     * @param name     name of the attribute.
     * @param array    staged array, or null.
     * @param optional true if a constant array with several elements is ignored instead of failing.
     * @return the array as it is kept in the model, or null if there is none or it is ignored.
     * @throws GeometryDataException if the number of elements or an index is not the expected one.
     */
    private USDAModel.StagedArray resolve(final Geometry geometry, final String name,
                                          final USDAModel.StagedArray array, final boolean optional)
            throws GeometryDataException {
        if (array == null) {
            return null;
        }
        final var interpolation = interpolationOf(geometry.type, array.interpolation());
        final var indices = geometry.primvarIndices.get(name);
        final var entries = indices != null ? indices.count : array.elements();
        final var expected = switch (interpolation) {
            case CONSTANT -> CONSTANT_ELEMENTS;
            case VERTEX -> geometry.points.elements();
            case UNIFORM -> geometry.counted;
            case FACE_VARYING -> geometry.corners;
        };
        if (optional && interpolation == USDAModel.Interpolation.CONSTANT && entries != CONSTANT_ELEMENTS) {
            return null;
        }
        if (entries != expected) {
            throw error(geometry, ARRAY_PREFIX + name + (indices != null ? INDICES_SUFFIX : "") + HAS + entries
                    + MUST_HAVE + expected);
        }
        if (indices != null && indices.max >= array.elements()) {
            throw error(geometry, ARRAY_PREFIX + name + INDICES_SUFFIX + "' has the index " + indices.max
                    + AND_THERE_ARE + array.elements() + " elements");
        }
        if (interpolation == USDAModel.Interpolation.CONSTANT) {
            // an indexed constant array is the element that its only index gives
            final var offset = indices != null
                    ? array.offset() + indices.max * array.components() * Float.BYTES : array.offset();
            final var count = indices != null ? array.components() : array.count();
            return new USDAModel.StagedArray(offset, count, array.components(), true);
        }
        return new USDAModel.StagedArray(array.offset(), array.count(), array.components(), interpolation,
                indices != null ? indices.array() : null);
    }

    /**
     * Checks that the faces of the material subsets of a mesh exist.
     *
     * @param geometry prim.
     * @throws GeometryDataException if a face index is out of range.
     */
    private void checkSubsets(final Geometry geometry) throws GeometryDataException {
        for (final var subset : geometry.subsets) {
            final var indices = subset.indices;
            if (indices.max >= geometry.counted) {
                throw error(geometry, ARRAY_PREFIX + USDFormat.ATTR_INDICES + "' of the subset " + subset.path
                        + " has the face " + indices.max + AND_THERE_ARE
                        + geometry.counted + " faces");
            }
        }
    }

    /**
     * Gets the interpolation of an array for the type of its prim: corners of curves and points are their points, and
     * points have no faces, so a uniform array of them is constant.
     *
     * @param type          type of the primitives.
     * @param interpolation interpolation of the file.
     * @return interpolation that means the same.
     */
    private static USDAModel.Interpolation interpolationOf(final PrimitiveType type,
                                                           final USDAModel.Interpolation interpolation) {
        if (type != PrimitiveType.TRIANGLES && interpolation == USDAModel.Interpolation.FACE_VARYING) {
            return USDAModel.Interpolation.VERTEX;
        }
        if (type == PrimitiveType.POINTS && interpolation == USDAModel.Interpolation.UNIFORM) {
            return USDAModel.Interpolation.CONSTANT;
        }
        return interpolation;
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
            final var bindings = new ArrayList<Binding>(geometry.subsets.size() + 1);
            if (geometry.materialPath != null) {
                bindings.add(new Binding(geometry.materialPath, geometry.node.path, geometry.materialLocation));
            }
            for (final var subset : geometry.subsets) {
                bindings.add(new Binding(subset.materialPath, subset.path, subset.materialLocation));
            }
            buildMaterials(bindings, byPath, builder, materials, vertexColorsOnly);
            if (geometry.isDoubleSided()) {
                bindings.stream().map(binding -> materials.get(binding.material())).filter(Objects::nonNull)
                        .forEach(material -> material.setDoubleSided(true));
            }
        }
        for (final var geometry : geometries) {
            final var prim = geometry.node.prim;
            if (prim != null) {
                prim.setPrimitive(primitives.size());
            }
            primitives.add(primitiveOf(geometry, materials.keySet()));
        }
        final var model = new USDAModel(metersPerUnit, upAxis, primitives, networks, materials, builder.getImages(),
                staging);
        if (animation) {
            model.setStructure(buildStructure(byPath, builder, materials.keySet()));
        }
        if (prims.stream().anyMatch(USDAPrim::hasFrames)) {
            model.setFrames(frames);
        } else {
            frames.close();
        }
        return model;
    }

    /**
     * Checks and gathers what an animated reading keeps for the scene.
     *
     * @param byPath    shader networks by the path of their material.
     * @param builder   builder of materials.
     * @param materials paths of the materials of the model.
     * @return the structure.
     * @throws GeometryDataException if the times of the layer are not valid, a skinned mesh uses a skinning method
     *                               that is not supported or an animated material is not valid.
     */
    private USDAStructure buildStructure(final Map<String, USDAModel.Network> byPath,
                                         final USDAMaterialBuilder builder, final Set<String> materials)
            throws GeometryDataException {
        for (final var prim : prims) {
            checkSkinningMethod(prim);
        }
        final var animations = new HashMap<String, USDAMaterialBuilder.ColorAnimation>();
        for (final var path : materials) {
            final var colors = builder.animationOf(byPath.get(path));
            if (colors != null) {
                animations.put(path, colors);
            }
        }
        final var timeline = USDATimeline.of(time(USDFormat.META_TIME_CODES_PER_SECOND),
                time(USDFormat.META_FRAMES_PER_SECOND), time(USDFormat.META_START_TIME_CODE),
                time(USDFormat.META_END_TIME_CODE), earliest, latest, GeometryDataException::new);
        return new USDAStructure(prims, timeline, influencesPerVertex, animations);
    }

    /**
     * Gets a value of the metadata of the layer about its times.
     *
     * @param name name of the metadata.
     * @return the value, or null if it is not declared.
     * @throws GeometryDataException if it is not a number.
     */
    private Double time(final String name) throws GeometryDataException {
        final var value = times.get(name);
        if (value == null) {
            return null;
        }
        if (!(value instanceof Number number)) {
            throw new GeometryDataException(INVALID + name + MESSAGE_SEPARATOR + value);
        }
        return number.doubleValue();
    }

    /**
     * Checks that the skinning method of a skinned mesh, which can be inherited, is supported.
     *
     * @param prim prim.
     * @throws GeometryDataException if the prim is a skinned mesh with dual quaternion skinning.
     */
    private static void checkSkinningMethod(final USDAPrim prim) throws GeometryDataException {
        if (prim.influences() == null || prim.skeleton() == null || !prim.isInSkelRoot()) {
            return;
        }
        var current = prim;
        while (current != null && current.value(USDFormat.ATTR_SKINNING_METHOD) == null) {
            current = current.parent();
        }
        if (current != null
                && USDFormat.SKINNING_DUAL_QUATERNION.equals(current.value(USDFormat.ATTR_SKINNING_METHOD))) {
            throw prim.error("Skinning with " + USDFormat.SKINNING_DUAL_QUATERNION + " is not supported");
        }
    }

    /**
     * Builds the message of an error that starts with where it is.
     *
     * @param location location in the layer, or empty if the layer has no lines.
     * @param path     path of the prim, or null if the error is outside every prim.
     * @param message  what is wrong.
     * @return the message.
     */
    private static String located(final String location, final String path, final String message) {
        if (location.isEmpty()) {
            return path != null ? PRIM_PREFIX + path + MESSAGE_SEPARATOR + message : message;
        }
        return location + (path != null ? PRIM_INFIX + path : "") + MESSAGE_SEPARATOR + message;
    }

    /**
     * Builds the materials of some bindings that have not been built yet.
     *
     * @param bindings         bindings of a prim and its subsets.
     * @param networks         shader networks by the path of their material.
     * @param builder          builder of materials.
     * @param materials        materials built, by path.
     * @param vertexColorsOnly paths of the materials that only show the vertex colours.
     * @throws GeometryDataException if a material does not exist, or a texture is not supported.
     */
    private static void buildMaterials(final List<Binding> bindings, final Map<String, USDAModel.Network> networks,
                                       final USDAMaterialBuilder builder, final Map<String, Material> materials,
                                       final Set<String> vertexColorsOnly) throws GeometryDataException {
        for (final var binding : bindings) {
            final var bound = binding.material();
            if (materials.containsKey(bound) || vertexColorsOnly.contains(bound)) {
                continue;
            }
            final var network = networks.get(bound);
            if (network == null) {
                throw new GeometryDataException(located(binding.location(), binding.prim(),
                        "the material " + bound + " is not a Material prim of the layer"));
            }
            final var material = builder.build(network);
            if (material == null) {
                vertexColorsOnly.add(bound);
            } else {
                materials.put(bound, material);
            }
        }
    }

    /**
     * Converts a prim that was read into its record.
     *
     * @param geometry  prim.
     * @param materials paths of the materials that are in the model.
     * @return the record.
     */
    private static USDAModel.Primitive primitiveOf(final Geometry geometry, final Set<String> materials) {
        final var indices = geometry.indices != null ? geometry.indices.array() : null;
        return new USDAModel.Primitive(geometry.type, geometry.node.path, geometry.name, globalOf(geometry.node),
                geometry.points, geometry.normals, geometry.textureCoordinates, geometry.secondTextureCoordinates,
                geometry.colors, geometry.opacities, indices, geometry.attributes,
                materialOf(geometry.materialPath, materials), geometry.isDoubleSided(),
                topologyOf(geometry, materials));
    }

    /**
     * Gets the path of a material if it is in the model.
     *
     * @param path      path that is bound, or null.
     * @param materials paths of the materials that are in the model.
     * @return the path, or null.
     */
    private static String materialOf(final String path, final Set<String> materials) {
        return path != null && materials.contains(path) ? path : null;
    }

    /**
     * Describes the topology of a prim that cannot be turned into chunks directly.
     *
     * @param geometry  prim.
     * @param materials paths of the materials that are in the model.
     * @return the topology, or null if the arrays can be turned into chunks directly.
     */
    private static USDAModel.Topology topologyOf(final Geometry geometry, final Set<String> materials) {
        final var arrays = Stream.concat(
                Stream.of(geometry.normals, geometry.textureCoordinates, geometry.secondTextureCoordinates,
                        geometry.colors, geometry.opacities),
                geometry.attributes.stream().map(USDAModel.NamedArray::array));
        final var direct = !geometry.polygons && !geometry.leftHanded && geometry.subsets.isEmpty()
                && arrays.filter(Objects::nonNull).allMatch(USDASceneReader::isDirect);
        if (direct) {
            return null;
        }
        final var mesh = geometry.type == PrimitiveType.TRIANGLES;
        final var subsets = geometry.subsets.stream()
                .map(subset -> new USDAModel.MaterialSubset(subset.indices.offset, subset.indices.count,
                        subset.indices.ascending, materialOf(subset.materialPath, materials)))
                .toList();
        return new USDAModel.Topology(mesh ? geometry.countsOffset : -1, Math.max(geometry.counted, 0),
                mesh ? geometry.corners : geometry.points.elements(), geometry.triangles, geometry.leftHanded,
                subsets);
    }

    /**
     * Tells whether an array can be copied into a chunk.
     *
     * @param array staged array.
     * @return true if it is not indexed and has one element for each point or one for the prim.
     */
    private static boolean isDirect(final USDAModel.StagedArray array) {
        return array.indices() == null && (array.interpolation() == USDAModel.Interpolation.VERTEX
                || array.interpolation() == USDAModel.Interpolation.CONSTANT);
    }

    /**
     * Composes the transforms of a prim and its ancestors, up to the first one that resets the stack.
     *
     * @param node prim.
     * @return 4x4 matrix with column vectors, in column-major order, or null if no prim of the chain has a transform.
     */
    private static double[] globalOf(final Node node) {
        final var parent = node.parent != null && !node.transform.resetsStack() ? globalOf(node.parent) : null;
        if (parent == null) {
            return node.local;
        }
        return node.local == null ? parent : GLTFScene.multiply(parent, node.local);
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
        SHADER,

        /**
         * {@code GeomSubset} inside a mesh.
         */
        SUBSET,

        /**
         * {@code Camera}, in an animated reading.
         */
        CAMERA,

        /**
         * {@code Skeleton}, in an animated reading.
         */
        SKELETON,

        /**
         * {@code SkelAnimation}, in an animated reading.
         */
        SKEL_ANIMATION,

        /**
         * {@code BlendShape}, in an animated reading.
         */
        BLEND_SHAPE
    }

    /**
     * Parses a layer, calling this reader.
     */
    @FunctionalInterface
    private interface Parsing {

        /**
         * Parses the layer.
         *
         * @throws IOException           if reading fails.
         * @throws GeometryDataException if the layer is not valid.
         */
        void run() throws IOException, GeometryDataException;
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
         * Transform operations of the prim.
         */
        private final USDATransform transform;

        /**
         * Local matrix, or null. It is set when the prim ends.
         */
        private double[] local;

        /**
         * Geometry, for a geometry prim.
         */
        private Geometry geometry;

        /**
         * Subset, for a subset.
         */
        private Subset subset;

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
         * Time samples of the inputs, for a shader.
         */
        private final Map<String, USDASamples> samples = new HashMap<>();

        /**
         * True if a static reading skips this prim, for being or being inside one that only an animated one reads.
         */
        private final boolean skippedIfStatic;

        /**
         * Prim kept for the scene, or null.
         */
        private USDAPrim prim;

        /**
         * Joint indices of a geometry prim, or null.
         */
        private USDAModel.StagedArray jointIndices;

        /**
         * Joint weights of a geometry prim, or null.
         */
        private USDAModel.StagedArray jointWeights;

        /**
         * Element size of the joint indices.
         */
        private int jointIndicesSize;

        /**
         * Element size of the joint weights.
         */
        private int jointWeightsSize;

        /**
         * Constructor.
         *
         * @param parent    parent, or null.
         * @param path      path of the prim.
         * @param kind      kind of prim.
         * @param transform transform operations of the prim.
         */
        Node(final Node parent, final String path, final Kind kind, final USDATransform transform) {
            this.parent = parent;
            this.path = path;
            this.kind = kind;
            this.transform = transform;
            skippedIfStatic = parent != null && parent.skippedIfStatic || kind == Kind.CAMERA
                    || kind == Kind.SKELETON || kind == Kind.SKEL_ANIMATION || kind == Kind.BLEND_SHAPE;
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
         * {@code primvars:normals}.
         */
        private USDAModel.StagedArray primvarNormals;

        /**
         * Samples of the points, or null.
         */
        private USDAFrames pointSamples;

        /**
         * Samples of the normals, or null.
         */
        private USDAFrames normalSamples;

        /**
         * Interpolation that {@code normals} declares without a value or after its samples, or null.
         */
        private Object normalsInterpolation;

        /**
         * Indices of the faces.
         */
        private Integers indices;

        /**
         * Indices of the indexed primvars, by the name of the primvar.
         */
        private final Map<String, Integers> primvarIndices = new HashMap<>();

        /**
         * Material subsets.
         */
        private final List<Subset> subsets = new ArrayList<>();

        /**
         * Other primvars.
         */
        private final List<USDAModel.NamedArray> attributes = new ArrayList<>();

        /**
         * Path of the material, or null.
         */
        private String materialPath;

        /**
         * Location where the material binding was read.
         */
        private String materialLocation;

        /**
         * True if the prim is double sided, or null if it has no default value.
         */
        private Boolean doubleSided;

        /**
         * Earliest sample of {@code doubleSided}, or null.
         */
        private USDASamples doubleSidedSamples;

        /**
         * Type of the curves.
         */
        private String curveType;

        /**
         * Number of faces or segments counted, or -1 if their counts were not read.
         */
        private long counted = -1;

        /**
         * Position of the counts of the faces.
         */
        private long countsOffset;

        /**
         * Number of corners of the faces.
         */
        private long corners;

        /**
         * Number of triangles of the faces.
         */
        private long triangles;

        /**
         * True if a face is not a triangle.
         */
        private boolean polygons;

        /**
         * True if the faces are left-handed.
         */
        private boolean leftHanded;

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

        /**
         * Keeps the interpolation that the metadata of {@code normals} declare, if they do.
         *
         * @param metadata metadata of a declaration without value or of the samples.
         */
        void declareNormalsInterpolation(final Map<String, Object> metadata) {
            final var declared = metadata.get(USDFormat.META_INTERPOLATION);
            if (declared != null) {
                normalsInterpolation = declared;
            }
        }

        /**
         * Tells whether the prim is double sided, by the default value or else by the earliest sample.
         *
         * @return true if it is.
         */
        boolean isDoubleSided() {
            if (doubleSided != null) {
                return doubleSided;
            }
            if (doubleSidedSamples == null || doubleSidedSamples.isEmpty()) {
                return false;
            }
            return isTrue(doubleSidedSamples.tokenAt(0));
        }
    }

    /**
     * Staged array of floats, whose values are all finite.
     *
     * @param offset position in bytes of the first value.
     * @param count  number of values.
     */
    private record Floats(long offset, long count) {
    }

    /**
     * Staged counts of the vertices of faces.
     *
     * @param offset    position in bytes of the first count.
     * @param count     number of counts.
     * @param corners   number of corners of the faces.
     * @param triangles number of triangles of the faces.
     * @param polygons  true if a face is not a triangle.
     */
    private record FaceCounts(long offset, long count, long corners, long triangles, boolean polygons) {
    }

    /**
     * Counts of the points of curves, which are right and are not staged.
     *
     * @param count number of counts.
     */
    private record CurveCounts(long count) {
    }

    /**
     * Staged array of indices, with its largest value.
     *
     * @param offset    position in bytes of the first value.
     * @param count     number of values.
     * @param max       largest value, or -1 if there is none.
     * @param ascending true if the values never decrease.
     */
    private record Integers(long offset, long count, long max, boolean ascending) {

        /**
         * Gets the position of the array for the model.
         *
         * @return the staged array.
         */
        USDAModel.StagedArray array() {
            return new USDAModel.StagedArray(offset, count, SCALAR, false);
        }
    }

    /**
     * Material that a prim or a subset is bound to.
     *
     * @param material path of the material.
     * @param prim     path of the prim or subset.
     * @param location location of the binding, empty if the layer has no lines.
     */
    private record Binding(String material, String prim, String location) {
    }

    /**
     * Subset of the faces of a mesh while it is read.
     */
    private static final class Subset {

        /**
         * Path of the prim.
         */
        private final String path;

        /**
         * True if its elements are faces.
         */
        private boolean faces = true;

        /**
         * True if it is of the family that binds materials.
         */
        private boolean materialBind;

        /**
         * Face indices, or null.
         */
        private Integers indices;

        /**
         * Path of the material, or null.
         */
        private String materialPath;

        /**
         * Location where the material binding was read.
         */
        private String materialLocation;

        /**
         * Constructor.
         *
         * @param path path of the prim.
         */
        Subset(final String path) {
            this.path = path;
        }

        /**
         * Tells whether the subset binds a material to some faces.
         *
         * @return true if it does.
         */
        boolean isMaterialSubset() {
            return faces && materialBind && materialPath != null && indices != null && indices.count() > 0;
        }
    }

    /**
     * Sink of a primvar that also needs its interpolation and element size.
     */
    private final class PrimvarSink implements USDAParser.ArraySink {

        /**
         * Name of the attribute.
         */
        private final String name;

        /**
         * Sink of the values.
         */
        private final USDAParser.ArraySink values;

        /**
         * Receives the interpolation and the element size once the values have been received.
         */
        private final BiConsumer<USDAModel.Interpolation, Integer> target;

        /**
         * Constructor.
         *
         * @param name   name of the attribute.
         * @param values sink of the values.
         * @param target receives the interpolation and the element size.
         */
        PrimvarSink(final String name, final USDAParser.ArraySink values,
                    final BiConsumer<USDAModel.Interpolation, Integer> target) {
            this.name = name;
            this.values = values;
            this.target = target;
        }

        @Override
        public void integer(final long value) throws GeometryDataException {
            values.integer(value);
        }

        @Override
        public void number(final double value) throws GeometryDataException {
            values.number(value);
        }

        @Override
        public void number(final float value) throws GeometryDataException {
            values.number(value);
        }

        @Override
        public boolean isInHeap() {
            return values.isInHeap();
        }

        @Override
        public Object staged() {
            return values.staged();
        }

        @Override
        public boolean reuse(final Object staged) {
            return values.reuse(staged);
        }

        @Override
        public void end(final Map<String, Object> metadata) throws GeometryDataException {
            values.end(metadata);
            final var declared = metadata.get(USDFormat.META_ELEMENT_SIZE);
            var size = 1L;
            if (declared != null) {
                size = declared instanceof Long number ? number : 0L;
            }
            if (size < 1 || size > Integer.MAX_VALUE) {
                throw error(ARRAY_PREFIX + name + "' has an invalid elementSize: " + declared);
            }
            target.accept(declaredInterpolation(name, metadata.get(USDFormat.META_INTERPOLATION),
                    USDAModel.Interpolation.CONSTANT), (int) size);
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
        private final USDAModel.Interpolation defaultInterpolation;

        /**
         * True if the array is ignored when its {@code elementSize} is not 1.
         */
        private final boolean optional;

        /**
         * Receives the position of the array.
         */
        private final Consumer<USDAModel.StagedArray> target;

        /**
         * Position of the first value.
         */
        private long offset = staging.position();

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
         * @param optional             true if it is ignored when its {@code elementSize} is not 1.
         * @param target               receives the position of the array.
         */
        FloatSink(final String name, final int components, final USDAModel.Interpolation defaultInterpolation,
                  final boolean optional, final Consumer<USDAModel.StagedArray> target) {
            this.name = name;
            this.components = components;
            this.defaultInterpolation = defaultInterpolation;
            this.optional = optional;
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
        public void number(final float value) throws GeometryDataException {
            // it is staged as a float, so it needs no conversion through its decimal form. Negative zero loses its
            // sign, as when it is read from the text that usdcat and this library write for it ("-0")
            put(value == 0.0f ? 0.0f : value);
        }

        @Override
        public Object staged() {
            return count < USDAFrames.MIN_SHARED_VALUES ? null : new Floats(offset, count);
        }

        @Override
        public boolean reuse(final Object staged) {
            if (!(staged instanceof Floats floats)) {
                return false;
            }
            offset = floats.offset();
            count = floats.count();
            return true;
        }

        @Override
        public void end(final Map<String, Object> metadata) throws GeometryDataException {
            if (count % components != 0) {
                throw error(ARRAY_PREFIX + name + HAS + count + " values, which are not whole elements of "
                        + components);
            }
            if (optional && metadata.get(USDFormat.META_ELEMENT_SIZE) instanceof Number size
                    && size.longValue() != CONSTANT_ELEMENTS) {
                return;
            }
            final var interpolation = defaultInterpolation != null
                    ? declaredInterpolation(name, metadata.get(USDFormat.META_INTERPOLATION), defaultInterpolation)
                    : USDAModel.Interpolation.VERTEX;
            target.accept(new USDAModel.StagedArray(offset, count, components, interpolation, null));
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
     * Sink that stages an array of indices, which cannot be negative, and keeps its largest value.
     */
    private final class IntegerSink implements USDAParser.ArraySink {

        /**
         * Name of the attribute.
         */
        private final String name;

        /**
         * Receives the position of the array.
         */
        private final Consumer<Integers> target;

        /**
         * Position of the first value.
         */
        private long offset = staging.position();

        /**
         * Number of values received.
         */
        private long count;

        /**
         * Largest value received.
         */
        private long max = -1;

        /**
         * Last value received.
         */
        private long last;

        /**
         * True while the values do not decrease.
         */
        private boolean ascending = true;

        /**
         * Constructor.
         *
         * @param name   name of the attribute.
         * @param target receives the position of the array.
         */
        IntegerSink(final String name, final Consumer<Integers> target) {
            this.name = name;
            this.target = target;
        }

        @Override
        public void integer(final long value) throws GeometryDataException {
            if (value < 0 || value > Integer.MAX_VALUE) {
                throw error(ARRAY_PREFIX + name + "' has an invalid index: " + value);
            }
            stage((int) value);
            max = Math.max(max, value);
            ascending = ascending && value >= last;
            last = value;
            count++;
        }

        @Override
        public void number(final double value) throws GeometryDataException {
            throw error(ARRAY_PREFIX + name + NOT_INTEGER + value);
        }

        @Override
        public Object staged() {
            return count < USDAFrames.MIN_SHARED_VALUES ? null : new Integers(offset, count, max, ascending);
        }

        @Override
        public boolean reuse(final Object staged) {
            if (!(staged instanceof Integers integers)) {
                return false;
            }
            offset = integers.offset();
            count = integers.count();
            max = integers.max();
            ascending = integers.ascending();
            return true;
        }

        @Override
        public void end(final Map<String, Object> metadata) {
            target.accept(new Integers(offset, count, max, ascending));
        }
    }

    /**
     * Sink that stages the counts of vertices of faces, and counts their corners and triangles.
     */
    private final class FaceCountSink implements USDAParser.ArraySink {

        /**
         * Prim that is read.
         */
        private final Geometry geometry;

        /**
         * Position of the first value.
         */
        private long offset = staging.position();

        /**
         * Number of counts received.
         */
        private long count;

        /**
         * Number of corners of the faces received.
         */
        private long corners;

        /**
         * Number of triangles of the faces received.
         */
        private long triangles;

        /**
         * True if a face is not a triangle.
         */
        private boolean polygons;

        /**
         * Constructor.
         *
         * @param geometry prim that is read.
         */
        FaceCountSink(final Geometry geometry) {
            this.geometry = geometry;
        }

        @Override
        public void integer(final long value) throws GeometryDataException {
            if (value < 0 || value > Integer.MAX_VALUE) {
                throw error(ARRAY_PREFIX + USDFormat.ATTR_FACE_VERTEX_COUNTS + "' has the invalid count " + value
                        + AT_THE_POSITION + count);
            }
            stage((int) value);
            corners += value;
            triangles += Math.max(value - (TRIANGLE_SIZE - 1), 0);
            polygons = polygons || value != TRIANGLE_SIZE;
            count++;
        }

        @Override
        public void number(final double value) throws GeometryDataException {
            throw error(ARRAY_PREFIX + USDFormat.ATTR_FACE_VERTEX_COUNTS + NOT_INTEGER + value);
        }

        @Override
        public Object staged() {
            return count < USDAFrames.MIN_SHARED_VALUES ? null
                    : new FaceCounts(offset, count, corners, triangles, polygons);
        }

        @Override
        public boolean reuse(final Object staged) {
            if (!(staged instanceof FaceCounts counts)) {
                return false;
            }
            offset = counts.offset();
            count = counts.count();
            corners = counts.corners();
            triangles = counts.triangles();
            polygons = counts.polygons();
            return true;
        }

        @Override
        public void end(final Map<String, Object> metadata) {
            geometry.countsOffset = offset;
            geometry.counted = count;
            geometry.corners = corners;
            geometry.triangles = triangles;
            geometry.polygons = polygons;
        }
    }

    /**
     * Sink that checks the counts of points of curves, without keeping them.
     */
    private final class CurveCountSink implements USDAParser.ArraySink {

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
         * @param geometry prim that is read.
         */
        CurveCountSink(final Geometry geometry) {
            this.geometry = geometry;
        }

        @Override
        public void integer(final long value) throws GeometryDataException {
            if (value != SEGMENT_SIZE) {
                throw error(ARRAY_PREFIX + USDFormat.ATTR_CURVE_VERTEX_COUNTS + "' has the count " + value
                        + AT_THE_POSITION + count + " and only " + SEGMENT_SIZE
                        + " is supported (linear curves of segments)");
            }
            count++;
        }

        @Override
        public void number(final double value) throws GeometryDataException {
            throw error(ARRAY_PREFIX + USDFormat.ATTR_CURVE_VERTEX_COUNTS + NOT_INTEGER + value);
        }

        @Override
        public Object staged() {
            return count < USDAFrames.MIN_SHARED_VALUES ? null : new CurveCounts(count);
        }

        @Override
        public boolean reuse(final Object staged) {
            if (!(staged instanceof CurveCounts counts)) {
                return false;
            }
            count = counts.count();
            return true;
        }

        @Override
        public void end(final Map<String, Object> metadata) {
            geometry.counted = count;
        }
    }
}
