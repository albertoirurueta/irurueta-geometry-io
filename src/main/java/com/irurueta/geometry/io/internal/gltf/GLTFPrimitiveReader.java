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
package com.irurueta.geometry.io.internal.gltf;

import com.irurueta.geometry.ProjectiveTransformation3D;
import com.irurueta.geometry.io.DataChunk;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.GeometryFeature;
import com.irurueta.geometry.io.Material;
import com.irurueta.geometry.io.MorphTarget;
import com.irurueta.geometry.io.PrimitiveType;
import com.irurueta.geometry.io.SceneSkin;
import com.irurueta.geometry.io.VertexAttribute;
import com.irurueta.geometry.io.internal.core.ChunkChecks;
import com.irurueta.geometry.io.internal.core.ChunkSplitter;
import com.irurueta.geometry.io.internal.core.ChunkStaging;
import com.irurueta.geometry.io.internal.core.InfluenceSelector;
import com.irurueta.geometry.io.internal.core.SRGBColors;
import com.irurueta.geometry.io.internal.json.AbstractJsonGeometryParser;
import java.io.IOException;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Reads the geometry of the primitives of a glTF document into {@link DataChunk} instances, either in the heap (when
 * the primitive has no more vertices than the limit of the reader) or copied by blocks to a {@link ChunkStaging} file
 * that a {@link ChunkSplitter} divides afterwards. Both ways share the code that decodes each attribute, which reads
 * blocks of the accessors with {@link GLTFAccessorReader}, so the memory used while reading does not depend on the
 * number of vertices of the primitive. A chunk read into the heap holds its vertices and the deltas of their morph
 * targets, so its memory grows with the number of vertices times the number of targets.
 * <p>
 * Conversions to the conventions of the library:
 * <ul>
 * <li>V of the texture coordinates is flipped ({@code 1 - v}): the library keeps the origin at the bottom as OBJ
 *     does.</li>
 * <li>{@code COLOR_0} of normalised integers is linear in glTF and becomes sRGB from 0 to 255 (alpha stays linear).
 * Float colours are kept linear, as float colours of the library.</li>
 * <li>Normals are normalised. A zero or non-finite normal becomes (0, 0, 1) and {@link GeometryFeature#NORMALS} is
 * recorded as repaired. Other non-finite values (texture coordinates, float colours, extra attributes) become 0 and
 * their feature is recorded. A non-finite position is an error.</li>
 * <li>Attributes whose name starts with an underscore are extra attributes that lose it. Others that the library has no
 * use for ({@code TANGENT}, {@code TEXCOORD_2}...) are ignored.</li>
 * <li>{@code JOINTS_n} and {@code WEIGHTS_n} are only read for a primitive that is given a {@link Skinning}: each
 *     vertex keeps as many influences as it says, those with the largest weights of all the pairs, and their weights
 *     add up to 1. A primitive without {@code JOINTS_0} and {@code WEIGHTS_0} is a rigid one. Without a
 *     {@link Skinning} these attributes are ignored, and they are neither read nor checked.</li>
 * <li>Morph targets are only read for a primitive that is given a {@link GLTFMorphReader.Morphing}. Their deltas are
 *     kept as they are (they are not normalised). A non-finite delta of a position is an error and one of a normal
 *     becomes 0 and {@link GeometryFeature#NORMALS} is recorded. Deltas of normals are ignored, and neither read nor
 *     checked, in a primitive without normals. {@code TANGENT} and other attributes of a target are skipped, and a
 *     target without deltas is kept without them. The bounding box is that of the base shape. An accessor of deltas
 *     must be a {@code VEC3} with an element for each vertex.</li>
 * <li>Strips, fans and loops become triangles and lines (see {@link GLTFIndexExpander}). Every index is checked.</li>
 * </ul>
 * All the accessors of a primitive must have the same number of elements as the positions. The data of a sparse
 * accessor must be in the same file access as the rest of the accessor, which is always the case for a
 * {@code .glb} and for the files written by this library.
 */
public final class GLTFPrimitiveReader {

    /**
     * Number of elements of an accessor read at once.
     */
    private static final int BLOCK_ELEMENTS = 4096;

    /**
     * Number of coordinates of a vertex.
     */
    private static final int XYZ = 3;

    /**
     * Number of texture coordinates of a vertex.
     */
    private static final int UV = 2;

    /**
     * Number of components of an RGBA colour.
     */
    private static final int RGBA = 4;

    /**
     * Highest value of an 8-bit component.
     */
    private static final float MAX_BYTE = 255.0f;

    /**
     * Prefix of the names of the attributes that are application specific.
     */
    private static final String EXTRA_PREFIX = "_";

    /**
     * Document that describes the primitives.
     */
    private final GLTFDocument document;

    /**
     * Opener of the accessors of the document.
     */
    private final GLTFAccessors accessors;

    /**
     * Features whose data was not valid and has been repaired.
     */
    private final Set<GeometryFeature> repaired;

    /**
     * Constructor.
     *
     * @param document document that describes the primitives.
     * @param buffers  source of the data of the buffers.
     * @param repaired set where the features whose invalid data has been replaced while reading are added.
     */
    public GLTFPrimitiveReader(final GLTFDocument document, final GLTFBuffers buffers,
            final Set<GeometryFeature> repaired) {
        this.document = document;
        this.accessors = new GLTFAccessors(document, buffers);
        this.repaired = repaired;
    }

    /**
     * Gets the number of vertices of a primitive.
     *
     * @param primitive primitive of the document.
     * @return number of vertices, or 0 if it has no positions.
     */
    public long vertexCount(final GLTFDocument.Primitive primitive) {
        final var accessor = primitive.attributes().get(GLTFFormat.ATTRIBUTE_POSITION);
        return accessor == null ? 0 : document.getAccessors().get(accessor).count();
    }

    /**
     * Reads a primitive into the heap. Its vertices must fit in arrays. The skin is not set in the chunk.
     *
     * @param primitive primitive of the document.
     * @param material  material of the chunk, or null.
     * @param name      name of the chunk, or null.
     * @param transform transform of the chunk, which is not applied, or null.
     * @param skinning  how the influences of the joints are read, or null for a rigid chunk.
     * @param morphing  morph targets of the primitive, or null for none.
     * @return the chunk, with joints and weights if a skinning is given and the primitive has them, and with the morph
     * targets of the morphing.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the primitive is not valid.
     */
    public DataChunk read(final GLTFDocument.Primitive primitive, final Material material, final String name,
                   final ProjectiveTransformation3D transform, final Skinning skinning,
                   final GLTFMorphReader.Morphing morphing) throws IOException, GeometryDataException {
        final var layout = layoutOf(primitive);
        final var influenceReader = influenceReaderOf(primitive, layout.count(), skinning);
        final var morphTargets = morphReadersOf(morphing, layout);
        final var count = (int) layout.count();
        final var chunk = new DataChunk();
        chunk.setPrimitiveType(layout.type());
        if (material != null) {
            chunk.setMaterial(material);
        }
        if (name != null) {
            chunk.setName(name);
        }
        if (transform != null) {
            chunk.setTransform(transform);
        }

        final var coordinates = new float[count * XYZ];
        streamFloats(layout.positions(), Fix.POSITION, new FloatArraySink(coordinates));
        chunk.setVerticesCoordinatesData(coordinates);
        setBoundingBox(chunk, coordinates);
        if (layout.normals() != null) {
            final var normals = new float[count * XYZ];
            streamFloats(layout.normals(), Fix.NORMAL, new FloatArraySink(normals));
            chunk.setNormalsData(normals);
        }
        if (layout.texCoords() != null) {
            final var values = new float[count * UV];
            streamFloats(layout.texCoords(), Fix.TEXTURE_COORDINATES, new FloatArraySink(values));
            chunk.setTextureCoordinatesData(values);
        }
        if (layout.secondTexCoords() != null) {
            final var values = new float[count * UV];
            streamFloats(layout.secondTexCoords(), Fix.SECOND_TEXTURE_COORDINATES, new FloatArraySink(values));
            chunk.setSecondTextureCoordinatesData(values);
        }
        if (layout.color() != null) {
            final var components = layout.color().getComponents();
            if (layout.floatColor()) {
                final var values = new float[count * components];
                streamFloats(layout.color(), Fix.FLOAT_COLORS, new FloatArraySink(values));
                chunk.setFloatColorData(values);
            } else {
                final var values = new short[count * components];
                streamColors(layout.color(), new ShortArraySink(values));
                chunk.setColorData(values);
            }
            chunk.setColorComponents(components);
        }
        for (final var extra : layout.extras()) {
            final var values = new float[count * extra.reader().getComponents()];
            streamFloats(extra.reader(), Fix.EXTRA_ATTRIBUTES, new FloatArraySink(values));
            chunk.addVertexAttribute(new VertexAttribute(extra.name(), extra.reader().getComponents(), values));
        }
        if (layout.needsIndices()) {
            final var indices = new int[checkedLength(layout.expanded())];
            final var position = new int[1];
            GLTFIndexExpander.expand(layout.mode(), layout.indexCount(),
                    GLTFIndexExpander.source(layout.indices(), layout.indexCount(), layout.count()),
                    index -> indices[position[0]++] = index);
            chunk.setIndicesData(indices);
        }
        if (influenceReader != null) {
            final var influences = skinning.influences();
            final var length = checkedLength(layout.count() * influences);
            final var joints = new short[length];
            final var weights = new float[length];
            streamInfluences(influenceReader, layout.count(), influences, new ShortArraySink(joints),
                    new FloatArraySink(weights));
            chunk.setInfluencesPerVertex(influences);
            chunk.setJointIndicesData(joints);
            chunk.setJointWeightsData(weights);
        }
        if (!morphTargets.isEmpty()) {
            final var targets = new ArrayList<MorphTarget>(morphTargets.size());
            for (final var target : morphTargets) {
                targets.add(new MorphTarget(target.name(), target.weight(),
                        readDeltas(target.positions(), Fix.POSITION_DELTA, count),
                        readDeltas(target.normals(), Fix.NORMAL_DELTA, count)));
            }
            chunk.setMorphTargets(targets);
        }
        ChunkChecks.check(chunk);
        return chunk;
    }

    /**
     * Copies a primitive by blocks to a staging file, which a {@link ChunkSplitter} can divide.
     *
     * @param primitive primitive of the document.
     * @param staging   staging file, which is rewritten.
     * @param material  material of the chunk, or null.
     * @param name      name of the chunk, or null.
     * @param transform transform of the chunk, which is not applied, or null.
     * @param skinning  how the influences of the joints are read, or null for a rigid chunk.
     * @param morphing  morph targets of the primitive, or null for none.
     * @return description of the staged chunk, of its joints and weights if a skinning is given and the primitive
     * has them, and of its morph targets.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the primitive is not valid.
     */
    public StagedPrimitive stage(final GLTFDocument.Primitive primitive, final ChunkStaging staging,
                                 final Material material, final String name,
                                 final ProjectiveTransformation3D transform, final Skinning skinning,
                                 final GLTFMorphReader.Morphing morphing)
                                         throws IOException, GeometryDataException {
        final var layout = layoutOf(primitive);
        final var influenceReader = influenceReaderOf(primitive, layout.count(), skinning);
        final var morphReaders = morphReadersOf(morphing, layout);
        staging.begin();
        final var floatSink = new StagingFloatSink(staging);

        final var positions = array(staging, layout.positions().getComponents(), layout.count());
        streamFloats(layout.positions(), Fix.POSITION, floatSink);
        final var normals = layout.normals() == null ? null : array(staging, XYZ, layout.count());
        if (normals != null) {
            streamFloats(layout.normals(), Fix.NORMAL, floatSink);
        }
        final var texCoords = layout.texCoords() == null ? null : array(staging, UV, layout.count());
        if (texCoords != null) {
            streamFloats(layout.texCoords(), Fix.TEXTURE_COORDINATES, floatSink);
        }
        final var secondTexCoords = layout.secondTexCoords() == null ? null : array(staging, UV, layout.count());
        if (secondTexCoords != null) {
            streamFloats(layout.secondTexCoords(), Fix.SECOND_TEXTURE_COORDINATES, floatSink);
        }
        ChunkSplitter.StoredArray colors = null;
        ChunkSplitter.StoredArray floatColors = null;
        if (layout.color() != null) {
            final var components = layout.color().getComponents();
            if (layout.floatColor()) {
                floatColors = array(staging, components, layout.count());
                streamFloats(layout.color(), Fix.FLOAT_COLORS, floatSink);
            } else {
                colors = new ChunkSplitter.StoredArray(staging.position(), 1, components,
                        AbstractJsonGeometryParser.arrayLength(layout.count() * components));
                streamColors(layout.color(), (block, length) -> {
                    for (var i = 0; i < length; i++) {
                        staging.putByte(block[i]);
                    }
                });
            }
        }
        final var extras = new ArrayList<ChunkSplitter.StoredAttribute>();
        for (final var extra : layout.extras()) {
            final var components = extra.reader().getComponents();
            extras.add(new ChunkSplitter.StoredAttribute(extra.name(), array(staging, components, layout.count())));
            streamFloats(extra.reader(), Fix.EXTRA_ATTRIBUTES, floatSink);
        }
        ChunkSplitter.StoredArray indices = null;
        long indexCount = 0;
        if (layout.needsIndices()) {
            indexCount = layout.expanded();
            indices = new ChunkSplitter.StoredArray(staging.position(), Integer.BYTES, 1,
                    AbstractJsonGeometryParser.arrayLength(indexCount));
            GLTFIndexExpander.expand(layout.mode(), layout.indexCount(),
                    GLTFIndexExpander.source(layout.indices(), layout.indexCount(), layout.count()),
                    staging::putInt);
        }
        ChunkSplitter.StoredArray joints = null;
        ChunkSplitter.StoredArray weights = null;
        if (influenceReader != null) {
            final var influences = skinning.influences();
            final var length = checkedLength(layout.count() * influences);
            // the arrays of the file are contiguous, so the accessors are read once for each of them
            joints = new ChunkSplitter.StoredArray(staging.position(), Short.BYTES, influences, length);
            streamInfluences(influenceReader, layout.count(), influences, (block, n) -> {
                for (var i = 0; i < n; i++) {
                    staging.putShort(block[i]);
                }
            }, (block, n) -> {
            });
            weights = new ChunkSplitter.StoredArray(staging.position(), Float.BYTES, influences, length);
            streamInfluences(influenceReader, layout.count(), influences, (block, n) -> {
            }, floatSink);
        }
        final var morphTargets = new ArrayList<ChunkSplitter.StoredMorphTarget>(morphReaders.size());
        for (final var target : morphReaders) {
            final var positionDeltas = stageDeltas(staging, target.positions(), Fix.POSITION_DELTA, floatSink);
            final var normalDeltas = stageDeltas(staging, target.normals(), Fix.NORMAL_DELTA, floatSink);
            morphTargets.add(new ChunkSplitter.StoredMorphTarget(target.name(), target.weight(), positionDeltas,
                    normalDeltas));
        }
        staging.end();

        return new StagedPrimitive(new ChunkSplitter.StoredChunk(material, null, layout.type(), layout.count(),
                indexCount, ByteOrder.LITTLE_ENDIAN, positions, colors, indices, texCoords, normals, name, transform,
                secondTexCoords, floatColors, extras), joints, weights, morphTargets);
    }

    /**
     * Describes where an array that is about to be written starts in the staging file.
     *
     * @param staging    staging file.
     * @param components values of each vertex.
     * @param vertices   number of vertices.
     * @return location of the array.
     * @throws GeometryDataException if the array is too large.
     */
    private static ChunkSplitter.StoredArray array(final ChunkStaging staging, final int components,
                                                   final long vertices) throws GeometryDataException {
        return new ChunkSplitter.StoredArray(staging.position(), Float.BYTES, components,
                AbstractJsonGeometryParser.arrayLength(vertices * components));
    }

    /**
     * Checks that a number of values fits in an array.
     *
     * @param length number of values.
     * @return the number as an int.
     * @throws GeometryDataException if it is too large.
     */
    private static int checkedLength(final long length) throws GeometryDataException {
        return AbstractJsonGeometryParser.arrayLength(length);
    }

    /**
     * Computes the bounding box of the coordinates of a chunk.
     *
     * @param chunk       chunk to be updated.
     * @param coordinates coordinates of its vertices.
     */
    private static void setBoundingBox(final DataChunk chunk, final float[] coordinates) {
        var minX = Float.MAX_VALUE;
        var minY = Float.MAX_VALUE;
        var minZ = Float.MAX_VALUE;
        var maxX = -Float.MAX_VALUE;
        var maxY = -Float.MAX_VALUE;
        var maxZ = -Float.MAX_VALUE;
        for (var i = 0; i + 2 < coordinates.length; i += XYZ) {
            minX = Math.min(minX, coordinates[i]);
            minY = Math.min(minY, coordinates[i + 1]);
            minZ = Math.min(minZ, coordinates[i + 2]);
            maxX = Math.max(maxX, coordinates[i]);
            maxY = Math.max(maxY, coordinates[i + 1]);
            maxZ = Math.max(maxZ, coordinates[i + 2]);
        }
        chunk.setMinX(minX);
        chunk.setMinY(minY);
        chunk.setMinZ(minZ);
        chunk.setMaxX(maxX);
        chunk.setMaxY(maxY);
        chunk.setMaxZ(maxZ);
    }

    /**
     * Reads an accessor by blocks, repairs the values and gives each block to a sink.
     *
     * @param reader accessor.
     * @param fix    repair to be made.
     * @param sink   receives the blocks.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if a value is not valid.
     */
    private void streamFloats(final GLTFAccessorReader reader, final Fix fix, final FloatSink sink)
            throws IOException, GeometryDataException {
        final var components = reader.getComponents();
        final var block = new float[BLOCK_ELEMENTS * components];
        for (var start = 0L; start < reader.getCount(); start += BLOCK_ELEMENTS) {
            final var n = (int) Math.min(BLOCK_ELEMENTS, reader.getCount() - start);
            reader.readFloats(start, n, block, 0);
            repair(fix, block, n * components);
            sink.accept(block, n * components);
        }
    }

    /**
     * Reads the colours of an accessor of normalised integers by blocks, and converts them to sRGB from 0 to 255 (the
     * alpha channel is linear and is only scaled).
     *
     * @param reader accessor.
     * @param sink   receives the blocks.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the data cannot be read.
     */
    private static void streamColors(final GLTFAccessorReader reader, final ShortSink sink)
            throws IOException, GeometryDataException {
        final var components = reader.getComponents();
        final var block = new float[BLOCK_ELEMENTS * components];
        final var converted = new short[BLOCK_ELEMENTS * components];
        for (var start = 0L; start < reader.getCount(); start += BLOCK_ELEMENTS) {
            final var n = (int) Math.min(BLOCK_ELEMENTS, reader.getCount() - start);
            reader.readFloats(start, n, block, 0);
            for (var i = 0; i < n * components; i++) {
                converted[i] = components == RGBA && i % RGBA == XYZ
                        ? (short) Math.round(Math.min(Math.max(block[i], 0.0f), 1.0f) * MAX_BYTE)
                        : SRGBColors.toSrgb(block[i]);
            }
            sink.accept(converted, n * components);
        }
    }

    /**
     * Reads the influences of all the vertices of a primitive by blocks.
     *
     * @param reader     reader of the influences.
     * @param count      number of vertices.
     * @param influences number of influences of each vertex, whose product by the vertices fits in an array.
     * @param jointSink  receives the blocks of joints.
     * @param weightSink receives the blocks of weights.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the data is not valid.
     */
    private static void streamInfluences(final GLTFInfluenceReader reader, final long count, final int influences,
            final ShortSink jointSink, final FloatSink weightSink) throws IOException, GeometryDataException {
        final var size = (int) Math.min(BLOCK_ELEMENTS, count) * influences;
        final var target = new InfluenceSelector.Target(new short[size], new float[size], influences);
        for (var start = 0L; start < count; start += BLOCK_ELEMENTS) {
            final var n = (int) Math.min(BLOCK_ELEMENTS, count - start);
            reader.readBlock(start, n, target);
            jointSink.accept(target.joints(), n * influences);
            weightSink.accept(target.weights(), n * influences);
        }
    }

    /**
     * Opens the accessors of the joints and weights of a primitive.
     *
     * @param primitive primitive of the document.
     * @param count     number of vertices.
     * @param skinning  how the influences of the joints are read, or null for a rigid chunk.
     * @return reader of the influences, or null if no skinning is given or the primitive has none.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the attributes are not valid.
     */
    private GLTFInfluenceReader influenceReaderOf(final GLTFDocument.Primitive primitive, final long count,
                                                  final Skinning skinning) throws IOException, GeometryDataException {
        return skinning == null ? null : GLTFInfluenceReader.open(document, accessors, primitive.attributes(), count,
                skinning.skin().getJointCount());
    }

    /**
     * Opens the accessors of the morph targets of a primitive.
     *
     * @param morphing morph targets of the primitive, or null for none.
     * @param layout   layout of the primitive.
     * @return accessors of each target; those of the normals are null if the primitive has no normals.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if an accessor is not valid.
     */
    private List<MorphReaders> morphReadersOf(final GLTFMorphReader.Morphing morphing, final Layout layout)
            throws IOException, GeometryDataException {
        if (morphing == null) {
            return List.of();
        }
        final var result = new ArrayList<MorphReaders>(morphing.targets().size());
        for (final var target : morphing.targets()) {
            final var positions = target.positions() < 0 ? null
                    : accessors.open(target.positions(), GLTFFormat.TYPE_VEC3, layout.count());
            final var normals = target.normals() < 0 || layout.normals() == null ? null
                    : accessors.open(target.normals(), GLTFFormat.TYPE_VEC3, layout.count());
            result.add(new MorphReaders(target.name(), target.weight(), positions, normals));
        }
        return result;
    }

    /**
     * Reads the deltas of a morph target into the heap.
     *
     * @param reader accessor, or null.
     * @param fix    repair to be made.
     * @param count  number of vertices.
     * @return the deltas, or null if there is no accessor.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if a value is not valid.
     */
    private float[] readDeltas(final GLTFAccessorReader reader, final Fix fix, final int count)
            throws IOException, GeometryDataException {
        if (reader == null) {
            return null;
        }
        final var deltas = new float[count * XYZ];
        streamFloats(reader, fix, new FloatArraySink(deltas));
        return deltas;
    }

    /**
     * Copies the deltas of a morph target to the staging file.
     *
     * @param staging staging file.
     * @param reader  accessor, or null.
     * @param fix     repair to be made.
     * @param sink    sink that writes to the staging file.
     * @return location of the deltas, or null if there is no accessor.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if a value is not valid.
     */
    private ChunkSplitter.StoredArray stageDeltas(final ChunkStaging staging, final GLTFAccessorReader reader,
            final Fix fix, final FloatSink sink) throws IOException, GeometryDataException {
        if (reader == null) {
            return null;
        }
        final var result = array(staging, XYZ, reader.getCount());
        streamFloats(reader, fix, sink);
        return result;
    }

    /**
     * Repairs a block of values.
     *
     * @param fix        repair to be made.
     * @param block      values, which are modified.
     * @param length     number of valid values.
     * @throws GeometryDataException if the values are positions or their deltas and one of them is not finite.
     */
    private void repair(final Fix fix, final float[] block, final int length) throws GeometryDataException {
        switch (fix) {
            case POSITION -> {
                for (var i = 0; i < length; i++) {
                    if (!Float.isFinite(block[i])) {
                        throw new GeometryDataException("A position is not finite");
                    }
                }
            }
            case POSITION_DELTA -> {
                for (var i = 0; i < length; i++) {
                    if (!Float.isFinite(block[i])) {
                        throw new GeometryDataException("A position delta of a morph target is not finite");
                    }
                }
            }
            case NORMAL -> {
                for (var i = 0; i + 2 < length; i += XYZ) {
                    normalise(block, i);
                }
            }
            case TEXTURE_COORDINATES, SECOND_TEXTURE_COORDINATES -> {
                for (var i = 0; i + 1 < length; i += UV) {
                    if (Float.isFinite(block[i]) && Float.isFinite(block[i + 1])) {
                        block[i + 1] = 1.0f - block[i + 1];
                    } else {
                        block[i] = 0.0f;
                        block[i + 1] = 0.0f;
                        repaired.add(fix.feature);
                    }
                }
            }
            default -> {
                for (var i = 0; i < length; i++) {
                    if (!Float.isFinite(block[i])) {
                        block[i] = 0.0f;
                        repaired.add(fix.feature);
                    }
                }
            }
        }
    }

    /**
     * Normalises a normal in place. A zero or non-finite one becomes (0, 0, 1).
     *
     * @param block  values.
     * @param offset position of the first component of the normal.
     */
    private void normalise(final float[] block, final int offset) {
        final double x = block[offset];
        final double y = block[offset + 1];
        final double z = block[offset + 2];
        final var length = Math.sqrt(x * x + y * y + z * z);
        if (length > 0.0 && Double.isFinite(length)) {
            block[offset] = (float) (x / length);
            block[offset + 1] = (float) (y / length);
            block[offset + 2] = (float) (z / length);
        } else {
            block[offset] = 0.0f;
            block[offset + 1] = 0.0f;
            block[offset + 2] = 1.0f;
            repaired.add(GeometryFeature.NORMALS);
        }
    }

    /**
     * Opens the accessors of a primitive and checks that they are consistent.
     *
     * @param primitive primitive of the document.
     * @return layout of the primitive.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the primitive is not valid.
     */
    private Layout layoutOf(final GLTFDocument.Primitive primitive) throws IOException, GeometryDataException {
        final var attributes = primitive.attributes();
        final var positionIndex = attributes.get(GLTFFormat.ATTRIBUTE_POSITION);
        if (positionIndex == null) {
            throw new GeometryDataException("A primitive has no positions");
        }
        final var count = document.getAccessors().get(positionIndex).count();
        final var type = GLTFIndexExpander.typeOf(primitive.mode());

        final var positions = accessors.open(positionIndex, GLTFFormat.TYPE_VEC3, count);
        final var normals = accessors.openOptional(attributes.get(GLTFFormat.ATTRIBUTE_NORMAL), GLTFFormat.TYPE_VEC3,
                count);
        final var texCoords = accessors.openOptional(attributes.get(GLTFFormat.ATTRIBUTE_TEXCOORD_0),
                GLTFFormat.TYPE_VEC2, count);
        final var secondTexCoords = accessors.openOptional(attributes.get(GLTFFormat.ATTRIBUTE_TEXCOORD_1),
                GLTFFormat.TYPE_VEC2, count);

        GLTFAccessorReader color = null;
        var floatColor = false;
        final var colorIndex = attributes.get(GLTFFormat.ATTRIBUTE_COLOR_0);
        if (colorIndex != null) {
            final var accessor = document.getAccessors().get(colorIndex);
            if (!GLTFFormat.TYPE_VEC3.equals(accessor.type()) && !GLTFFormat.TYPE_VEC4.equals(accessor.type())) {
                throw new GeometryDataException("COLOR_0 must be VEC3 or VEC4");
            }
            floatColor = accessor.componentType() == GLTFFormat.COMPONENT_TYPE_FLOAT;
            if (!floatColor && (!accessor.normalized() || (accessor.componentType()
                    != GLTFFormat.COMPONENT_TYPE_UNSIGNED_BYTE
                    && accessor.componentType() != GLTFFormat.COMPONENT_TYPE_UNSIGNED_SHORT))) {
                throw new GeometryDataException("COLOR_0 must be float or normalised unsigned byte or short");
            }
            color = accessors.open(colorIndex, accessor.type(), count);
        }

        final var extras = new ArrayList<Extra>();
        final var names = new TreeMap<String, Integer>();
        for (final Map.Entry<String, Integer> entry : attributes.entrySet()) {
            if (entry.getKey().length() > EXTRA_PREFIX.length() && entry.getKey().startsWith(EXTRA_PREFIX)) {
                names.put(entry.getKey().substring(EXTRA_PREFIX.length()), entry.getValue());
            }
        }
        for (final var entry : names.entrySet()) {
            final var accessor = document.getAccessors().get(entry.getValue());
            extras.add(new Extra(entry.getKey(), accessors.open(entry.getValue(), accessor.type(), count)));
        }

        GLTFAccessorReader indices = null;
        var indexCount = count;
        if (primitive.indices() >= 0) {
            final var accessor = document.getAccessors().get(primitive.indices());
            if (!GLTFFormat.TYPE_SCALAR.equals(accessor.type())
                    || (accessor.componentType() != GLTFFormat.COMPONENT_TYPE_UNSIGNED_BYTE
                    && accessor.componentType() != GLTFFormat.COMPONENT_TYPE_UNSIGNED_SHORT
                    && accessor.componentType() != GLTFFormat.COMPONENT_TYPE_UNSIGNED_INT)) {
                throw new GeometryDataException("The indices must be unsigned scalars");
            }
            indices = accessors.open(primitive.indices(), GLTFFormat.TYPE_SCALAR, accessor.count());
            indexCount = accessor.count();
        }
        final var expanded = GLTFIndexExpander.expandedCount(primitive.mode(), indexCount);
        return new Layout(primitive.mode(), type, count, positions, normals, texCoords, secondTexCoords, color,
                floatColor, extras, indices, indexCount, expanded);
    }

    /**
     * How the influences of the joints of a skinned primitive are read.
     *
     * @param skin       skin that deforms the primitive, whose joints the influences refer to.
     * @param influences number of influences of each vertex, at least 1.
     */
    public record Skinning(SceneSkin skin, int influences) {
    }

    /**
     * Primitive that has been copied to a staging file.
     *
     * @param chunk        description of the staged chunk.
     * @param joints       location of the joint indices, which are unsigned shorts, or null if it is a rigid chunk.
     * @param weights      location of the weights, which are floats, or null if it is a rigid chunk.
     * @param morphTargets location of the deltas of the morph targets, empty if there are none. It is copied.
     */
    public record StagedPrimitive(ChunkSplitter.StoredChunk chunk, ChunkSplitter.StoredArray joints,
                                  ChunkSplitter.StoredArray weights,
                                  List<ChunkSplitter.StoredMorphTarget> morphTargets) {

        /**
         * Constructor. Collections are copied.
         */
        public StagedPrimitive {
            morphTargets = List.copyOf(morphTargets);
        }
    }

    /**
     * Repairs to be made to the values of an attribute.
     */
    private enum Fix {

        /**
         * Positions: a non-finite value is an error.
         */
        POSITION(null),

        /**
         * Deltas of positions of a morph target: a non-finite value is an error.
         */
        POSITION_DELTA(null),

        /**
         * Deltas of normals of a morph target: a non-finite value becomes 0.
         */
        NORMAL_DELTA(GeometryFeature.NORMALS),

        /**
         * Normals: they are normalised.
         */
        NORMAL(GeometryFeature.NORMALS),

        /**
         * Texture coordinates: V is flipped.
         */
        TEXTURE_COORDINATES(GeometryFeature.TEXTURE_COORDINATES),

        /**
         * Second texture coordinates: V is flipped.
         */
        SECOND_TEXTURE_COORDINATES(GeometryFeature.SECOND_TEXTURE_COORDINATES),

        /**
         * Float colours: a non-finite value becomes 0.
         */
        FLOAT_COLORS(GeometryFeature.FLOAT_COLORS),

        /**
         * Extra attributes: a non-finite value becomes 0.
         */
        EXTRA_ATTRIBUTES(GeometryFeature.EXTRA_ATTRIBUTES);

        /**
         * Feature that is reported when a value is replaced.
         */
        private final GeometryFeature feature;

        /**
         * Constructor.
         *
         * @param feature feature that is reported when a value is replaced.
         */
        Fix(final GeometryFeature feature) {
            this.feature = feature;
        }
    }

    /**
     * Receives blocks of floats.
     */
    @FunctionalInterface
    private interface FloatSink {

        /**
         * Receives a block.
         *
         * @param block  values.
         * @param length number of valid values.
         * @throws IOException if an I/O error occurs.
         */
        void accept(float[] block, int length) throws IOException;
    }

    /**
     * Receives blocks of 16-bit values: colour components or joint indices.
     */
    @FunctionalInterface
    private interface ShortSink {

        /**
         * Receives a block.
         *
         * @param block  values.
         * @param length number of valid values.
         * @throws IOException if an I/O error occurs.
         */
        void accept(short[] block, int length) throws IOException;
    }

    /**
     * Description of a primitive.
     *
     * @param mode            mode of the primitive.
     * @param type            type of the primitives of the chunk.
     * @param count           number of vertices.
     * @param positions       positions.
     * @param normals         normals, or null.
     * @param texCoords       texture coordinates, or null.
     * @param secondTexCoords second texture coordinates, or null.
     * @param color           colours, or null.
     * @param floatColor      true if the colours are floats.
     * @param extras          extra attributes.
     * @param indices         indices, or null.
     * @param indexCount      number of indices or, without them, of vertices.
     * @param expanded        number of indices once strips, fans and loops are converted.
     */
    private record Layout(int mode, PrimitiveType type, long count, GLTFAccessorReader positions,
                          GLTFAccessorReader normals, GLTFAccessorReader texCoords,
                          GLTFAccessorReader secondTexCoords, GLTFAccessorReader color, boolean floatColor,
                          List<Extra> extras, GLTFAccessorReader indices, long indexCount, long expanded) {

        /**
         * Indicates whether the chunk needs indices.
         *
         * @return true if the primitive has indices or is a strip, a fan or a loop.
         */
        boolean needsIndices() {
            return indices != null || !GLTFIndexExpander.isPlain(mode);
        }
    }

    /**
     * Extra attribute of a primitive.
     *
     * @param name   name, without the underscore.
     * @param reader accessor of the values.
     */
    private record Extra(String name, GLTFAccessorReader reader) {
    }

    /**
     * Accessors of a morph target.
     *
     * @param name      name of the target, or null.
     * @param weight    weight of the target in the rest pose.
     * @param positions deltas of the positions, or null.
     * @param normals   deltas of the normals, or null.
     */
    private record MorphReaders(String name, double weight, GLTFAccessorReader positions,
                                GLTFAccessorReader normals) {
    }

    /**
     * Sink that copies floats to an array.
     */
    private static final class FloatArraySink implements FloatSink {

        /**
         * Destination.
         */
        private final float[] destination;

        /**
         * Position of the destination where the next value goes.
         */
        private int position;

        /**
         * Constructor.
         *
         * @param destination destination, large enough for all the values.
         */
        FloatArraySink(final float[] destination) {
            this.destination = destination;
        }

        /**
         * Copies a block.
         *
         * @param block  values.
         * @param length number of valid values.
         */
        @Override
        public void accept(final float[] block, final int length) {
            System.arraycopy(block, 0, destination, position, length);
            position += length;
        }
    }

    /**
     * Sink that copies 16-bit values to an array.
     */
    private static final class ShortArraySink implements ShortSink {

        /**
         * Destination.
         */
        private final short[] destination;

        /**
         * Position of the destination where the next value goes.
         */
        private int position;

        /**
         * Constructor.
         *
         * @param destination destination, large enough for all the values.
         */
        ShortArraySink(final short[] destination) {
            this.destination = destination;
        }

        /**
         * Copies a block.
         *
         * @param block  values.
         * @param length number of valid values.
         */
        @Override
        public void accept(final short[] block, final int length) {
            System.arraycopy(block, 0, destination, position, length);
            position += length;
        }
    }

    /**
     * Sink that writes floats to a staging file.
     */
    private static final class StagingFloatSink implements FloatSink {

        /**
         * Staging file.
         */
        private final ChunkStaging staging;

        /**
         * Constructor.
         *
         * @param staging staging file.
         */
        StagingFloatSink(final ChunkStaging staging) {
            this.staging = staging;
        }

        /**
         * Writes a block.
         *
         * @param block  values.
         * @param length number of valid values.
         * @throws IOException if an I/O error occurs.
         */
        @Override
        public void accept(final float[] block, final int length) throws IOException {
            for (var i = 0; i < length; i++) {
                staging.putFloat(block[i]);
            }
        }
    }
}
