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
package com.irurueta.geometry.io.internal.usd;

import com.irurueta.geometry.io.GeometryDataException;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.LongConsumer;

/**
 * Parser of a USDC (binary crate) layer that calls the {@link USDAParser.Handler} of text layers, with the same calls
 * and values that {@link USDAParser} makes for the equivalent text:
 * <ul>
 * <li>The metadata of the layer, then the prims in the order of {@code primChildren}. For each prim, its properties
 * in the order of {@code properties} and then its children.</li>
 * <li>For each attribute, its default value (or no value) and metadata, then its time samples, then its
 * connections.</li>
 * <li>Names that differ in binary and text layers are those of text, such as {@code doc} for
 * {@code documentation}.</li>
 * <li>Legacy names of types are those that {@code usdcat} writes: {@code Vec2i} to {@code Vec4d}, {@code Point},
 * {@code Normal}, {@code Vector}, {@code Color} (and their {@code Float} forms), {@code Quath}, {@code Quatf},
 * {@code Quatd}, {@code Matrix2d} to {@code Matrix4d} and {@code Frame}. Other names, such as {@code Transform} or
 * {@code PointHalf}, are kept, as {@code usdcat} does. Arrays follow their element type.</li>
 * <li>Whole numbers of type {@code double} or {@code float} are given as {@link Long}, as text writes them without
 * decimals; negative zero is kept as a {@link Double}. Booleans of metadata are the words {@code true} and
 * {@code false}, and values that no schema registers are parsed from the text that the layer keeps.</li>
 * </ul>
 * Numbers of numeric arrays and samples arrive through {@link USDAParser.ArraySink#number}, even if they are whole,
 * so a receiver must not depend on which of its methods is called for them.
 * <p>
 * The same constructs as in text are rejected, wherever they are: {@code references}, {@code payload},
 * {@code inherits}, {@code specializes}, {@code subLayers}, variants and variant sets, and relocates that are not
 * empty. A spline, an array edit or an animation block is skipped if the handler skips the time samples of its
 * attribute, and rejected otherwise. Reordering statements are skipped, also for relationships and connections, where
 * the text parser fails. Lists of operations of values that no schema registers are not given.
 * <p>
 * The values of the sinks that {@linkplain USDAParser.ArraySink#isInHeap() keep them in the heap} are limited for the
 * whole layer, as data of a binary layer can be compressed or shared. The same limit counts the elements of the lists
 * and dictionaries, the length of the paths that are values (such as the targets of relationships and connections), of
 * the long paths of prims and of the texts of values that no schema registers, and the samples of other types: a few
 * bytes of a layer can make each of many specs refer to the same large value, which the handler may keep. Texts of
 * paths are counted before they are built.
 * <p>
 * An array that several prims or samples share is given to the first receiver, and the others
 * {@linkplain USDAParser.ArraySink#reuse take} what that one staged.
 * <p>
 * Every error of the input is a {@link GeometryDataException}, which tells the path of the prim or property where it
 * was found, if it was found in one.
 * <p>
 * A parser parses one layer once and is not safe for use by several threads.
 */
final class USDCParser {

    /**
     * Smallest limit of the numbers that receivers can keep in the heap. A larger layer raises it to its number of
     * bytes.
     */
    static final long MIN_HEAP_NUMBERS = 16L * 1024L * 1024L;

    /**
     * Number of characters of a text that count as one number for the limit of the heap.
     */
    private static final int CHARACTERS_PER_NUMBER = 4;

    /**
     * Largest number of characters of the path of a prim that does not count for the limit of the heap. The prim takes
     * more memory than a shorter path.
     */
    private static final int FREE_PATH_LENGTH = 1024;

    /**
     * Largest magnitude of a whole number that text writes without an exponent.
     */
    private static final double PLAIN_NUMBER_LIMIT = 1e15;

    /**
     * Bits of negative zero.
     */
    private static final long NEGATIVE_ZERO_BITS = Double.doubleToRawLongBits(-0.0);

    /**
     * Suffix of the type of an array.
     */
    private static final String ARRAY_SUFFIX = "[]";

    /**
     * Beginning of the messages of invalid layers.
     */
    private static final String INVALID = "Invalid USDC layer: ";

    /**
     * Message of a value that no schema registers that holds neither text nor a dictionary.
     */
    private static final String WRONG_UNREGISTERED = INVALID + "wrong value that no schema registers";

    /**
     * Start of the message about an unsupported construct.
     */
    private static final String UNSUPPORTED = "Unsupported construct: ";

    /**
     * Word for a prim in the location of an error.
     */
    private static final String PRIM = "prim";

    /**
     * Text between what is wrong and the name of what has it.
     */
    private static final String OF = " of ";

    /**
     * Start of the message about a sample.
     */
    private static final String A_SAMPLE_OF = "a sample of ";

    /**
     * Field with the order in which a text reorders the children of a prim.
     */
    private static final String PRIM_ORDER = "primOrder";

    /**
     * Field with the names of the children of a prim.
     */
    private static final String PRIM_CHILDREN = "primChildren";

    /**
     * Field with the names of the properties of a prim.
     */
    private static final String PROPERTIES = "properties";

    /**
     * Field with the names of the variant sets that a prim has.
     */
    private static final String VARIANT_SET_CHILDREN = "variantSetChildren";

    /**
     * Field with the specifier of a prim.
     */
    private static final String SPECIFIER = "specifier";

    /**
     * Field with the type of a prim or attribute.
     */
    private static final String TYPE_NAME = "typeName";

    /**
     * Field with the default value of an attribute.
     */
    private static final String DEFAULT = "default";

    /**
     * Field with the time samples of an attribute.
     */
    private static final String TIME_SAMPLES = "timeSamples";

    /**
     * Field with the spline of an attribute.
     */
    private static final String SPLINE = "spline";

    /**
     * Field with the connections of an attribute.
     */
    private static final String CONNECTION_PATHS = "connectionPaths";

    /**
     * Field with the targets of a relationship.
     */
    private static final String TARGET_PATHS = "targetPaths";

    /**
     * Field that tells that a property is custom.
     */
    private static final String CUSTOM = "custom";

    /**
     * Field with the variability of a property.
     */
    private static final String VARIABILITY = "variability";

    /**
     * Name of the uniform variability.
     */
    private static final String UNIFORM = "uniform";

    /**
     * Specifier of a prim that has none.
     */
    private static final String OVER = "over";

    /**
     * Name of relocates in text.
     */
    private static final String RELOCATES = "relocates";

    /**
     * Field with the comment of a spec, which text writes as a string without name that its parser discards.
     */
    private static final String COMMENT = "comment";

    /**
     * Fields that are not metadata of the layer.
     */
    private static final Set<String> LAYER_FIELDS = Set.of(PRIM_CHILDREN, PRIM_ORDER);

    /**
     * Fields that are not metadata of a prim.
     */
    private static final Set<String> PRIM_FIELDS = Set.of(SPECIFIER, TYPE_NAME, PRIM_CHILDREN, PROPERTIES,
            PRIM_ORDER, "propertyOrder", VARIANT_SET_CHILDREN);

    /**
     * Fields that are not metadata of an attribute.
     */
    private static final Set<String> ATTRIBUTE_FIELDS = Set.of(TYPE_NAME, DEFAULT, TIME_SAMPLES, SPLINE,
            CONNECTION_PATHS, "connectionChildren", CUSTOM, VARIABILITY);

    /**
     * Fields that are not metadata of a relationship.
     */
    private static final Set<String> RELATIONSHIP_FIELDS = Set.of(TARGET_PATHS, "targetChildren", CUSTOM,
            VARIABILITY);

    /**
     * Names that metadata have in text, by the name of their field when it differs.
     */
    private static final Map<String, String> TEXT_NAMES = Map.of("documentation", "doc", "inheritPaths", "inherits",
            "variantSetNames", "variantSets", "variantSelection", "variants", "subLayerOffsets", "subLayers",
            "layerRelocates", RELOCATES);

    /**
     * Names that legacy types have in text.
     */
    private static final Map<String, String> LEGACY_TYPES = Map.ofEntries(
            Map.entry("Vec2i", "int2"), Map.entry("Vec2h", "half2"), Map.entry("Vec2f", "float2"),
            Map.entry("Vec2d", "double2"), Map.entry("Vec3i", "int3"), Map.entry("Vec3h", "half3"),
            Map.entry("Vec3f", "float3"), Map.entry("Vec3d", "double3"), Map.entry("Vec4i", "int4"),
            Map.entry("Vec4h", "half4"), Map.entry("Vec4f", "float4"), Map.entry("Vec4d", "double4"),
            Map.entry("Point", "point3d"), Map.entry("PointFloat", "point3f"), Map.entry("Normal", "normal3d"),
            Map.entry("NormalFloat", "normal3f"), Map.entry("Vector", "vector3d"),
            Map.entry("VectorFloat", "vector3f"), Map.entry("Color", "color3d"), Map.entry("ColorFloat", "color3f"),
            Map.entry("Quath", "quath"), Map.entry("Quatf", "quatf"), Map.entry("Quatd", "quatd"),
            Map.entry("Matrix2d", "matrix2d"), Map.entry("Matrix3d", "matrix3d"), Map.entry("Matrix4d", "matrix4d"),
            Map.entry("Frame", "frame4d"));

    /**
     * Layer.
     */
    private final USDCInput input;

    /**
     * Handler called for what is found.
     */
    private final USDAParser.Handler handler;

    /**
     * Receiver of the number of bytes of the layer that have been visited.
     */
    private final LongConsumer progress;

    /**
     * Largest number of numbers that receivers can keep in the heap.
     */
    private final long maxHeapNumbers;

    /**
     * Number of numbers given to receivers that keep them in the heap.
     */
    private long heapNumbers;

    /**
     * Largest position of a value that has been visited.
     */
    private long visited;

    /**
     * What the receivers staged of each array, by its representation. Arrays with few values are not here.
     */
    private final Map<Long, List<Object>> stagedArrays = new HashMap<>();

    /**
     * Structure of the layer.
     */
    private USDCStructure structure;

    /**
     * Reader of values.
     */
    private USDCValueReader values;

    /**
     * Reader of numeric arrays.
     */
    private USDCArrayReader arrays;

    /**
     * First child of each path, or -1.
     */
    private int[] firstChild;

    /**
     * Next sibling of each path, or -1.
     */
    private int[] nextSibling;

    /**
     * Constructor.
     *
     * @param input    layer, which is not closed.
     * @param handler  handler to call.
     * @param progress receives the number of bytes of the layer that have been visited, which never decreases and ends
     *                 at the length of the layer.
     */
    USDCParser(final USDCInput input, final USDAParser.Handler handler, final LongConsumer progress) {
        this(input, handler, progress, Math.max(MIN_HEAP_NUMBERS, input.length()));
    }

    /**
     * Constructor.
     *
     * @param input          layer, which is not closed.
     * @param handler        handler to call.
     * @param progress       receives the number of bytes of the layer that have been visited.
     * @param maxHeapNumbers largest number of numbers that receivers can keep in the heap.
     */
    USDCParser(final USDCInput input, final USDAParser.Handler handler, final LongConsumer progress,
               final long maxHeapNumbers) {
        this.input = Objects.requireNonNull(input);
        this.handler = Objects.requireNonNull(handler);
        this.progress = Objects.requireNonNull(progress);
        this.maxHeapNumbers = maxHeapNumbers;
    }

    /**
     * Parses the layer.
     *
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the layer is not valid, is over a limit or uses an unsupported construct.
     */
    void parse() throws IOException, GeometryDataException {
        structure = USDCStructure.read(input);
        values = new USDCValueReader(input, structure, this::chargeText);
        arrays = new USDCArrayReader(input);
        indexChildren();

        final var root = structure.rootPath();
        final var rootFields = fields(root);
        for (final var entry : metadata(rootFields, LAYER_FIELDS).entrySet()) {
            handler.layerMetadata(entry.getKey(), entry.getValue());
        }

        // prims are visited with an explicit stack
        final var stack = new ArrayDeque<Frame>();
        stack.push(new Frame("", children(root, names(rootFields, PRIM_CHILDREN), false)));
        while (!stack.isEmpty()) {
            final var frame = stack.peek();
            if (frame.next < frame.children.length) {
                stack.push(beginPrim(frame.children[frame.next++]));
            } else {
                stack.pop();
                if (!stack.isEmpty()) {
                    endPrim(frame.path);
                }
            }
        }
        progress.accept(input.length());
    }

    /**
     * Links each path with its children, so that the children of a prim are found without searching all the paths.
     *
     * @throws GeometryDataException if a path is not valid.
     */
    private void indexChildren() throws GeometryDataException {
        firstChild = new int[structure.pathCount()];
        nextSibling = new int[structure.pathCount()];
        Arrays.fill(firstChild, -1);
        for (var path = structure.pathCount() - 1; path >= 0; path--) {
            if (structure.hasPath(path) && path != structure.rootPath()) {
                final var parent = structure.parent(path);
                nextSibling[path] = firstChild[parent];
                firstChild[parent] = path;
            }
        }
    }

    /**
     * Gets the paths of the children or properties of a prim, in the order of the names.
     *
     * @param parent   path of the prim.
     * @param names    names.
     * @param property true to get properties, false to get prims.
     * @return paths.
     * @throws GeometryDataException if a child is missing, is repeated, or has no spec.
     */
    private int[] children(final int parent, final List<String> names, final boolean property)
            throws GeometryDataException {
        if (names.isEmpty()) {
            return new int[0];
        }
        final var byName = new HashMap<String, Integer>();
        for (var child = firstChild[parent]; child >= 0; child = nextSibling[child]) {
            if (structure.isProperty(child) == property) {
                byName.put(structure.name(child), child);
            }
        }
        final var result = new int[names.size()];
        for (var i = 0; i < result.length; i++) {
            final var child = byName.remove(names.get(i));
            if (child == null || !structure.hasSpec(child)) {
                throw new GeometryDataException(INVALID + "the " + (property ? "property " : "child ")
                        + names.get(i) + OF + structure.path(parent) + " is missing or repeated");
            }
            result[i] = child;
        }
        return result;
    }

    /**
     * Gets the fields of the spec of a path.
     *
     * @param path path.
     * @return representations of the values by the name of their fields, in the order of the field set.
     * @throws GeometryDataException if the fields are not valid.
     */
    private Map<String, Long> fields(final int path) throws GeometryDataException {
        final var result = new LinkedHashMap<String, Long>();
        for (final var field : structure.fields(path)) {
            result.put(structure.fieldName(field), structure.fieldValue(field));
        }
        return result;
    }

    /**
     * Gets a list of names of a prim.
     *
     * @param fields fields of the prim.
     * @param name   name of the field with the list.
     * @return names, empty if there is no such field.
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the value is not valid.
     */
    private List<String> names(final Map<String, Long> fields, final String name)
            throws IOException, GeometryDataException {
        final var rep = fields.get(name);
        return rep != null ? values.names(visit(rep)) : List.of();
    }

    /**
     * Reads a prim and its properties, up to its children.
     *
     * @param path path of the prim.
     * @return what is left to be visited.
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the prim is not valid.
     */
    private Frame beginPrim(final int path) throws IOException, GeometryDataException {
        final var length = structure.pathLength(path);
        if (length > FREE_PATH_LENGTH) {
            // the handler keeps the path of each prim, and nested prims can share a long name
            chargeText(length);
        }
        final var text = structure.path(path);
        try {
            if (structure.specType(path) != USDCStructure.SPEC_PRIM) {
                throw new GeometryDataException(INVALID + "a child of a prim is not a prim");
            }
            final var fields = fields(path);
            final var specifier = fields.containsKey(SPECIFIER) ? string(fields.get(SPECIFIER)) : OVER;
            final var type = fields.containsKey(TYPE_NAME) ? string(fields.get(TYPE_NAME)) : "";
            final var metadata = metadata(fields, PRIM_FIELDS);
            if (fields.containsKey(VARIANT_SET_CHILDREN)) {
                throw new GeometryDataException(UNSUPPORTED + "variantSet");
            }
            handler.beginPrim(specifier, type.isEmpty() ? null : type, structure.name(path), metadata);
            for (final var property : children(path, names(fields, PROPERTIES), true)) {
                property(property);
            }
            progress.accept(visited);
            return new Frame(text, children(path, names(fields, PRIM_CHILDREN), false));
        } catch (final GeometryDataException e) {
            throw located(e, PRIM, text, text);
        }
    }

    /**
     * Ends a prim.
     *
     * @param path path of the prim.
     * @throws GeometryDataException if the handler does not accept it.
     */
    private void endPrim(final String path) throws GeometryDataException {
        try {
            handler.endPrim();
        } catch (final GeometryDataException e) {
            throw located(e, PRIM, path, path);
        }
    }

    /**
     * Reads a property.
     *
     * @param path path of the property.
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the property is not valid.
     */
    private void property(final int path) throws IOException, GeometryDataException {
        try {
            final var name = structure.name(path);
            final var type = structure.specType(path);
            if (type == USDCStructure.SPEC_ATTRIBUTE) {
                attribute(name, fields(path));
            } else if (type == USDCStructure.SPEC_RELATIONSHIP) {
                relationship(name, fields(path));
            } else {
                throw new GeometryDataException(INVALID + "a property is not an attribute or a relationship");
            }
            progress.accept(visited);
        } catch (final GeometryDataException e) {
            // a handler names the prim of the property, which is enough
            throw located(e, "property", structure.path(path), structure.path(structure.parent(path)));
        }
    }

    /**
     * Reads an attribute.
     *
     * @param name   name.
     * @param fields fields.
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the attribute is not valid.
     */
    private void attribute(final String name, final Map<String, Long> fields)
            throws IOException, GeometryDataException {
        if (!fields.containsKey(TYPE_NAME)) {
            throw new GeometryDataException(INVALID + "the attribute " + name + " has no type");
        }
        final var type = typeName(string(fields.get(TYPE_NAME)));
        final var uniform = fields.containsKey(VARIABILITY) && UNIFORM.equals(string(fields.get(VARIABILITY)));
        final var metadata = metadata(fields, ATTRIBUTE_FIELDS);
        final var defaultRep = fields.get(DEFAULT);
        final var samples = fields.get(TIME_SAMPLES);
        final var connections = fields.get(CONNECTION_PATHS);
        final var spline = fields.get(SPLINE);

        // text declares an attribute that has more than samples and connections in a line of its own
        final var declared = defaultRep != null || isCustom(fields) || hasMetadata(fields, ATTRIBUTE_FIELDS)
                || samples == null && connections == null && spline == null;
        if (declared) {
            if (defaultRep == null) {
                handler.attribute(type, name, uniform, null, metadata);
            } else {
                defaultValue(type, name, uniform, defaultRep, metadata);
            }
        }
        if (spline != null) {
            skipOrReject(type, name, uniform, SPLINE);
        }
        if (samples != null) {
            timeSamples(type, name, uniform, samples);
        }
        if (connections != null) {
            connections(name, connections);
        }
    }

    /**
     * Gives the default value of an attribute.
     *
     * @param type     type.
     * @param name     name.
     * @param uniform  true if it is uniform.
     * @param rep      representation of the value.
     * @param metadata metadata.
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the value is not valid.
     */
    private void defaultValue(final String type, final String name, final boolean uniform, final long rep,
                              final Map<String, Object> metadata) throws IOException, GeometryDataException {
        if (isNotStored(rep)) {
            skipOrReject(type, name, uniform,
                    USDCValueRep.isArrayEdit(rep) ? "array edit" : "animation block");
            return;
        }
        visit(rep);
        if (type.endsWith(ARRAY_SUFFIX) && USDCValueRep.isArray(rep)) {
            if (USDAParser.isNumeric(type)) {
                checkNumbers(type, name, rep);
                final var sink = handler.arrayAttribute(type, name, uniform);
                readArray(rep, sink);
                if (sink != null) {
                    sink.end(metadata);
                }
                return;
            }
            if (handler.isArraySkipped(type, name)) {
                return;
            }
        }
        handler.attribute(type, name, uniform, decoded(name, rep), metadata);
    }

    /**
     * Streams the time samples of an attribute.
     *
     * @param type    type.
     * @param name    name.
     * @param uniform true if it is uniform.
     * @param rep     representation of the samples.
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the samples are not valid or not supported.
     */
    private void timeSamples(final String type, final String name, final boolean uniform, final long rep)
            throws IOException, GeometryDataException {
        if (USDCValueRep.type(rep) != USDCValueRep.TYPE_TIME_SAMPLES || USDCValueRep.isArray(rep)
                || USDCValueRep.isArrayEdit(rep)) {
            throw new GeometryDataException(INVALID + "the time samples of " + name + " have another type");
        }
        final var sink = handler.timeSamples(type, name, uniform);
        if (sink == null) {
            throw new GeometryDataException(UNSUPPORTED + TIME_SAMPLES + OF + name);
        }
        if (sink == USDAParser.SKIPPED_SAMPLES) {
            return;
        }
        final var samples = (USDCValueReader.TimeSamples) values.read(visit(rep));
        final var numeric = USDAParser.isNumeric(type);
        for (var i = 0L; i < samples.size(); i++) {
            sink.begin(samples.time(i));
            sample(type, name, numeric, samples.valueRep(i), sink);
            sink.endSample();
        }
        sink.end(new LinkedHashMap<>());
    }

    /**
     * Gives the value of a sample to its receiver.
     *
     * @param type    type of the attribute.
     * @param name    name of the attribute.
     * @param numeric true if the type is numeric.
     * @param rep     representation of the value.
     * @param sink    receiver.
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the value is not valid.
     */
    private void sample(final String type, final String name, final boolean numeric, final long rep,
                        final USDAParser.TimeSampleSink sink) throws IOException, GeometryDataException {
        if (isNotStored(rep)) {
            throw new GeometryDataException(UNSUPPORTED
                    + (USDCValueRep.isArrayEdit(rep) ? "array edit of " : "animation block of ") + name);
        }
        visit(rep);
        if (USDCValueRep.type(rep) == USDCValueRep.TYPE_VALUE_BLOCK && !USDCValueRep.isArray(rep)) {
            sink.value(null);
        } else if (!numeric) {
            final var value = decoded(name, rep);
            // the elements of a list are already counted
            if (!(value instanceof List<?>) && sink.isInHeap()) {
                charge(1);
            }
            sink.value(value);
        } else if (type.endsWith(ARRAY_SUFFIX)) {
            checkNumbers(type, name, rep);
            readArray(rep, sink);
        } else if (USDCValueRep.isArray(rep)) {
            throw new GeometryDataException(INVALID + A_SAMPLE_OF + name + " is an array and its type is " + type);
        } else {
            number(name, decoded(name, rep), sink);
        }
    }

    /**
     * Streams a scalar, a tuple or a matrix to a receiver.
     *
     * @param name  name of the attribute.
     * @param value value.
     * @param sink  receiver.
     * @throws GeometryDataException if the value is not made of numbers.
     */
    private void number(final String name, final Object value, final USDAParser.ArraySink sink)
            throws GeometryDataException {
        if (value instanceof List<?> list) {
            // values are nested as those of a matrix at most
            for (final var element : list) {
                number(name, element, sink);
            }
            return;
        }
        if (sink.isInHeap()) {
            charge(1);
        }
        if (value instanceof Long integer) {
            sink.integer(integer);
        } else if (value instanceof Double number) {
            sink.number(number.doubleValue());
        } else {
            throw new GeometryDataException(INVALID + A_SAMPLE_OF + name + " is not a number");
        }
    }

    /**
     * Checks that a value is an array of numbers.
     *
     * @param type type of the attribute.
     * @param name name of the attribute.
     * @param rep  representation of the value.
     * @throws GeometryDataException if it is not.
     */
    private static void checkNumbers(final String type, final String name, final long rep)
            throws GeometryDataException {
        if (!USDCValueRep.isArray(rep) || !USDCArrayReader.isSupported(USDCValueRep.type(rep))) {
            throw new GeometryDataException(INVALID + "expected an array of numbers for " + name + " of type " + type);
        }
    }

    /**
     * Streams an array of numbers, after checking the limit of the numbers that are kept in the heap. An array that was
     * already staged is not read again if the receiver can take the staged values.
     *
     * @param rep  representation of the array.
     * @param sink receiver, or null to only check the array.
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the array is not valid or it is over the limit.
     */
    private void readArray(final long rep, final USDAParser.ArraySink sink)
            throws IOException, GeometryDataException {
        if (sink != null && sink.isInHeap()) {
            final var count = arrays.count(rep);
            final var components = USDCArrayReader.components(USDCValueRep.type(rep));
            if (count > (maxHeapNumbers - heapNumbers) / components) {
                throw overHeapLimit();
            }
            heapNumbers += count * components;
        }
        final var known = stagedArrays.get(rep);
        if (sink != null && known != null) {
            for (final var staged : known) {
                if (sink.reuse(staged)) {
                    return;
                }
            }
        }
        arrays.read(rep, sink);
        final var staged = sink != null ? sink.staged() : null;
        if (staged != null) {
            // there is one for each way to stage the array, and the last one has all that its receiver needed
            final var all = stagedArrays.computeIfAbsent(rep, key -> new ArrayList<>(1));
            all.removeIf(other -> other.getClass() == staged.getClass());
            all.add(staged);
        }
    }

    /**
     * Counts numbers that are kept in the heap.
     *
     * @param count numbers.
     * @throws GeometryDataException if they are over the limit.
     */
    private void charge(final long count) throws GeometryDataException {
        heapNumbers += count;
        if (heapNumbers > maxHeapNumbers) {
            throw overHeapLimit();
        }
    }

    /**
     * Creates the exception of numbers over the limit of the heap.
     *
     * @return exception.
     */
    private GeometryDataException overHeapLimit() {
        return new GeometryDataException("The values of a USDC layer kept in memory are over the limit of "
                + maxHeapNumbers + " numbers");
    }

    /**
     * Skips something that cannot be read if the handler skips the samples of its attribute.
     *
     * @param type    type of the attribute.
     * @param name    name of the attribute.
     * @param uniform true if it is uniform.
     * @param what    what cannot be read.
     * @throws GeometryDataException if the samples are not skipped.
     */
    private void skipOrReject(final String type, final String name, final boolean uniform, final String what)
            throws GeometryDataException {
        if (handler.timeSamples(type, name, uniform) != USDAParser.SKIPPED_SAMPLES) {
            throw new GeometryDataException(UNSUPPORTED + what + OF + name);
        }
    }

    /**
     * Gives the targets of the connections of an attribute.
     *
     * @param name name of the attribute.
     * @param rep  representation of the list of operations.
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the value is not valid.
     */
    private void connections(final String name, final long rep) throws IOException, GeometryDataException {
        for (final var operation : pathOperations(name, rep)) {
            for (final var target : paths(operation)) {
                handler.connection(name, target);
            }
        }
    }

    /**
     * Reads a relationship.
     *
     * @param name   name.
     * @param fields fields.
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the relationship is not valid.
     */
    private void relationship(final String name, final Map<String, Long> fields)
            throws IOException, GeometryDataException {
        if (fields.containsKey(TIME_SAMPLES)) {
            throw new GeometryDataException(UNSUPPORTED + TIME_SAMPLES + OF + name);
        }
        // text discards the metadata of relationships, after checking their names, so they are not decoded
        for (final var field : fields.keySet()) {
            if (!RELATIONSHIP_FIELDS.contains(field)) {
                textName(field);
            }
        }
        final var targets = fields.get(TARGET_PATHS);
        final var operations = targets != null
                ? pathOperations(name, targets) : List.<USDCValueReader.ListOperation>of();
        // text writes a line that only declares the relationship, before those that edit its list
        final var declared = operations.isEmpty()
                || (isCustom(fields) || hasMetadata(fields, RELATIONSHIP_FIELDS))
                && operations.getFirst().kind() != USDCValueReader.ListOperationKind.EXPLICIT;
        if (declared) {
            handler.relationship(name, new ArrayList<>());
        }
        for (final var operation : operations) {
            handler.relationship(name, paths(operation));
        }
    }

    /**
     * Reads the operations of a list of paths, without those that only reorder.
     *
     * @param name name of the property.
     * @param rep  representation of the list.
     * @return operations.
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the value is not a list of paths.
     */
    private List<USDCValueReader.ListOperation> pathOperations(final String name, final long rep)
            throws IOException, GeometryDataException {
        if (USDCValueRep.type(rep) != USDCValueRep.TYPE_PATH_LIST_OP) {
            throw new GeometryDataException(INVALID + "the targets of " + name + " are not paths");
        }
        return values.listOperations(visit(rep)).stream()
                .filter(operation -> operation.kind() != USDCValueReader.ListOperationKind.ORDERED)
                .toList();
    }

    /**
     * Gets the paths of an operation.
     *
     * @param operation operation over paths.
     * @return paths.
     */
    private static List<String> paths(final USDCValueReader.ListOperation operation) {
        final var result = new ArrayList<String>(operation.items().size());
        for (final var item : operation.items()) {
            result.add(((USDAParser.PrimPath) item).path());
        }
        return result;
    }

    /**
     * Gets the metadata of a spec as text gives them.
     *
     * @param fields     fields of the spec.
     * @param structural names of the fields that are not metadata.
     * @return metadata by their names in text, in the order of the fields.
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if a value is not valid, or a metadata is not supported.
     */
    private Map<String, Object> metadata(final Map<String, Long> fields, final Set<String> structural)
            throws IOException, GeometryDataException {
        final var result = new LinkedHashMap<String, Object>();
        for (final var field : fields.entrySet()) {
            if (structural.contains(field.getKey()) || COMMENT.equals(field.getKey())) {
                continue;
            }
            final var name = textName(field.getKey());
            final long rep = field.getValue();
            if (RELOCATES.equals(name)) {
                checkEmptyRelocates(rep);
                result.put(name, new LinkedHashMap<>());
                continue;
            }
            final var value = value(visit(rep));
            if (value instanceof USDCValueReader.Unsupported) {
                // nothing reads values of these types
                continue;
            }
            if (USDCValueRep.type(rep) == USDCValueRep.TYPE_BOOL && !USDCValueRep.isArray(rep)) {
                // text reads the words as identifiers
                result.put(name, Boolean.toString(Long.valueOf(1L).equals(value)));
            } else {
                result.put(name, value);
            }
        }
        return result;
    }

    /**
     * Gets the name that a metadata has in text.
     *
     * @param field name of its field.
     * @return name.
     * @throws GeometryDataException if the metadata is not supported.
     */
    private static String textName(final String field) throws GeometryDataException {
        final var name = TEXT_NAMES.getOrDefault(field, field);
        if (USDAParser.UNSUPPORTED_METADATA.contains(name)) {
            throw new GeometryDataException(UNSUPPORTED + name);
        }
        return name;
    }

    /**
     * Checks that relocates are empty.
     *
     * @param rep representation.
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if they are not empty or the value is not valid.
     */
    private void checkEmptyRelocates(final long rep) throws IOException, GeometryDataException {
        final boolean empty;
        if (USDCValueRep.type(rep) == USDCValueRep.TYPE_RELOCATES && !USDCValueRep.isInlined(rep)) {
            empty = input.cursor(USDCValueRep.payload(rep), input.length()).readLong() == 0;
        } else {
            empty = value(rep) instanceof Map<?, ?> map && map.isEmpty();
        }
        if (!empty) {
            throw new GeometryDataException(UNSUPPORTED + RELOCATES);
        }
    }

    /**
     * Decodes a value as text gives it. Values of types that are not decoded are given as
     * {@link USDCValueReader.Unsupported}.
     *
     * @param rep representation.
     * @return value.
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the value is not valid.
     */
    private Object value(final long rep) throws IOException, GeometryDataException {
        final var type = USDCValueRep.type(rep);
        if (type == USDCValueRep.TYPE_UNREGISTERED_VALUE && !USDCValueRep.isArray(rep)) {
            return charged(asText(unregisteredValue(rep)));
        }
        if (type == USDCValueRep.TYPE_TIME_SAMPLES) {
            // only the field of the time samples of an attribute has them
            return new USDCValueReader.Unsupported(type, USDCValueRep.isArrayEdit(rep));
        }
        // path expressions are strings; one that is neither inlined nor an array is known by the reader of values
        final var isString = type == USDCValueRep.TYPE_PATH_EXPRESSION
                && (USDCValueRep.isArray(rep) || USDCValueRep.isInlined(rep));
        final var stored = isString ? USDCValueRep.of(USDCValueRep.TYPE_STRING,
                rep & (USDCValueRep.ARRAY_BIT | USDCValueRep.INLINED_BIT), USDCValueRep.payload(rep)) : rep;
        return charged(asText(values.read(stored)));
    }

    /**
     * Counts a text that is built or parsed again for each spec that refers to it: one number and one more for each
     * four characters.
     *
     * @param characters number of characters of the text.
     * @throws GeometryDataException if it is over the limit.
     */
    private void chargeText(final long characters) throws GeometryDataException {
        charge(1 + characters / CHARACTERS_PER_NUMBER);
    }

    /**
     * Counts the elements of the lists and dictionaries of a decoded value, which the handler may keep.
     *
     * @param value value.
     * @return the same value.
     * @throws GeometryDataException if they are over the limit.
     */
    private Object charged(final Object value) throws GeometryDataException {
        if (value instanceof List<?> list) {
            charge(list.size());
            for (final var element : list) {
                charged(element);
            }
        } else if (value instanceof Map<?, ?> map) {
            charge(map.size());
            for (final var element : map.values()) {
                charged(element);
            }
        }
        return value;
    }

    /**
     * Decodes the value of an attribute, which must be of a type that is decoded.
     *
     * @param name name of the attribute.
     * @param rep  representation.
     * @return value.
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the value is not valid or its type is not decoded.
     */
    private Object decoded(final String name, final long rep) throws IOException, GeometryDataException {
        final var value = value(rep);
        if (value instanceof USDCValueReader.Unsupported unsupported) {
            throw new GeometryDataException(UNSUPPORTED + "value of type " + unsupported.type() + OF + name);
        }
        return value;
    }

    /**
     * Decodes a value that no schema registers, which is stored as the source text or as a dictionary.
     *
     * @param rep representation.
     * @return value.
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the value is not valid.
     */
    private Object unregisteredValue(final long rep) throws IOException, GeometryDataException {
        // an offset, relative to its own position, jumps to the representation of the value
        final var cursor = input.cursor(USDCValueRep.payload(rep), input.length());
        final var offset = cursor.readLong();
        if (offset < Long.BYTES) {
            throw new GeometryDataException(INVALID + "wrong relative offset " + offset);
        }
        cursor.skip(offset - Long.BYTES);
        final var nested = cursor.readLong();
        final var type = USDCValueRep.type(nested);
        if (type == USDCValueRep.TYPE_DICTIONARY) {
            return values.read(nested);
        }
        if (type != USDCValueRep.TYPE_STRING && type != USDCValueRep.TYPE_TOKEN || USDCValueRep.isArray(nested)) {
            throw new GeometryDataException(WRONG_UNREGISTERED);
        }
        // a string flagged as an array edit is not decoded
        if (values.read(nested) instanceof String source) {
            chargeText(source.length());
            return USDAParser.parseSource(source);
        }
        throw new GeometryDataException(WRONG_UNREGISTERED);
    }

    /**
     * Decodes a string value.
     *
     * @param rep representation.
     * @return string.
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the value is not a string.
     */
    private String string(final long rep) throws IOException, GeometryDataException {
        if (values.read(rep) instanceof String text) {
            return text;
        }
        throw new GeometryDataException(INVALID + "a name is not a token");
    }

    /**
     * Records that a value is visited.
     *
     * @param rep representation.
     * @return the representation.
     */
    private long visit(final long rep) {
        if (!USDCValueRep.isInlined(rep)) {
            visited = Math.max(visited, Math.min(USDCValueRep.payload(rep), input.length()));
        }
        return rep;
    }

    /**
     * Gives whole numbers the type that they have in text, which writes them without decimals.
     *
     * @param value value.
     * @return value with its whole numbers as {@link Long}, or the value itself if it is not a number, a list or a
     * map.
     */
    private static Object asText(final Object value) {
        if (value instanceof Double number) {
            final double d = number;
            return d == Math.rint(d) && Math.abs(d) < PLAIN_NUMBER_LIMIT
                    && Double.doubleToRawLongBits(d) != NEGATIVE_ZERO_BITS ? (Object) (long) d : number;
        }
        if (value instanceof List<?> list) {
            final var result = new ArrayList<>(list.size());
            for (final var element : list) {
                result.add(asText(element));
            }
            return result;
        }
        if (value instanceof Map<?, ?> map) {
            final var result = new LinkedHashMap<Object, Object>();
            map.forEach((key, element) -> result.put(key, asText(element)));
            return result;
        }
        return value;
    }

    /**
     * Gets the name that a type has in text.
     *
     * @param type name of the type in the layer.
     * @return name in text.
     */
    private static String typeName(final String type) {
        final var array = type.endsWith(ARRAY_SUFFIX);
        final var element = array ? type.substring(0, type.length() - ARRAY_SUFFIX.length()) : type;
        final var name = LEGACY_TYPES.getOrDefault(element, element);
        return array ? name + ARRAY_SUFFIX : name;
    }

    /**
     * Tells whether a value is one that cannot be read because its data is not in the layer.
     *
     * @param rep representation.
     * @return true for array edits and animation blocks.
     */
    private static boolean isNotStored(final long rep) {
        return USDCValueRep.isArrayEdit(rep) || USDCValueRep.type(rep) == USDCValueRep.TYPE_ANIMATION_BLOCK;
    }

    /**
     * Tells whether a property is custom.
     *
     * @param fields fields of the property.
     * @return true if it is.
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the value is not valid.
     */
    private boolean isCustom(final Map<String, Long> fields) throws IOException, GeometryDataException {
        final var rep = fields.get(CUSTOM);
        return rep != null && Long.valueOf(1L).equals(values.read(rep));
    }

    /**
     * Tells whether a property has something that text writes between parentheses.
     *
     * @param fields     fields of the property.
     * @param structural names of the fields that are not metadata.
     * @return true if it has.
     */
    private static boolean hasMetadata(final Map<String, Long> fields, final Set<String> structural) {
        return fields.keySet().stream().anyMatch(name -> !structural.contains(name));
    }

    /**
     * Adds the path where an error was found, unless its message already tells it.
     *
     * @param e     error.
     * @param what  kind of the path.
     * @param path  path.
     * @param known path that is enough if the message already tells it.
     * @return error with the path.
     */
    private static GeometryDataException located(final GeometryDataException e, final String what,
                                                 final String path, final String known) {
        return e.getMessage().contains(known)
                ? e : new GeometryDataException(e.getMessage() + " (" + what + " " + path + ")", e);
    }

    /**
     * Prim that is being visited.
     */
    private static final class Frame {

        /**
         * Path of the prim.
         */
        private final String path;

        /**
         * Paths of its children.
         */
        private final int[] children;

        /**
         * Next child to be visited.
         */
        private int next;

        /**
         * Constructor.
         *
         * @param path     path of the prim.
         * @param children paths of its children.
         */
        private Frame(final String path, final int[] children) {
            this.path = path;
            this.children = children;
        }
    }
}
