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
package com.irurueta.geometry.io.internal.json;

import com.irurueta.geometry.io.DataChunk;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.MorphTarget;
import com.irurueta.geometry.io.PrimitiveType;
import com.irurueta.geometry.io.VertexAttribute;
import com.irurueta.geometry.io.internal.binary.BinaryV3Format;
import com.irurueta.geometry.io.internal.core.ChunkChecks;
import com.irurueta.geometry.io.internal.core.ChunkSplitter;
import com.irurueta.geometry.io.internal.core.ChunkStaging;
import com.irurueta.geometry.io.internal.core.StoredAnimation;
import java.io.IOException;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Copies the arrays of a chunk of a JSON document to a {@link ChunkStaging} file, by blocks and in little-endian, so
 * that a chunk with more vertices than the limit of the reader is never held in the heap. Once the chunk has been read
 * it either describes the stored chunk, to be divided by a {@link ChunkSplitter}, or, when the chunk turns out to fit
 * in the limit, reads the arrays back into a {@link DataChunk}.
 * <p>
 * The numeric arrays of the document can be JSON arrays or base64 (when the version allows it). The number of values
 * is compared with the one expected from the scalars that precede the array (when they are known) while the values are
 * copied, and every violation is reported as a {@link GeometryDataException}. Instances are used for one chunk.
 */
final class JsonChunkStager {

    /**
     * Number of coordinates of a vertex.
     */
    private static final int XYZ = AbstractJsonGeometryParser.XYZ;

    /**
     * Number of texture coordinates of a vertex.
     */
    private static final int UV = AbstractJsonGeometryParser.UV;

    /**
     * Text that ends a message about a number of values.
     */
    private static final String VALUES = " values";

    /**
     * Start of the message of base64 data that is too short.
     */
    private static final String SHORTER = "The base64 data is shorter than the expected ";

    /**
     * Maximum value of a colour component.
     */
    private static final int MAX_COLOR = 255;

    /**
     * Maximum value of a joint.
     */
    private static final int MAX_JOINT = 0xFFFF;

    /**
     * Keys of the members of an attribute that cannot be repeated.
     */
    private static final Set<String> ATTRIBUTE_KEYS = Set.of(JsonV2Format.KEY_NAME,
            JsonV2Format.KEY_COMPONENT_TYPE, JsonV2Format.KEY_COMPONENTS, JsonV2Format.KEY_VALUES);

    /**
     * Parser of the document.
     */
    private final JsonParser parser;

    /**
     * Staging file.
     */
    private final ChunkStaging staging;

    /**
     * Indicates that numeric arrays can also be strings with base64.
     */
    private final boolean base64Allowed;

    /**
     * Position after the last byte of the document.
     */
    private final long end;

    /**
     * Extra attributes that have been staged, in the order of the document.
     */
    private final List<StagedAttribute> attributes = new ArrayList<>();

    /**
     * Positions, or null if there are none.
     */
    private StagedValues positions;

    /**
     * Normals, or null if there are none.
     */
    private StagedValues normals;

    /**
     * Texture coordinates, or null if there are none.
     */
    private StagedValues texCoords;

    /**
     * Colours, or null if there are none.
     */
    private StagedValues colors;

    /**
     * Second texture coordinates, or null if there are none.
     */
    private StagedValues texCoords2;

    /**
     * Float colours, or null if there are none.
     */
    private StagedValues floatColors;

    /**
     * Indices, or null if there are none.
     */
    private StagedValues indices;

    /**
     * Joint indices, or null if there are none.
     */
    private StagedValues joints;

    /**
     * Joint weights, or null if there are none.
     */
    private StagedValues weights;

    /**
     * Morph targets.
     */
    private List<JsonMorphTarget<StagedValues>> morphTargets = List.of();

    /**
     * Indicates that {@link ChunkStaging#begin()} has been called for this chunk.
     */
    private boolean started;

    /**
     * Constructor.
     *
     * @param parser        parser of the document, placed at the value of an array of the chunk.
     * @param staging       staging file.
     * @param base64Allowed true if numeric arrays can be written as base64.
     * @param end           position after the last byte of the document.
     */
    JsonChunkStager(final JsonParser parser, final ChunkStaging staging, final boolean base64Allowed,
                    final long end) {
        this.parser = parser;
        this.staging = staging;
        this.base64Allowed = base64Allowed;
        this.end = end;
    }

    /**
     * Indicates if a member of a chunk is an array that is copied to the staging file.
     *
     * @param key key of the member, in the terms of version 2.
     * @return true if it is an array of vertices or indices.
     */
    static boolean isArray(final String key) {
        return switch (key) {
            case JsonV2Format.KEY_POSITIONS, JsonV2Format.KEY_NORMALS, JsonV2Format.KEY_TEXTURE_COORDS,
                 JsonV2Format.KEY_COLORS, JsonV2Format.KEY_TEXTURE_COORDS_2, JsonV2Format.KEY_FLOAT_COLORS,
                 JsonV2Format.KEY_INDICES, JsonV2Format.KEY_ATTRIBUTES, JsonV2Format.KEY_JOINT_INDICES,
                 JsonV2Format.KEY_JOINT_WEIGHTS, JsonV2Format.KEY_MORPH_TARGETS -> true;
            default -> false;
        };
    }

    /**
     * Copies the value of an array member to the staging file.
     *
     * @param key             key of the member, in the terms of version 2.
     * @param vertexCount     declared number of vertices, or -1.
     * @param indexCount      declared number of indices, or -1.
     * @param colorComponents declared number of colour components, or -1.
     * @param indexType       declared component type of base64 indices, or -1.
     * @param influences      declared number of influences of each vertex, or -1.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the value is not valid.
     */
    void stage(final String key, final int vertexCount, final int indexCount, final int colorComponents,
               final int indexType, final int influences) throws IOException, GeometryDataException {
        if (!started) {
            staging.begin();
            started = true;
        }
        switch (key) {
            case JsonV2Format.KEY_POSITIONS ->
                    positions = stageFloats(AbstractJsonGeometryParser.expected(vertexCount, XYZ));
            case JsonV2Format.KEY_NORMALS ->
                    normals = stageFloats(AbstractJsonGeometryParser.expected(vertexCount, XYZ));
            case JsonV2Format.KEY_TEXTURE_COORDS ->
                    texCoords = stageFloats(AbstractJsonGeometryParser.expected(vertexCount, UV));
            case JsonV2Format.KEY_TEXTURE_COORDS_2 ->
                    texCoords2 = stageFloats(AbstractJsonGeometryParser.expected(vertexCount, UV));
            case JsonV2Format.KEY_COLORS ->
                    colors = stageColors(AbstractJsonGeometryParser.expected(vertexCount, colorComponents));
            case JsonV2Format.KEY_FLOAT_COLORS ->
                    floatColors = stageFloats(AbstractJsonGeometryParser.expected(vertexCount, colorComponents));
            case JsonV2Format.KEY_INDICES -> indices = stageIndices(indexCount, indexType);
            case JsonV2Format.KEY_JOINT_INDICES ->
                    joints = stageShorts(AbstractJsonGeometryParser.expected(vertexCount, influences));
            case JsonV2Format.KEY_JOINT_WEIGHTS ->
                    weights = stageFloats(AbstractJsonGeometryParser.expected(vertexCount, influences));
            case JsonV2Format.KEY_MORPH_TARGETS ->
                    morphTargets = JsonMorphTarget.parse(parser, () -> stageDeltas(vertexCount));
            default -> stageAttributes(vertexCount);
        }
    }

    /**
     * Finishes writing the staging file. It must be called once, after the last array of the chunk.
     *
     * @throws IOException if an I/O error occurs.
     */
    void end() throws IOException {
        staging.end();
    }

    /**
     * Gets the number of vertices of the staged chunk, deduced from its positions.
     *
     * @return number of vertices, which is zero if there are no positions.
     * @throws GeometryDataException if the number of values of the positions is not a multiple of 3 or is too large.
     */
    int getVertexCount() throws GeometryDataException {
        if (positions == null) {
            return 0;
        }
        final var values = AbstractJsonGeometryParser.arrayLength(positions.count());
        if (values % XYZ != 0) {
            throw new GeometryDataException("The length of the coordinates is not a multiple of 3");
        }
        return values / XYZ;
    }

    /**
     * Gets the number of indices of the staged chunk.
     *
     * @return number of indices, which is zero if there are none.
     * @throws GeometryDataException if the number is too large.
     */
    int getIndexCount() throws GeometryDataException {
        return indices == null ? 0 : AbstractJsonGeometryParser.arrayLength(indices.count());
    }

    /**
     * Reads the staged arrays into a chunk, which must be consistent with the limit of vertices, because they are
     * held in the heap. The consistency of the chunk is not checked here.
     *
     * @param chunk chunk to be updated.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the staging file is not valid.
     */
    void fill(final DataChunk chunk) throws IOException, GeometryDataException {
        staging.openFileAccess();
        try {
            if (positions != null) {
                chunk.setVerticesCoordinatesData(readFloats(positions));
            }
            if (normals != null) {
                chunk.setNormalsData(readFloats(normals));
            }
            if (texCoords != null) {
                chunk.setTextureCoordinatesData(readFloats(texCoords));
            }
            if (colors != null) {
                chunk.setColorData(staging.readBytes(colors.offset(),
                        AbstractJsonGeometryParser.arrayLength(colors.count())));
            }
            if (texCoords2 != null) {
                chunk.setSecondTextureCoordinatesData(readFloats(texCoords2));
            }
            if (floatColors != null) {
                chunk.setFloatColorData(readFloats(floatColors));
            }
            if (indices != null) {
                chunk.setIndicesData(staging.readInts(indices.offset(), indices.size(),
                        AbstractJsonGeometryParser.arrayLength(indices.count())));
            }
            for (final var attribute : attributes) {
                chunk.addVertexAttribute(new VertexAttribute(attribute.name(), attribute.components(),
                        readFloats(attribute.values())));
            }
            fillAnimation(chunk);
        } finally {
            staging.closeFileAccess();
        }
    }

    /**
     * Describes the staged chunk, after checking its consistency like {@link ChunkChecks#check(DataChunk)} does for a
     * chunk in memory (apart from the range of the indices, which the splitter checks when it reads them).
     *
     * @param chunk           chunk with the scalars that have been read (material, name, transform and type).
     * @param vertexCount     number of vertices.
     * @param colorComponents number of colour components, or -1 if they were not declared.
     * @return description of the chunk, whose arrays are in the staging file.
     * @throws GeometryDataException if the lengths of the arrays are not consistent.
     */
    ChunkSplitter.StoredChunk describe(final DataChunk chunk, final int vertexCount, final int colorComponents)
            throws GeometryDataException {
        final var components = colorComponents >= 0 ? colorComponents : chunk.getColorComponents();
        final var indexCount = getIndexCount();
        final var type = chunk.isPrimitiveTypeAvailable() ? chunk.getPrimitiveType()
                : indices != null ? PrimitiveType.TRIANGLES : PrimitiveType.POINTS;

        check(normals, vertexCount, XYZ, "normals");
        check(texCoords, vertexCount, UV, "texture coordinates");
        check(colors, vertexCount, components, "colors");
        check(texCoords2, vertexCount, UV, "second texture coordinates");
        check(floatColors, vertexCount, components, "float colors");
        for (final var attribute : attributes) {
            check(attribute.values(), vertexCount, attribute.components(), "vertex attribute " + attribute.name());
        }
        final var primitives = type.verticesPerPrimitive();
        if (indexCount % primitives != 0 || (indexCount == 0 && vertexCount % primitives != 0)) {
            throw new GeometryDataException("The number of " + (indexCount > 0 ? "indices" : "vertices")
                    + " is not a multiple of " + primitives);
        }

        final var extras = new ArrayList<ChunkSplitter.StoredAttribute>();
        for (final var attribute : attributes) {
            extras.add(new ChunkSplitter.StoredAttribute(attribute.name(), array(attribute.values(),
                    attribute.components())));
        }
        return new ChunkSplitter.StoredChunk(chunk.isMaterialAvailable() ? chunk.getMaterial() : null, null, type,
                vertexCount, indexCount, ByteOrder.LITTLE_ENDIAN, array(positions, XYZ), array(colors, components),
                indexCount > 0 ? array(indices, 1) : null, array(texCoords, UV), array(normals, XYZ),
                chunk.isNameAvailable() ? chunk.getName() : null,
                chunk.isTransformAvailable() ? chunk.getTransform() : null, array(texCoords2, UV),
                array(floatColors, components), extras);
    }

    /**
     * Describes the animation data of the staged chunk, after checking the lengths of its arrays.
     *
     * @param node        index of the node, or -1.
     * @param skin        index of the skin, or -1.
     * @param chunk       chunk with the joint palette, if it has one.
     * @param influences  declared number of influences of each vertex, or -1.
     * @param vertexCount number of vertices.
     * @return description of the animation data.
     * @throws GeometryDataException if the lengths of the arrays are not consistent.
     */
    StoredAnimation describeAnimation(final int node, final int skin, final DataChunk chunk, final int influences,
                                      final int vertexCount) throws GeometryDataException {
        final var components = influences >= 0 ? influences : chunk.getInfluencesPerVertex();
        if ((joints == null) != (weights == null)) {
            throw new GeometryDataException("Joint indices and joint weights must be both present or both absent");
        }
        check(joints, vertexCount, components, "joint indices");
        check(weights, vertexCount, components, "joint weights");
        final var targets = new ArrayList<ChunkSplitter.StoredMorphTarget>(morphTargets.size());
        for (final var target : morphTargets) {
            check(target.positions(), vertexCount, XYZ, "position deltas");
            check(target.normals(), vertexCount, XYZ, "normal deltas");
            targets.add(new ChunkSplitter.StoredMorphTarget(target.name(), target.defaultWeight(),
                    array(target.positions(), XYZ), array(target.normals(), XYZ)));
        }
        return new StoredAnimation(node, skin, chunk.getJointPalette(), array(joints, components),
                array(weights, components), targets);
    }

    /**
     * Reads the staged animation data into a chunk.
     *
     * @param chunk chunk to be updated.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the staging file is not valid.
     */
    private void fillAnimation(final DataChunk chunk) throws IOException, GeometryDataException {
        if (joints != null) {
            final var values = staging.readInts(joints.offset(), joints.size(),
                    AbstractJsonGeometryParser.arrayLength(joints.count()));
            final var result = new short[values.length];
            for (var i = 0; i < values.length; i++) {
                result[i] = (short) values[i];
            }
            chunk.setJointIndicesData(result);
        }
        if (weights != null) {
            chunk.setJointWeightsData(readFloats(weights));
        }
        final var targets = new ArrayList<MorphTarget>(morphTargets.size());
        for (final var target : morphTargets) {
            targets.add(new MorphTarget(target.name(), target.defaultWeight(), readDeltas(target.positions()),
                    readDeltas(target.normals())));
        }
        chunk.setMorphTargets(targets);
    }

    /**
     * Reads a staged array of deltas.
     *
     * @param values array, or null.
     * @return the deltas, or null if there is no array.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the staging file is not valid or the length is not a multiple of 3.
     */
    private float[] readDeltas(final StagedValues values) throws IOException, GeometryDataException {
        if (values == null) {
            return null;
        }
        if (values.count() % XYZ != 0) {
            throw new GeometryDataException("The length of the deltas is not a multiple of 3");
        }
        return readFloats(values);
    }

    /**
     * Copies an array of deltas of a morph target.
     *
     * @param vertexCount declared number of vertices, or -1.
     * @return location of the values.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the array is not valid.
     */
    private StagedValues stageDeltas(final int vertexCount) throws IOException, GeometryDataException {
        return stageFloats(AbstractJsonGeometryParser.expected(vertexCount, XYZ));
    }

    /**
     * Copies an array of joints, which are unsigned shorts.
     *
     * @param elements expected number of values, or -1.
     * @return location of the values.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the array is not valid.
     */
    private StagedValues stageShorts(final long elements) throws IOException, GeometryDataException {
        final var expected = AbstractJsonGeometryParser.arrayLength(elements);
        final var start = staging.position();
        if (base64Allowed && parser.peek() == JsonParser.Token.STRING) {
            return new StagedValues(start, Short.BYTES, stageBase64(Short.BYTES, expected));
        }
        parser.beginArray();
        var count = 0L;
        while (parser.hasNext()) {
            checkNotFull(count, expected);
            final var value = parser.nextInt();
            if (value < 0 || value > MAX_JOINT) {
                throw new GeometryDataException("Joint out of the range 0 to " + MAX_JOINT);
            }
            staging.putShort(value);
            count++;
        }
        parser.endArray();
        checkCount(count, expected);
        return new StagedValues(start, Short.BYTES, count);
    }

    /**
     * Reads floats of a staged array.
     *
     * @param values array.
     * @return the floats.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the staging file is not valid.
     */
    private float[] readFloats(final StagedValues values) throws IOException, GeometryDataException {
        return staging.readFloats(values.offset(), AbstractJsonGeometryParser.arrayLength(values.count()));
    }

    /**
     * Checks the length of a staged array.
     *
     * @param values      array, or null.
     * @param vertexCount number of vertices.
     * @param components  values of each vertex.
     * @param name        name of the array for messages.
     * @throws GeometryDataException if the length is not the expected one.
     */
    private static void check(final StagedValues values, final int vertexCount, final int components,
                              final String name) throws GeometryDataException {
        if (values != null) {
            ChunkChecks.requireLength(AbstractJsonGeometryParser.arrayLength(values.count()), vertexCount, components,
                    name);
        }
    }

    /**
     * Gets the location of a staged array in the staging file.
     *
     * @param values     array, or null.
     * @param components values of each element.
     * @return location, or null if there is no array.
     * @throws GeometryDataException if the array is too large.
     */
    private static ChunkSplitter.StoredArray array(final StagedValues values, final int components)
            throws GeometryDataException {
        return values == null ? null : new ChunkSplitter.StoredArray(values.offset(), values.size(), components,
                AbstractJsonGeometryParser.arrayLength(values.count()));
    }

    /**
     * Copies an array of floats.
     *
     * @param elements expected number of values, or -1.
     * @return location of the values.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the array is not valid.
     */
    private StagedValues stageFloats(final long elements) throws IOException, GeometryDataException {
        final var expected = AbstractJsonGeometryParser.arrayLength(elements);
        final var start = staging.position();
        if (base64Allowed && parser.peek() == JsonParser.Token.STRING) {
            return new StagedValues(start, Float.BYTES, stageBase64(Float.BYTES, expected));
        }
        parser.beginArray();
        var count = 0L;
        while (parser.hasNext()) {
            checkNotFull(count, expected);
            if (parser.peek() == JsonParser.Token.NULL) {
                parser.nextNull();
                staging.putFloat(Float.NaN);
            } else {
                staging.putFloat(parser.nextFloat());
            }
            count++;
        }
        parser.endArray();
        checkCount(count, expected);
        return new StagedValues(start, Float.BYTES, count);
    }

    /**
     * Copies an array of colours, which are unsigned bytes.
     *
     * @param elements expected number of values, or -1.
     * @return location of the values.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the array is not valid.
     */
    private StagedValues stageColors(final long elements) throws IOException, GeometryDataException {
        final var expected = AbstractJsonGeometryParser.arrayLength(elements);
        final var start = staging.position();
        if (base64Allowed && parser.peek() == JsonParser.Token.STRING) {
            return new StagedValues(start, 1, stageBase64(1, expected));
        }
        parser.beginArray();
        var count = 0L;
        while (parser.hasNext()) {
            checkNotFull(count, expected);
            final var value = parser.nextInt();
            if (value < 0 || value > MAX_COLOR) {
                throw new GeometryDataException("Value out of the range 0 to 255");
            }
            staging.putByte(value);
            count++;
        }
        parser.endArray();
        checkCount(count, expected);
        return new StagedValues(start, 1, count);
    }

    /**
     * Copies the indices, as numbers (stored with 4 bytes) or as base64 (stored as they are).
     *
     * @param indexCount declared number of indices, or -1.
     * @param indexType  declared component type of base64 indices, or -1.
     * @return location of the values.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the array is not valid.
     */
    private StagedValues stageIndices(final int indexCount, final int indexType)
            throws IOException, GeometryDataException {
        final var start = staging.position();
        if (base64Allowed && parser.peek() == JsonParser.Token.STRING) {
            final var size = AbstractJsonGeometryParser.indexSize(indexType);
            if (size == 0) {
                throw new GeometryDataException("Base64 indices without a valid index component type");
            }
            return new StagedValues(start, size, stageBase64(size, indexCount));
        }
        parser.beginArray();
        var count = 0L;
        while (parser.hasNext()) {
            checkNotFull(count, indexCount);
            staging.putInt(parser.nextInt());
            count++;
        }
        parser.endArray();
        checkCount(count, indexCount);
        return new StagedValues(start, Integer.BYTES, count);
    }

    /**
     * Copies a base64 string, decoding it by blocks.
     *
     * @param size     size of each value in bytes.
     * @param expected expected number of values, or -1.
     * @return number of values.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the string is not valid or does not have the expected number of values.
     */
    private long stageBase64(final int size, final int expected) throws IOException, GeometryDataException {
        if (expected >= 0) {
            final var characters = ((long) expected * size + 2) / 3 * 4;
            if (characters > end - parser.getPosition()) {
                throw new GeometryDataException(SHORTER + expected + VALUES);
            }
        }
        final var bytes = parser.nextBase64((block, length) -> staging.write(block, length));
        if (bytes % size != 0) {
            throw new GeometryDataException("The base64 data is not a multiple of " + size + " bytes");
        }
        checkCount(bytes / size, expected);
        return bytes / size;
    }

    /**
     * Copies the extra attributes.
     *
     * @param vertexCount declared number of vertices, or -1.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if an attribute is not valid.
     */
    private void stageAttributes(final int vertexCount) throws IOException, GeometryDataException {
        final var names = new HashSet<String>();
        parser.beginArray();
        while (parser.hasNext()) {
            final var attribute = stageAttribute(vertexCount);
            if (!names.add(attribute.name())) {
                throw new GeometryDataException("Duplicated attribute name " + attribute.name());
            }
            attributes.add(attribute);
        }
        parser.endArray();
    }

    /**
     * Copies an extra attribute.
     *
     * @param vertexCount declared number of vertices, or -1.
     * @return the attribute.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the attribute is not valid.
     */
    private StagedAttribute stageAttribute(final int vertexCount) throws IOException, GeometryDataException {
        String name = null;
        var components = -1;
        StagedValues values = null;
        final var seen = new HashSet<String>();
        parser.beginObject();
        while (parser.hasNext()) {
            final var key = parser.nextName();
            AbstractJsonGeometryParser.checkRepeated(ATTRIBUTE_KEYS, seen, key);
            switch (key) {
                case JsonV2Format.KEY_NAME -> name = readName();
                case JsonV2Format.KEY_COMPONENT_TYPE -> {
                    final var type = parser.nextInt();
                    if (type != JsonV2Format.COMPONENT_TYPE_FLOAT) {
                        throw new GeometryDataException("Invalid component type " + type + " of an attribute");
                    }
                }
                case JsonV2Format.KEY_COMPONENTS -> {
                    components = parser.nextInt();
                    if (components < 1) {
                        throw new GeometryDataException("Invalid number of components of an attribute");
                    }
                }
                case JsonV2Format.KEY_VALUES ->
                        values = stageFloats(AbstractJsonGeometryParser.expected(vertexCount, components));
                default -> parser.skipValue();
            }
        }
        parser.endObject();
        if (name == null || name.isEmpty() || components < 1 || values == null || values.count() % components != 0) {
            throw new GeometryDataException("Invalid attribute");
        }
        return new StagedAttribute(name, components, values);
    }

    /**
     * Reads the name of an attribute.
     *
     * @return the name.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the name is too long.
     */
    private String readName() throws IOException, GeometryDataException {
        final var name = parser.nextString();
        if (name.length() > BinaryV3Format.MAX_NAME_LENGTH) {
            throw new GeometryDataException("The name is too long");
        }
        return name;
    }

    /**
     * Checks that an array that has the expected number of values does not receive more.
     *
     * @param count    number of values received.
     * @param expected expected number of values, or -1.
     * @throws GeometryDataException if one more value would exceed the expected number.
     */
    private static void checkNotFull(final long count, final int expected) throws GeometryDataException {
        if (expected >= 0 && count >= expected) {
            throw new GeometryDataException("The array has more than the expected " + expected + VALUES);
        }
    }

    /**
     * Checks the number of values of an array.
     *
     * @param count    number of values received.
     * @param expected expected number of values, or -1.
     * @throws GeometryDataException if the number is not the expected one.
     */
    private static void checkCount(final long count, final int expected) throws GeometryDataException {
        if (expected >= 0 && count != expected) {
            throw new GeometryDataException("The array has " + count + " values instead of the expected " + expected);
        }
    }

    /**
     * Location of an array copied to the staging file.
     *
     * @param offset position of the first byte.
     * @param size   size of each value in bytes.
     * @param count  number of values.
     */
    private record StagedValues(long offset, int size, long count) {
    }

    /**
     * Extra attribute copied to the staging file.
     *
     * @param name       name of the attribute.
     * @param components values of each vertex.
     * @param values     location of the values.
     */
    private record StagedAttribute(String name, int components, StagedValues values) {
    }
}
