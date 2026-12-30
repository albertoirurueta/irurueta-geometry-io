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

import com.irurueta.geometry.ProjectiveTransformation3D;
import com.irurueta.geometry.io.internal.core.ChunkChecks;
import com.irurueta.geometry.io.internal.core.SRGBColors;
import com.irurueta.geometry.io.internal.core.SceneReferences;
import com.irurueta.geometry.io.internal.gltf.GLTFAnimationWriter;
import com.irurueta.geometry.io.internal.gltf.GLTFBufferOutput;
import com.irurueta.geometry.io.internal.gltf.GLTFFormat;
import com.irurueta.geometry.io.internal.gltf.GLTFMaterialWriter;
import com.irurueta.geometry.io.internal.gltf.GLTFSceneNodes;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;

/**
 * Writes the chunks of a mesh as the binary data and the JSON of a glTF 2.0 document. Without a scene, each chunk
 * becomes one node with one mesh with one primitive. Arrays are converted by blocks while they are written to a
 * {@link GLTFBufferOutput}, so memory does not depend on the size of the chunk (only the chunks whose transform has
 * to be applied are copied).
 * <p>
 * The mapping is:
 * <ul>
 * <li>coordinates are {@code POSITION}, with the exact minimum and maximum of the stored values, and normals are
 * {@code NORMAL} with unit length (a zero normal is written as +Z);</li>
 * <li>a chunk without a material uses a white and rough material that is not metallic, because the default one of glTF
 * is fully metallic;</li>
 * <li>texture coordinates are {@code TEXCOORD_0} and {@code TEXCOORD_1} with V flipped. If only the second set is
 * present, {@code TEXCOORD_0} is an accessor without data (all zeros) because sets must be consecutive;</li>
 * <li>colours are {@code COLOR_0}: 8-bit sRGB colours become linear normalised {@code UNSIGNED_SHORT} values (alpha
 * is kept linear), with a stride of 8 bytes; floating point colours are written as they are, clamped to 0 to 1. If a
 * chunk has both, floating point colours are written;</li>
 * <li>extra attributes of 1 to 4 components are written as {@code _NAME} {@code FLOAT}; those with more components
 * are lost ({@link GeometryFeature#EXTRA_ATTRIBUTES});</li>
 * <li>indices are {@code UNSIGNED_SHORT} up to 65535 vertices and {@code UNSIGNED_INT} over it, because 65535 is the
 * restart value of the short type and cannot be an index;</li>
 * <li>the transform of a chunk is the {@code matrix} of the node when it is affine, finite and not degenerate and the
 * columns of its 3x3 block are orthogonal (so it can be decomposed into translation, rotation and scale, with
 * possibly a reflection); it is omitted when it is the identity, and otherwise it is applied to the coordinates.</li>
 * </ul>
 * glTF cannot hold non-finite values: in the coordinates they are an error, because the geometry would change, and in
 * the other attributes they are written as zero and the feature is lost. The matrix is written with the precision of
 * {@code double}. Chunks without vertices or without primitives are skipped.
 * <p>
 * With a scene, given to {@link #setScene(Scene, SceneReferences)}, the nodes, cameras and skins of the file are those
 * of the scene (see {@link GLTFSceneNodes}), and {@link #writeAnimations()} writes its animations (see
 * {@link GLTFAnimationWriter}). A chunk with a node keeps the coordinates of its mesh, so its transform
 * is not used, and a skinned one gets {@code JOINTS_n} and {@code WEIGHTS_n}. The morph targets of a chunk become the
 * {@code targets} of its primitive, their names the {@code extras.targetNames} of its mesh, and the rest weights of its
 * node the {@code weights} of the node of the file. Without a scene, morph targets are not written.
 */
class GLTFChunkWriter {

    /**
     * Largest number of vertices whose indices fit in an {@code UNSIGNED_SHORT}.
     */
    static final int MAX_SHORT_INDEX_VERTICES = 65535;

    /**
     * Tolerance used to decide that a matrix is the identity.
     */
    static final double IDENTITY_TOLERANCE = 1e-9;

    /**
     * Relative tolerance used to decide that two columns of the 3x3 block of a matrix are orthogonal, and that the
     * last row of the matrix is that of an affine transformation.
     */
    static final double ORTHOGONALITY_TOLERANCE = 1e-6;

    /**
     * Smallest length of a column of the 3x3 block of a matrix; shorter columns make the matrix degenerate.
     */
    static final double MIN_COLUMN_LENGTH = 1e-9;

    /**
     * Buffers without a URI, as in a {@code .glb}.
     */
    static final BufferUris NO_URIS = new BufferUris() {
        /**
         * Indicates that the buffer has no URI.
         *
         * @param bufferIndex index of the buffer.
         * @return always false.
         */
        @Override
        public boolean hasUri(final int bufferIndex) {
            return false;
        }

        /**
         * Never called, because there are no URIs.
         *
         * @param bufferIndex index of the buffer.
         * @param out         destination.
         */
        @Override
        public void writeUri(final int bufferIndex, final OutputStream out) {
            // there is nothing to write
        }
    };

    /**
     * Separator of the items of a JSON array or object.
     */
    private static final String COMMA = ",";

    /**
     * Start of a JSON object.
     */
    private static final String OPEN_BRACE = "{";

    /**
     * End of a JSON object.
     */
    private static final String CLOSE_BRACE = "}";

    /**
     * End of a JSON array.
     */
    private static final String CLOSE_BRACKET = "]";

    /**
     * Number of vertices converted at once.
     */
    private static final int VERTICES_PER_BLOCK = 4096;

    /**
     * Largest number of components of a vector.
     */
    private static final int MAX_COMPONENTS = 4;

    /**
     * Number of coordinates of a vertex or a normal.
     */
    private static final int XYZ = 3;

    /**
     * Number of texture coordinates of a vertex.
     */
    private static final int UV = 2;

    /**
     * Number of bytes of a float.
     */
    private static final int FLOAT_BYTES = 4;

    /**
     * Number of bytes of a short.
     */
    private static final int SHORT_BYTES = 2;

    /**
     * Number of bytes of an int.
     */
    private static final int INT_BYTES = 4;

    /**
     * Number of shorts of each colour, whatever its components, so that the stride is a multiple of 4 bytes.
     */
    private static final int SHORTS_PER_COLOR = 4;

    /**
     * Number of levels of an 8-bit colour component.
     */
    private static final int LEVELS = 256;

    /**
     * Largest value of an 8-bit colour component.
     */
    private static final int MAX_LEVEL = 255;

    /**
     * Largest value of an {@code UNSIGNED_SHORT}.
     */
    private static final int MAX_UNSIGNED_SHORT = 65535;

    /**
     * Factor that converts an 8-bit linear value into an {@code UNSIGNED_SHORT} (65535 = 255 * 257).
     */
    private static final int LINEAR_ALPHA_FACTOR = 257;

    /**
     * Number of rows and columns of a matrix.
     */
    private static final int MATRIX_SIZE = 4;

    /**
     * Last row or column of a matrix.
     */
    private static final int LAST = 3;

    /**
     * Linear value, as an {@code UNSIGNED_SHORT}, of each of the 256 levels of an sRGB component.
     */
    private static final short[] SRGB_TO_LINEAR = new short[LEVELS];

    static {
        for (var i = 0; i < LEVELS; i++) {
            SRGB_TO_LINEAR[i] = (short) Math.round(SRGBColors.toLinear((short) i) * MAX_UNSIGNED_SHORT);
        }
    }

    /**
     * Destination of the binary data.
     */
    private final GLTFBufferOutput output;

    /**
     * Writer of the materials, textures, samplers and images.
     */
    private final GLTFMaterialWriter materials;

    /**
     * JSON of the accessors.
     */
    private final List<String> accessors = new ArrayList<>();

    /**
     * JSON of the buffer views.
     */
    private final List<String> bufferViews = new ArrayList<>();

    /**
     * JSON of the meshes.
     */
    private final List<String> meshes = new ArrayList<>();

    /**
     * JSON of the nodes.
     */
    private final List<String> nodes = new ArrayList<>();

    /**
     * Number of bytes used of each buffer.
     */
    private final List<Long> bufferLengths = new ArrayList<>();

    /**
     * Nodes, meshes, skins and cameras of the scene, or null if there is none.
     */
    private GLTFSceneNodes sceneNodes;

    /**
     * Scene that is written, or null if there is none.
     */
    private Scene scene;

    /**
     * Animations of the scene, or null if they have not been written.
     */
    private GLTFAnimationWriter.Result animations;

    /**
     * Resolves the references of the chunks to the scene, or null if there is none.
     */
    private SceneReferences references;

    /**
     * Block where floats are converted.
     */
    private final float[] floatBlock = new float[VERTICES_PER_BLOCK * MAX_COMPONENTS];

    /**
     * Block where shorts are converted.
     */
    private final short[] shortBlock = new short[VERTICES_PER_BLOCK * MAX_COMPONENTS];

    /**
     * Constructor.
     *
     * @param output    destination of the binary data, which is not closed by this writer.
     * @param materials writer of the materials, which receives the materials of the chunks.
     */
    GLTFChunkWriter(final GLTFBufferOutput output, final GLTFMaterialWriter materials) {
        this.output = output;
        this.materials = materials;
    }

    /**
     * Sets the scene that the chunks belong to. It is optional, and must be called before the first chunk.
     *
     * @param newScene      scene to be written.
     * @param newReferences resolves the references of the chunks to the scene.
     * @return features of the nodes and cameras of the scene that glTF cannot hold.
     * @throws IllegalStateException if a chunk has already been written or a scene has been set.
     */
    Set<GeometryFeature> setScene(final Scene newScene, final SceneReferences newReferences) {
        if (sceneNodes != null || !meshes.isEmpty()) {
            throw new IllegalStateException("The scene must be set once, before writing any chunk");
        }
        final var lost = EnumSet.noneOf(GeometryFeature.class);
        sceneNodes = new GLTFSceneNodes(newScene, lost);
        scene = newScene;
        references = newReferences;
        return lost;
    }

    /**
     * Writes the skins of the scene, whose inverse bind matrices go in the buffers. It must be called once, after the
     * last chunk and before {@link #alignBufferLengths()}. It does nothing without a scene.
     *
     * @return features of the skins that glTF cannot hold, and {@link GeometryFeature#MORPH_TARGETS} if a node of the
     * scene has morph weights but none of its chunks has morph targets, so the weights are not written.
     * @throws IOException if the data cannot be written.
     */
    Set<GeometryFeature> writeSkins() throws IOException {
        final var lost = EnumSet.noneOf(GeometryFeature.class);
        if (sceneNodes == null) {
            return lost;
        }
        sceneNodes.checkMorphWeights(lost);
        for (var i = 0; i < sceneNodes.getSkinCount(); i++) {
            final var matrices = sceneNodes.inverseBindMatrices(i, lost);
            final var location = output.writeFloats(matrices, 0, matrices.length);
            sceneNodes.addSkin(addAccessor(addBufferView(location, 0, 0), GLTFFormat.COMPONENT_TYPE_FLOAT,
                    matrices.length / (MATRIX_SIZE * MATRIX_SIZE), GLTFFormat.TYPE_MAT4, false, null, null), lost);
        }
        return lost;
    }

    /**
     * Writes the animations of the scene, whose keyframes go in the buffers. It must be called once, after the last
     * chunk, after the scene materials have been finished and before {@link #alignBufferLengths()}. It does nothing
     * without a scene.
     *
     * @return features of the animations that glTF cannot hold.
     * @throws IOException              if the data cannot be written.
     * @throws IllegalArgumentException if an animation cannot be played or a value does not fit in a {@code float}.
     */
    Set<GeometryFeature> writeAnimations() throws IOException {
        final var lost = EnumSet.noneOf(GeometryFeature.class);
        if (sceneNodes == null) {
            return lost;
        }
        animations = new GLTFAnimationWriter(scene, sceneNodes, materials, new GLTFAnimationWriter.Accessors() {
            /**
             * Writes floats and describes them with an accessor.
             *
             * @param values values.
             * @param type   type of the elements.
             * @param count  number of elements.
             * @param min    minimum of each component, or null.
             * @param max    maximum of each component, or null.
             * @return index of the accessor.
             * @throws IOException if the data cannot be written.
             */
            @Override
            public int floats(final float[] values, final String type, final int count, final float[] min,
                              final float[] max) throws IOException {
                return addAccessor(addBufferView(output.writeFloats(values, 0, values.length), 0, 0),
                        GLTFFormat.COMPONENT_TYPE_FLOAT, count, type, false, min, max);
            }

            /**
             * Writes unsigned bytes and describes them with a scalar accessor.
             *
             * @param values values.
             * @return index of the accessor.
             * @throws IOException if the data cannot be written.
             */
            @Override
            public int bytes(final byte[] values) throws IOException {
                return addAccessor(addBufferView(output.writeBytes(values, 0, values.length), 0, 0),
                        GLTFFormat.COMPONENT_TYPE_UNSIGNED_BYTE, values.length, GLTFFormat.TYPE_SCALAR, false, null,
                        null);
            }
        }).write(lost);
        return lost;
    }

    /**
     * Gets the nodes of the file that have a mesh with morph targets for a node of the scene, once all chunks have been
     * written.
     *
     * @param sceneNode index of the node in the scene.
     * @return indices of nodes of the file.
     * @throws IllegalStateException if there is no scene.
     */
    List<Integer> morphedNodesOf(final int sceneNode) {
        if (sceneNodes == null) {
            throw new IllegalStateException("There is no scene");
        }
        return sceneNodes.morphedNodesOf(sceneNode);
    }

    /**
     * Writes a chunk: validates it, writes its arrays and keeps the JSON of its accessors, buffer views, mesh and node.
     *
     * @param chunk chunk to write.
     * @return features of the chunk that glTF cannot hold, which is empty if nothing is lost or the chunk is skipped.
     * @throws GeometryDataException if the arrays of the chunk are not consistent, a coordinate is not finite or, with
     *                               a scene, the morph targets of the chunk are not as many as the weights of its node.
     * @throws IOException           if the data cannot be written.
     */
    Set<GeometryFeature> writeChunk(final DataChunk chunk) throws GeometryDataException, IOException {
        final var vertexCount = ChunkChecks.check(chunk);
        final var lost = EnumSet.noneOf(GeometryFeature.class);
        final var indices = chunk.getIndicesData();
        if (vertexCount == 0 || indices != null && indices.length == 0) {
            return lost;
        }

        var sceneNode = GLTFSceneNodes.NONE;
        var skin = GLTFSceneNodes.NONE;
        if (sceneNodes != null) {
            sceneNode = references.nodeOf(chunk);
            skin = references.skinOf(chunk);
            if (skin == GLTFSceneNodes.NONE || !chunk.isJointIndicesDataAvailable()) {
                if (skin != GLTFSceneNodes.NONE || chunk.isJointIndicesDataAvailable()) {
                    lost.add(GeometryFeature.SKINNING);
                }
                skin = GLTFSceneNodes.NONE;
            }
        }

        var source = chunk;
        double[] matrix = null;
        // the vertices of a chunk with a node of the scene are in the space of its mesh
        if (sceneNode == GLTFSceneNodes.NONE && chunk.isTransformAvailable()) {
            final var normalised = normalisedMatrix(chunk.getTransform());
            if (normalised != null && isNodeMatrix(normalised)) {
                matrix = isIdentity(normalised) ? null : toColumnMajor(normalised);
            } else {
                source = chunk.withTransformApplied();
                if (chunk.isNormalsDataAvailable() && !source.isNormalsDataAvailable()) {
                    lost.add(GeometryFeature.NORMALS);
                }
            }
        }

        var targets = List.<MorphTarget>of();
        var morphing = GLTFSceneNodes.Morphing.NONE;
        if (sceneNodes != null && chunk.areMorphTargetsAvailable()) {
            if (source == chunk) {
                targets = chunk.getMorphTargets();
                morphing = sceneNodes.morphingOf(sceneNode, targets);
            } else {
                // deltas are in the space of the mesh, which is lost when the transform is applied
                lost.add(GeometryFeature.MORPH_TARGETS);
            }
        }

        final var attributes = new LinkedHashMap<String, Integer>();
        final var sourceIndices = source.getIndicesData();
        writeAttributes(source, vertexCount, attributes, lost);
        if (skin != GLTFSceneNodes.NONE) {
            writeInfluences(chunk, vertexCount, attributes, lost);
        }
        final var primitive = new StringBuilder("{\"attributes\":{");
        var first = true;
        for (final var entry : attributes.entrySet()) {
            primitive.append(first ? "" : COMMA).append(GLTFMaterialWriter.quote(entry.getKey())).append(':')
                    .append(entry.getValue());
            first = false;
        }
        primitive.append('}');
        if (sourceIndices != null) {
            primitive.append(",\"indices\":").append(writeIndices(sourceIndices, vertexCount));
        }
        primitive.append(",\"mode\":").append(source.getPrimitiveType().value());
        final int material;
        if (chunk.isMaterialAvailable()) {
            final var registration = materials.register(chunk.getMaterial(),
                    chunk.isTextureCoordinatesDataAvailable(), chunk.isSecondTextureCoordinatesDataAvailable());
            lost.addAll(registration.lostFeatures());
            material = registration.index();
        } else {
            material = materials.registerDefault();
        }
        primitive.append(",\"material\":").append(material);
        if (!targets.isEmpty()) {
            primitive.append(",\"targets\":[").append(writeTargets(targets, vertexCount,
                    attributes.containsKey(GLTFFormat.ATTRIBUTE_NORMAL), lost)).append(CLOSE_BRACKET);
        }
        primitive.append('}');

        if (sceneNodes != null) {
            addToScene(chunk, sceneNode, skin, morphing, primitive.toString(), matrix, lost);
            return lost;
        }
        final var name = chunk.isNameAvailable() ? "\"name\":" + GLTFMaterialWriter.quote(chunk.getName()) + COMMA : "";
        final var meshIndex = meshes.size();
        meshes.add(OPEN_BRACE + name + "\"primitives\":[" + primitive + "]}");
        final var node = new StringBuilder(OPEN_BRACE).append(name).append("\"mesh\":").append(meshIndex);
        if (matrix != null) {
            node.append(",\"matrix\":[");
            for (var i = 0; i < matrix.length; i++) {
                node.append(i > 0 ? COMMA : "").append(matrix[i]);
            }
            node.append(']');
        }
        nodes.add(node.append('}').toString());
        return lost;
    }

    /**
     * Registers a buffer view over data that was written directly to the output, such as an image.
     *
     * @param location location of the data.
     * @return index of the buffer view.
     */
    int registerBufferView(final GLTFBufferOutput.Location location) {
        return addBufferView(location, 0, 0);
    }

    /**
     * Rounds the length of every buffer up to a multiple of 4 bytes, which is the size of the data once the output has
     * been aligned. It is needed so that the declared length of a buffer with a URI is exactly its size.
     */
    void alignBufferLengths() {
        bufferLengths.replaceAll(length -> (length + GLTFFormat.GLB_ALIGNMENT - 1) / GLTFFormat.GLB_ALIGNMENT
                * GLTFFormat.GLB_ALIGNMENT);
    }

    /**
     * Writes the JSON of the document without buffers that have a URI (as in the JSON chunk of a {@code .glb}).
     *
     * @param out stream where the JSON is written, as UTF-8. It is not closed.
     * @throws IOException if the JSON cannot be written.
     */
    void writeDocument(final OutputStream out) throws IOException {
        writeDocument(out, NO_URIS);
    }

    /**
     * Writes the JSON of the document: {@code asset} with the version and the generator, the scene and only the
     * arrays that are not empty, because glTF forbids empty ones.
     *
     * @param out  stream where the JSON is written, as UTF-8. It is not closed.
     * @param uris gives the URI of each buffer.
     * @throws IOException if the JSON cannot be written.
     */
    void writeDocument(final OutputStream out, final BufferUris uris) throws IOException {
        emit(out, "{\"asset\":{\"version\":\"" + GLTFFormat.GLTF_VERSION + "\",\"generator\":\""
                + GLTFFormat.GENERATOR + "\"},\"scene\":0,\"scenes\":[{");
        final var nodeJson = sceneNodes != null ? sceneNodes.getNodes() : nodes;
        final var roots = sceneNodes != null ? sceneNodes.getRootNodes()
                : IntStream.range(0, nodes.size()).boxed().toList();
        if (!roots.isEmpty()) {
            final var indices = new StringBuilder("\"nodes\":[");
            for (var i = 0; i < roots.size(); i++) {
                indices.append(i > 0 ? COMMA : "").append(roots.get(i));
            }
            emit(out, indices.append(']').toString());
        }
        emit(out, "}]");
        writeList(out, "nodes", nodeJson);
        writeList(out, "meshes", sceneNodes != null ? sceneNodes.getMeshes() : meshes);
        if (sceneNodes != null) {
            writeList(out, "skins", sceneNodes.getSkins());
            writeList(out, "cameras", sceneNodes.getCameras());
        }
        if (animations != null) {
            writeList(out, "animations", animations.animations());
        }
        writeList(out, "materials", materials.getMaterials());
        writeList(out, "textures", materials.getTextures());
        writeList(out, "samplers", materials.getSamplers());
        writeList(out, "images", materials.getImages());
        writeList(out, "accessors", accessors);
        writeList(out, "bufferViews", bufferViews);
        if (!bufferLengths.isEmpty()) {
            emit(out, ",\"buffers\":[");
            for (var i = 0; i < bufferLengths.size(); i++) {
                emit(out, (i > 0 ? COMMA : "") + "{\"byteLength\":" + bufferLengths.get(i));
                if (uris.hasUri(i)) {
                    emit(out, ",\"uri\":\"");
                    uris.writeUri(i, out);
                    emit(out, "\"");
                }
                emit(out, CLOSE_BRACE);
            }
            emit(out, CLOSE_BRACKET);
        }
        final var extensions = new LinkedHashSet<>(materials.getExtensionsUsed());
        if (sceneNodes != null) {
            extensions.addAll(sceneNodes.getExtensionsUsed());
        }
        if (animations != null && animations.pointers()) {
            extensions.add(GLTFFormat.EXT_ANIMATION_POINTER);
        }
        if (!extensions.isEmpty()) {
            final var names = new ArrayList<String>();
            for (final var extension : extensions) {
                names.add(GLTFMaterialWriter.quote(extension));
            }
            writeList(out, "extensionsUsed", names);
        }
        emit(out, CLOSE_BRACE);
    }

    /**
     * Places the primitive of a chunk in the scene.
     *
     * @param chunk     chunk.
     * @param node      index of its node, or {@link GLTFSceneNodes#NONE}.
     * @param skin      index of its skin, or {@link GLTFSceneNodes#NONE}.
     * @param morphing  names and weights of its morph targets.
     * @param primitive JSON of the primitive.
     * @param matrix    matrix of the node of a chunk without node, or null.
     * @param lost      receives the features that cannot be written.
     */
    private void addToScene(final DataChunk chunk, final int node, final int skin,
                            final GLTFSceneNodes.Morphing morphing, final String primitive, final double[] matrix,
                            final Set<GeometryFeature> lost) {
        if (node == GLTFSceneNodes.NONE) {
            sceneNodes.addRootPrimitive(chunk.getName(), morphing, primitive, matrix, lost);
        } else {
            sceneNodes.addPrimitive(node, skin, morphing, chunk.getName(), primitive, lost);
        }
    }

    /**
     * Writes the deltas of the morph targets of a primitive. Positions are always written, as an accessor without data
     * for a target that does not have them, and normals only if the primitive has normals.
     *
     * @param targets     morph targets, which are not empty.
     * @param vertexCount number of vertices.
     * @param normals     true if the primitive has normals.
     * @param lost        receives {@link GeometryFeature#MORPH_TARGETS} if a delta is not finite, or deltas of normals
     *                    cannot be written because the primitive has no normals.
     * @return JSON of the targets, separated by commas.
     * @throws IOException if the data cannot be written.
     */
    private String writeTargets(final List<MorphTarget> targets, final int vertexCount, final boolean normals,
                                final Set<GeometryFeature> lost) throws IOException {
        final var json = new StringBuilder();
        var zeros = -1;
        for (final var target : targets) {
            final var deltas = target.getPositionDeltas();
            final int positions;
            if (deltas == null) {
                if (zeros < 0) {
                    zeros = addAccessor(-1, GLTFFormat.COMPONENT_TYPE_FLOAT, vertexCount, GLTFFormat.TYPE_VEC3,
                            false, new float[XYZ], new float[XYZ]);
                }
                positions = zeros;
            } else {
                positions = writePositionDeltas(deltas, vertexCount, lost);
            }
            json.append(json.isEmpty() ? "" : COMMA).append(OPEN_BRACE);
            appendAccessor(json, GLTFFormat.ATTRIBUTE_POSITION, positions);
            if (target.getNormalDeltas() != null) {
                if (normals) {
                    final var location = writeFloatArray(target.getNormalDeltas(), XYZ, Kind.PLAIN,
                            GeometryFeature.MORPH_TARGETS, lost);
                    appendAccessor(json.append(COMMA), GLTFFormat.ATTRIBUTE_NORMAL,
                            addFloatAccessor(location, vertexCount, GLTFFormat.TYPE_VEC3));
                } else {
                    lost.add(GeometryFeature.MORPH_TARGETS);
                }
            }
            json.append(CLOSE_BRACE);
        }
        return json.toString();
    }

    /**
     * Writes the deltas of the positions of a morph target, with their bounds. A delta that is not finite is written as
     * zero.
     *
     * @param deltas      deltas.
     * @param vertexCount number of vertices.
     * @param lost        receives {@link GeometryFeature#MORPH_TARGETS} if a delta is not finite.
     * @return index of the accessor.
     * @throws IOException if the data cannot be written.
     */
    private int writePositionDeltas(final float[] deltas, final int vertexCount, final Set<GeometryFeature> lost)
            throws IOException {
        final var min = new float[XYZ];
        final var max = new float[XYZ];
        Arrays.fill(min, Float.POSITIVE_INFINITY);
        Arrays.fill(max, Float.NEGATIVE_INFINITY);
        for (var i = 0; i < deltas.length; i++) {
            final var value = finite(deltas[i], GeometryFeature.MORPH_TARGETS, lost);
            min[i % XYZ] = Math.min(min[i % XYZ], value);
            max[i % XYZ] = Math.max(max[i % XYZ], value);
        }
        final var location = writeFloatArray(deltas, XYZ, Kind.PLAIN, GeometryFeature.MORPH_TARGETS, lost);
        return addAccessor(addBufferView(location, GLTFFormat.TARGET_ARRAY_BUFFER, 0),
                GLTFFormat.COMPONENT_TYPE_FLOAT, vertexCount, GLTFFormat.TYPE_VEC3, false, min, max);
    }

    /**
     * Writes the joints and weights of a skinned chunk.
     *
     * @param chunk       chunk.
     * @param vertexCount number of vertices.
     * @param attributes  receives the accessors.
     * @param lost        receives the features that cannot be written.
     * @throws IOException if the data cannot be written.
     */
    private void writeInfluences(final DataChunk chunk, final int vertexCount,
                                 final Map<String, Integer> attributes, final Set<GeometryFeature> lost)
            throws IOException {
        final var influences = GLTFSceneNodes.influences(chunk, lost);
        final var perVertex = influences.sets() * GLTFSceneNodes.INFLUENCES_PER_SET;
        for (var set = 0; set < influences.sets(); set++) {
            final var offset = set * GLTFSceneNodes.INFLUENCES_PER_SET;
            final var jointBytes = (long) vertexCount * GLTFSceneNodes.INFLUENCES_PER_SET * SHORT_BYTES;
            final var jointStart = output.beginArray(jointBytes);
            for (var from = 0; from < vertexCount; from += VERTICES_PER_BLOCK) {
                final var count = Math.min(VERTICES_PER_BLOCK, vertexCount - from);
                for (var v = 0; v < count; v++) {
                    System.arraycopy(influences.joints(), (from + v) * perVertex + offset, shortBlock,
                            v * GLTFSceneNodes.INFLUENCES_PER_SET, GLTFSceneNodes.INFLUENCES_PER_SET);
                }
                output.appendShorts(shortBlock, 0, count * GLTFSceneNodes.INFLUENCES_PER_SET);
            }
            attributes.put(GLTFFormat.ATTRIBUTE_JOINTS_PREFIX + set, addAccessor(
                    addBufferView(output.endArray(jointStart, jointBytes), GLTFFormat.TARGET_ARRAY_BUFFER, 0),
                    GLTFFormat.COMPONENT_TYPE_UNSIGNED_SHORT, vertexCount, GLTFFormat.TYPE_VEC4, false, null, null));

            final var weightBytes = (long) vertexCount * GLTFSceneNodes.INFLUENCES_PER_SET * FLOAT_BYTES;
            final var weightStart = output.beginArray(weightBytes);
            for (var from = 0; from < vertexCount; from += VERTICES_PER_BLOCK) {
                final var count = Math.min(VERTICES_PER_BLOCK, vertexCount - from);
                for (var v = 0; v < count; v++) {
                    System.arraycopy(influences.weights(), (from + v) * perVertex + offset, floatBlock,
                            v * GLTFSceneNodes.INFLUENCES_PER_SET, GLTFSceneNodes.INFLUENCES_PER_SET);
                }
                output.appendFloats(floatBlock, 0, count * GLTFSceneNodes.INFLUENCES_PER_SET);
            }
            attributes.put(GLTFFormat.ATTRIBUTE_WEIGHTS_PREFIX + set, addFloatAccessor(
                    output.endArray(weightStart, weightBytes), vertexCount, GLTFFormat.TYPE_VEC4));
        }
    }

    /**
     * Writes the attributes of a chunk.
     *
     * @param chunk       chunk to write, without a transform that has to be applied.
     * @param vertexCount number of vertices.
     * @param attributes  receives the accessor of each attribute.
     * @param lost        receives the features that cannot be written.
     * @throws GeometryDataException if a coordinate is not finite.
     * @throws IOException           if the data cannot be written.
     */
    private void writeAttributes(final DataChunk chunk, final int vertexCount,
                                 final Map<String, Integer> attributes, final Set<GeometryFeature> lost)
            throws GeometryDataException, IOException {
        final var min = new float[XYZ];
        final var max = new float[XYZ];
        Arrays.fill(min, Float.POSITIVE_INFINITY);
        Arrays.fill(max, Float.NEGATIVE_INFINITY);
        final var positions = writePositions(chunk.getVerticesCoordinatesData(), min, max);
        attributes.put(GLTFFormat.ATTRIBUTE_POSITION, addAccessor(
                addBufferView(positions, GLTFFormat.TARGET_ARRAY_BUFFER, 0), GLTFFormat.COMPONENT_TYPE_FLOAT,
                vertexCount, GLTFFormat.TYPE_VEC3, false, min, max));

        if (chunk.isNormalsDataAvailable()) {
            attributes.put(GLTFFormat.ATTRIBUTE_NORMAL, addFloatAccessor(
                    writeFloatArray(chunk.getNormalsData(), XYZ, Kind.NORMAL, GeometryFeature.NORMALS, lost),
                    vertexCount, GLTFFormat.TYPE_VEC3));
        }
        if (chunk.isTextureCoordinatesDataAvailable()) {
            attributes.put(GLTFFormat.ATTRIBUTE_TEXCOORD_0, addFloatAccessor(
                    writeFloatArray(chunk.getTextureCoordinatesData(), UV, Kind.UV,
                            GeometryFeature.TEXTURE_COORDINATES, lost), vertexCount, GLTFFormat.TYPE_VEC2));
        } else if (chunk.isSecondTextureCoordinatesDataAvailable()) {
            attributes.put(GLTFFormat.ATTRIBUTE_TEXCOORD_0, addAccessor(-1, GLTFFormat.COMPONENT_TYPE_FLOAT,
                    vertexCount, GLTFFormat.TYPE_VEC2, false, null, null));
        }
        if (chunk.isSecondTextureCoordinatesDataAvailable()) {
            attributes.put(GLTFFormat.ATTRIBUTE_TEXCOORD_1, addFloatAccessor(
                    writeFloatArray(chunk.getSecondTextureCoordinatesData(), UV, Kind.UV,
                            GeometryFeature.SECOND_TEXTURE_COORDINATES, lost), vertexCount, GLTFFormat.TYPE_VEC2));
        }
        if (chunk.isFloatColorDataAvailable()) {
            writeFloatColors(chunk, vertexCount, attributes, lost);
            if (chunk.isColorDataAvailable()) {
                // glTF has a single set of colors: the colors from 0 to 255 are not written
                lost.add(GeometryFeature.VERTEX_COLORS);
            }
        } else if (chunk.isColorDataAvailable()) {
            writeShortColors(chunk, vertexCount, attributes);
        }
        for (final var extra : chunk.getVertexAttributes()) {
            if (extra.getComponents() > MAX_COMPONENTS) {
                lost.add(GeometryFeature.EXTRA_ATTRIBUTES);
            } else {
                attributes.put("_" + extra.getName(), addFloatAccessor(
                        writeFloatArray(extra.getValues(), extra.getComponents(), Kind.PLAIN,
                                GeometryFeature.EXTRA_ATTRIBUTES, lost),
                        vertexCount, typeOf(extra.getComponents())));
            }
        }
    }

    /**
     * Writes the coordinates by blocks.
     *
     * @param values coordinates to write.
     * @param min    receives the minimum of each coordinate.
     * @param max    receives the maximum of each coordinate.
     * @return location of the data.
     * @throws GeometryDataException if a coordinate is not finite.
     * @throws IOException           if the data cannot be written.
     */
    private GLTFBufferOutput.Location writePositions(final float[] values, final float[] min, final float[] max)
            throws GeometryDataException, IOException {
        for (var i = 0; i < values.length; i++) {
            if (!Float.isFinite(values[i])) {
                throw new GeometryDataException("The coordinates of the vertex " + i / XYZ
                        + " of a chunk are not finite, and glTF cannot hold them");
            }
            min[i % XYZ] = Math.min(min[i % XYZ], values[i]);
            max[i % XYZ] = Math.max(max[i % XYZ], values[i]);
        }
        return output.writeFloats(values, 0, values.length);
    }

    /**
     * Writes an array of floats converting it by blocks.
     *
     * @param values     values to write.
     * @param components number of values of each vertex.
     * @param kind       conversion applied to each block.
     * @param feature    feature that is lost if a value is not finite.
     * @param lost       receives the feature if a value is not finite.
     * @return location of the data.
     * @throws IOException if the data cannot be written.
     */
    private GLTFBufferOutput.Location writeFloatArray(final float[] values, final int components, final Kind kind,
                                                      final GeometryFeature feature,
                                                      final Set<GeometryFeature> lost) throws IOException {
        final var bytes = (long) values.length * FLOAT_BYTES;
        final var start = output.beginArray(bytes);
        final var perBlock = VERTICES_PER_BLOCK * components;
        for (var from = 0; from < values.length; from += perBlock) {
            final var count = Math.min(perBlock, values.length - from);
            for (var i = 0; i < count; i++) {
                floatBlock[i] = finite(values[from + i], feature, lost);
            }
            switch (kind) {
                case NORMAL -> normalise(count);
                case UV -> flipV(count);
                default -> {
                    // written as they are
                }
            }
            output.appendFloats(floatBlock, 0, count);
        }
        return output.endArray(start, bytes);
    }

    /**
     * Gives unit length to the normals of the block; a normal without length is written as +Z.
     *
     * @param count number of values of the block.
     */
    private void normalise(final int count) {
        for (var i = 0; i < count; i += XYZ) {
            final double x = floatBlock[i];
            final double y = floatBlock[i + 1];
            final double z = floatBlock[i + 2];
            final var length = Math.sqrt(x * x + y * y + z * z);
            if (length > 0.0 && Double.isFinite(length)) {
                floatBlock[i] = (float) (x / length);
                floatBlock[i + 1] = (float) (y / length);
                floatBlock[i + 2] = (float) (z / length);
            } else {
                floatBlock[i] = 0.0f;
                floatBlock[i + 1] = 0.0f;
                floatBlock[i + 2] = 1.0f;
            }
        }
    }

    /**
     * Flips the V coordinate of the block, because glTF has the origin of images at the top left.
     *
     * @param count number of values of the block.
     */
    private void flipV(final int count) {
        for (var i = 1; i < count; i += UV) {
            floatBlock[i] = 1.0f - floatBlock[i];
        }
    }

    /**
     * Writes 8-bit sRGB colours as linear normalised {@code UNSIGNED_SHORT} values.
     *
     * @param chunk       chunk with colours.
     * @param vertexCount number of vertices.
     * @param attributes  receives the accessor.
     * @throws IOException if the data cannot be written.
     */
    private void writeShortColors(final DataChunk chunk, final int vertexCount,
                                  final Map<String, Integer> attributes) throws IOException {
        final var colors = chunk.getColorData();
        final var components = chunk.getColorComponents();
        final var alpha = hasAlpha(components);
        final var green = components >= XYZ ? 1 : 0;
        final var blue = components >= XYZ ? 2 : 0;
        final var alphaIndex = components == UV ? 1 : XYZ;
        final var bytes = (long) vertexCount * SHORTS_PER_COLOR * SHORT_BYTES;
        final var start = output.beginArray(bytes);
        for (var from = 0; from < vertexCount; from += VERTICES_PER_BLOCK) {
            final var count = Math.min(VERTICES_PER_BLOCK, vertexCount - from);
            for (var v = 0; v < count; v++) {
                final var base = (from + v) * components;
                final var target = v * SHORTS_PER_COLOR;
                shortBlock[target] = SRGB_TO_LINEAR[level(colors[base])];
                shortBlock[target + 1] = SRGB_TO_LINEAR[level(colors[base + green])];
                shortBlock[target + 2] = SRGB_TO_LINEAR[level(colors[base + blue])];
                shortBlock[target + XYZ] = alpha ? (short) (level(colors[base + alphaIndex]) * LINEAR_ALPHA_FACTOR)
                        : 0;
            }
            output.appendShorts(shortBlock, 0, count * SHORTS_PER_COLOR);
        }
        final var location = output.endArray(start, bytes);
        attributes.put(GLTFFormat.ATTRIBUTE_COLOR_0, addAccessor(
                addBufferView(location, GLTFFormat.TARGET_ARRAY_BUFFER, SHORTS_PER_COLOR * SHORT_BYTES),
                GLTFFormat.COMPONENT_TYPE_UNSIGNED_SHORT, vertexCount, alpha ? GLTFFormat.TYPE_VEC4
                        : GLTFFormat.TYPE_VEC3, true, null, null));
    }

    /**
     * Writes floating point colours clamped to 0 to 1.
     *
     * @param chunk       chunk with colours.
     * @param vertexCount number of vertices.
     * @param attributes  receives the accessor.
     * @param lost        receives the feature if a component is not finite.
     * @throws IOException if the data cannot be written.
     */
    private void writeFloatColors(final DataChunk chunk, final int vertexCount,
                                  final Map<String, Integer> attributes, final Set<GeometryFeature> lost)
            throws IOException {
        final var colors = chunk.getFloatColorData();
        final var components = chunk.getColorComponents();
        final var alpha = hasAlpha(components);
        final var outComponents = alpha ? MAX_COMPONENTS : XYZ;
        final var green = components >= XYZ ? 1 : 0;
        final var blue = components >= XYZ ? 2 : 0;
        final var alphaIndex = components == UV ? 1 : XYZ;
        final var bytes = (long) vertexCount * outComponents * FLOAT_BYTES;
        final var start = output.beginArray(bytes);
        for (var from = 0; from < vertexCount; from += VERTICES_PER_BLOCK) {
            final var count = Math.min(VERTICES_PER_BLOCK, vertexCount - from);
            for (var v = 0; v < count; v++) {
                final var base = (from + v) * components;
                final var target = v * outComponents;
                floatBlock[target] = unit(colors[base], lost);
                floatBlock[target + 1] = unit(colors[base + green], lost);
                floatBlock[target + 2] = unit(colors[base + blue], lost);
                if (alpha) {
                    floatBlock[target + XYZ] = unit(colors[base + alphaIndex], lost);
                }
            }
            output.appendFloats(floatBlock, 0, count * outComponents);
        }
        attributes.put(GLTFFormat.ATTRIBUTE_COLOR_0, addFloatAccessor(output.endArray(start, bytes), vertexCount,
                alpha ? GLTFFormat.TYPE_VEC4 : GLTFFormat.TYPE_VEC3));
    }

    /**
     * Writes the indices, as shorts when the vertices allow it.
     *
     * @param indices     indices to write.
     * @param vertexCount number of vertices.
     * @return index of the accessor.
     * @throws IOException if the data cannot be written.
     */
    private int writeIndices(final int[] indices, final int vertexCount) throws IOException {
        final GLTFBufferOutput.Location location;
        final int componentType;
        if (vertexCount <= MAX_SHORT_INDEX_VERTICES) {
            final var bytes = (long) indices.length * SHORT_BYTES;
            final var start = output.beginArray(bytes);
            for (var from = 0; from < indices.length; from += shortBlock.length) {
                final var count = Math.min(shortBlock.length, indices.length - from);
                for (var i = 0; i < count; i++) {
                    shortBlock[i] = (short) indices[from + i];
                }
                output.appendShorts(shortBlock, 0, count);
            }
            location = output.endArray(start, bytes);
            componentType = GLTFFormat.COMPONENT_TYPE_UNSIGNED_SHORT;
        } else {
            final var bytes = (long) indices.length * INT_BYTES;
            final var start = output.beginArray(bytes);
            output.appendInts(indices, 0, indices.length);
            location = output.endArray(start, bytes);
            componentType = GLTFFormat.COMPONENT_TYPE_UNSIGNED_INT;
        }
        return addAccessor(addBufferView(location, GLTFFormat.TARGET_ELEMENT_ARRAY_BUFFER, 0), componentType,
                indices.length, GLTFFormat.TYPE_SCALAR, false, null, null);
    }

    /**
     * Adds the buffer view of an array of floats and the accessor that describes it.
     *
     * @param location location of the data.
     * @param count    number of elements.
     * @param type     type of the elements.
     * @return index of the accessor.
     */
    private int addFloatAccessor(final GLTFBufferOutput.Location location, final long count, final String type) {
        return addAccessor(addBufferView(location, GLTFFormat.TARGET_ARRAY_BUFFER, 0),
                GLTFFormat.COMPONENT_TYPE_FLOAT, count, type, false, null, null);
    }

    /**
     * Adds a buffer view.
     *
     * @param location location of the data.
     * @param target   target of the view, or 0 for none.
     * @param stride   stride in bytes, or 0 for tightly packed data.
     * @return index of the buffer view.
     */
    private int addBufferView(final GLTFBufferOutput.Location location, final int target, final int stride) {
        while (bufferLengths.size() <= location.bufferIndex()) {
            bufferLengths.add(0L);
        }
        final var end = location.offset() + location.length();
        if (end > bufferLengths.get(location.bufferIndex())) {
            bufferLengths.set(location.bufferIndex(), end);
        }
        final var json = new StringBuilder("{\"buffer\":").append(location.bufferIndex())
                .append(",\"byteOffset\":").append(location.offset())
                .append(",\"byteLength\":").append(location.length());
        if (stride > 0) {
            json.append(",\"byteStride\":").append(stride);
        }
        if (target > 0) {
            json.append(",\"target\":").append(target);
        }
        bufferViews.add(json.append('}').toString());
        return bufferViews.size() - 1;
    }

    /**
     * Adds an accessor.
     *
     * @param view          index of the buffer view, or a negative value for an accessor without data (all zeros).
     * @param componentType type of the components.
     * @param count         number of elements.
     * @param type          type of the elements.
     * @param normalized    true if integers are normalised.
     * @param min           minimum of each component, or null.
     * @param max           maximum of each component, or null.
     * @return index of the accessor.
     */
    private int addAccessor(final int view, final int componentType, final long count, final String type,
                            final boolean normalized, final float[] min, final float[] max) {
        final var json = new StringBuilder(OPEN_BRACE);
        if (view >= 0) {
            json.append("\"bufferView\":").append(view).append(',');
        }
        json.append("\"componentType\":").append(componentType).append(",\"count\":").append(count)
                .append(",\"type\":\"").append(type).append('"');
        if (normalized) {
            json.append(",\"normalized\":true");
        }
        if (min != null) {
            json.append(",\"min\":").append(array(min)).append(",\"max\":").append(array(max));
        }
        accessors.add(json.append('}').toString());
        return accessors.size() - 1;
    }

    /**
     * Appends the member of an object that gives the accessor of an attribute.
     *
     * @param json      destination.
     * @param attribute name of the attribute.
     * @param accessor  index of the accessor.
     */
    private static void appendAccessor(final StringBuilder json, final String attribute, final int accessor) {
        json.append(GLTFMaterialWriter.quote(attribute)).append(':').append(accessor);
    }

    /**
     * Gets the JSON of an array of numbers.
     *
     * @param values values.
     * @return JSON array.
     */
    private static String array(final float[] values) {
        final var json = new StringBuilder("[");
        for (var i = 0; i < values.length; i++) {
            json.append(i > 0 ? COMMA : "").append(GLTFMaterialWriter.number(values[i]));
        }
        return json.append(']').toString();
    }

    /**
     * Gets the glTF type of a vector.
     *
     * @param components number of components, from 1 to 4.
     * @return glTF type.
     */
    private static String typeOf(final int components) {
        return switch (components) {
            case 1 -> GLTFFormat.TYPE_SCALAR;
            case UV -> GLTFFormat.TYPE_VEC2;
            case XYZ -> GLTFFormat.TYPE_VEC3;
            default -> GLTFFormat.TYPE_VEC4;
        };
    }

    /**
     * Indicates if colours with a number of components have alpha: 2 components are grey and alpha, 4 or more are RGBA.
     *
     * @param components number of components of a colour.
     * @return true if there is alpha.
     */
    private static boolean hasAlpha(final int components) {
        return components == UV || components >= MAX_COMPONENTS;
    }

    /**
     * Limits an 8-bit colour component to its range.
     *
     * @param value component.
     * @return component from 0 to 255.
     */
    private static int level(final short value) {
        return Math.min(Math.max(value, 0), MAX_LEVEL);
    }

    /**
     * Limits a floating point colour component to 0 to 1, with zero for non finite values.
     *
     * @param value component.
     * @param lost  receives {@link GeometryFeature#FLOAT_COLORS} if the component is not finite.
     * @return component from 0 to 1.
     */
    private static float unit(final float value, final Set<GeometryFeature> lost) {
        return Math.min(Math.max(finite(value, GeometryFeature.FLOAT_COLORS, lost), 0.0f), 1.0f);
    }

    /**
     * Replaces a non-finite value by zero, and reports it.
     *
     * @param value   value to be written.
     * @param feature feature that the value belongs to.
     * @param lost    receives the feature if the value is not finite.
     * @return the value, or zero if it is not finite.
     */
    private static float finite(final float value, final GeometryFeature feature, final Set<GeometryFeature> lost) {
        if (Float.isFinite(value)) {
            return value;
        }
        lost.add(feature);
        return 0.0f;
    }

    /**
     * Gets the matrix of a transformation divided by its last element.
     *
     * @param transformation transformation.
     * @return matrix in row-major order, or null if it has a non finite value or its last element is zero.
     */
    private static double[][] normalisedMatrix(final ProjectiveTransformation3D transformation) {
        final var matrix = transformation.asMatrix();
        final var scale = matrix.getElementAt(LAST, LAST);
        if (scale == 0.0 || !Double.isFinite(scale)) {
            return null;
        }
        final var result = new double[MATRIX_SIZE][MATRIX_SIZE];
        for (var r = 0; r < MATRIX_SIZE; r++) {
            for (var c = 0; c < MATRIX_SIZE; c++) {
                result[r][c] = matrix.getElementAt(r, c) / scale;
                if (!Double.isFinite(result[r][c])) {
                    return null;
                }
            }
        }
        return result;
    }

    /**
     * Indicates if a matrix can be the matrix of a node: it is affine and its 3x3 block has orthogonal columns that
     * are not degenerate, so that it can be decomposed into translation, rotation and scale.
     *
     * @param m normalised matrix in row-major order.
     * @return true if it can be kept as a matrix.
     */
    private static boolean isNodeMatrix(final double[][] m) {
        for (var c = 0; c < XYZ; c++) {
            if (Math.abs(m[LAST][c]) > ORTHOGONALITY_TOLERANCE) {
                return false;
            }
        }
        final var lengths = new double[XYZ];
        for (var c = 0; c < XYZ; c++) {
            lengths[c] = Math.sqrt(dot(m, c, c));
            if (lengths[c] < MIN_COLUMN_LENGTH) {
                return false;
            }
        }
        for (var a = 0; a < XYZ; a++) {
            for (var b = a + 1; b < XYZ; b++) {
                if (Math.abs(dot(m, a, b)) > ORTHOGONALITY_TOLERANCE * lengths[a] * lengths[b]) {
                    return false;
                }
            }
        }
        return true;
    }

    /**
     * Dot product of two columns of the 3x3 block of a matrix.
     *
     * @param m matrix in row-major order.
     * @param a first column.
     * @param b second column.
     * @return dot product.
     */
    private static double dot(final double[][] m, final int a, final int b) {
        return m[0][a] * m[0][b] + m[1][a] * m[1][b] + m[2][a] * m[2][b];
    }

    /**
     * Indicates if a matrix is the identity.
     *
     * @param m matrix in row-major order.
     * @return true if it is the identity.
     */
    private static boolean isIdentity(final double[][] m) {
        for (var r = 0; r < MATRIX_SIZE; r++) {
            for (var c = 0; c < MATRIX_SIZE; c++) {
                if (Math.abs(m[r][c] - (r == c ? 1.0 : 0.0)) > IDENTITY_TOLERANCE) {
                    return false;
                }
            }
        }
        return true;
    }

    /**
     * Gets the values of a matrix in column-major order, as glTF stores them.
     *
     * @param m matrix in row-major order.
     * @return 16 values.
     */
    private static double[] toColumnMajor(final double[][] m) {
        final var result = new double[MATRIX_SIZE * MATRIX_SIZE];
        for (var c = 0; c < MATRIX_SIZE; c++) {
            for (var r = 0; r < MATRIX_SIZE; r++) {
                result[c * MATRIX_SIZE + r] = m[r][c];
            }
        }
        return result;
    }

    /**
     * Writes a list as a member of the document, if it is not empty.
     *
     * @param out   destination.
     * @param key   name of the member.
     * @param items JSON of each item.
     * @throws IOException if it cannot be written.
     */
    private static void writeList(final OutputStream out, final String key, final List<String> items)
            throws IOException {
        if (items.isEmpty()) {
            return;
        }
        emit(out, ",\"" + key + "\":[");
        for (var i = 0; i < items.size(); i++) {
            emit(out, (i > 0 ? COMMA : "") + items.get(i));
        }
        emit(out, CLOSE_BRACKET);
    }

    /**
     * Writes text as UTF-8.
     *
     * @param out  destination.
     * @param text text to write.
     * @throws IOException if it cannot be written.
     */
    private static void emit(final OutputStream out, final String text) throws IOException {
        out.write(text.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Gives the URI of the buffers of a document, which can be a file name or a data URI that is streamed so that it
     * is never kept in memory.
     */
    interface BufferUris {

        /**
         * Indicates if a buffer has a URI.
         *
         * @param bufferIndex index of the buffer.
         * @return true if it has a URI.
         */
        boolean hasUri(int bufferIndex);

        /**
         * Writes the URI of a buffer, already escaped for a JSON string and without quotes.
         *
         * @param bufferIndex index of the buffer.
         * @param out         destination.
         * @throws IOException if it cannot be written.
         */
        void writeUri(int bufferIndex, OutputStream out) throws IOException;
    }

    /**
     * Conversion applied to the blocks of floats.
     */
    private enum Kind {
        /**
         * Written as they are.
         */
        PLAIN,
        /**
         * Normals, which get unit length.
         */
        NORMAL,
        /**
         * Texture coordinates, whose V is flipped.
         */
        UV
    }
}
